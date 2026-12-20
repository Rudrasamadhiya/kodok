package dev.kodok.reload

import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.tree.*

/** A method the running class lacks. [any]: not its code in [owner], but the version of whatever object it is called on. */
internal data class Link(val owner: String, val name: String, val desc: String, val isStatic: Boolean, val any: Boolean)

/** Writes the replacements for the methods of edited classes: static methods that get the old object first. */
internal class PatchWriter(
    private val world: World,
    private val shipped: Map<String, ClassNode>,
    private val patched: Set<String>,
    /** Classes that come whole with this edit. */
    private val real: Set<String>,
    private val number: Int,
    private val drawnBefore: Map<String, MethodNode>,
    private val stuckBefore: Set<String>,
    linksBefore: Map<Link, String>,
    private val overrides: Overrides,
) {
    val links = HashMap(linksBefore)
    val linkClasses = ArrayList<ClassNode>()
    val drawn = HashMap<String, MethodNode>()
    /** Functions whose lambdas from before this edit stay with their own body. */
    val stuck get() = lambdas.filterValues { !it }.keys.toSet()
    /** What the developer may wonder about after the edit. */
    val notes = ArrayList<String>()
    private val patches = HashMap<String, ClassNode>()
    private val extras = HashSet<String>()

    fun patchName(owner: String) = "${hooks(owner)}\$$number"
    private fun bodyName(name: String, isStatic: Boolean) = if (isStatic) name else "$name\$self"
    private fun superBridge(owner: String, name: String) = SUPER + owner.replace('/', '$') + "$" + name

    private fun patchOf(owner: String) = patches.getOrPut(owner) {
        val node = world.app.getValue(owner)
        ClassNode().apply {
            version = node.version
            access = ACC_PUBLIC or ACC_SUPER
            name = patchName(owner)
            superName = hooks(owner)
            sourceFile = node.sourceFile
            methods.add(MethodNode(ACC_PUBLIC, "<init>", "()V", null, null).apply {
                instructions.add(VarInsnNode(ALOAD, 0))
                instructions.add(MethodInsnNode(INVOKESPECIAL, hooks(owner), "<init>", "()V", false))
                instructions.add(InsnNode(RETURN))
            })
        }
    }

    private fun InsnList.give(desc: String) = add(InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)))

    fun patchClass(owner: String): ClassNode {
        val new = world.app.getValue(owner)
        val old = shipped.getValue(owner)
        val patch = patchOf(owner)
        // Code that is on its way out may still call a method that is gone: it stays for them, unless the one it overrode takes over.
        val gone = old.methods.filter { o -> o.isHooked && new.methods.none { it.name == o.name && it.desc == o.desc && it.isStatic == o.isStatic } }
        val (overriding, left) = gone.partition { o ->
            !o.isStatic && o.access and ACC_PRIVATE == 0 && above(owner, o) != null
        }
        // Bridges only pass a call on, so the running ones will do; a new one is part of a new method.
        val bridges = new.methods.filter { it.access and ACC_BRIDGE != 0 && it.access and ACC_ABSTRACT == 0 && old.method(it.name, it.desc) == null }
        for (method in new.methods.filter { it.isHooked } + bridges + left) patch.methods.add(body(owner, method))
        for (method in overriding) patch.methods.add(MethodNode(ACC_PUBLIC or ACC_STATIC, bodyName(method.name, false), hookDesc(owner, method), null, null).apply {
            instructions.loadArgs(desc, 0)
            val (type, its) = above(owner, method)!!
            val landing = overrides.landing(owner, method.name, method.desc)
            instructions.add(
                if (landing != null && shipped[type.name]?.let { it.method(its.name, its.desc) == null } != true && overrides.of(landing, method).isNotEmpty()) MethodInsnNode(INVOKESTATIC, patchName(landing), bodyName(its.name, false), selfDesc(landing, its.desc), false)
                else if (type.name in patched && (shipped.getValue(type.name).method(its.name, its.desc) == null || overrides.of(type.name, its).isNotEmpty() || type.isInterface))
                    MethodInsnNode(INVOKESTATIC, patchName(type.name), bodyName(its.name, false), hookDesc(type.name, its), false)
                else MethodInsnNode(INVOKEVIRTUAL, owner, superBridge(owner, method.name), method.desc, false),
            )
            instructions.give(desc)
        })
        // Lambdas made earlier keep their own body where the new numbers may mean others.
        val staying = old.methods.filter { o -> o.isLambdaBody && o.isHooked && new.method(o.name, o.desc)?.let { !follows(owner, it) } == true }
        for (method in staying) patch.methods.add(body(owner, method, method.name + "\$was"))
        for (hook in old.methods.filter { it.isHooked }) patch.methods.add(MethodNode(ACC_PUBLIC, hookName(hook), hookDesc(owner, hook), null, null).apply {
            for (type in overrides.of(owner, hook)) {
                val next = LabelNode()
                instructions.add(VarInsnNode(ALOAD, 1))
                instructions.add(TypeInsnNode(INSTANCEOF, type))
                instructions.add(JumpInsnNode(IFEQ, next))
                instructions.add(VarInsnNode(ALOAD, 1))
                instructions.add(TypeInsnNode(CHECKCAST, type))
                instructions.loadArgs(hook.desc, 2)
                instructions.add(MethodInsnNode(INVOKESTATIC, patchName(type), bodyName(hook.name, false), selfDesc(type, hook.desc), false))
                instructions.give(desc)
                instructions.add(next)
            }
            instructions.loadArgs(desc, 1)
            instructions.add(MethodInsnNode(INVOKESTATIC, patch.name, bodyName(hook.name, hook.isStatic) + if (hook in staying) "\$was" else "", desc, false))
            instructions.give(desc)
        })
        // Takes over the methods that earlier patches added.
        for ((link, type) in links.entries.map { it.key to it.value }) if (link.owner == owner) {
            val method = new.method(link.name, link.desc)?.takeIf { it.isStatic == link.isStatic } ?: continue
            if (method.access and ACC_ABSTRACT != 0 && !link.any) continue
            implement(patch, type, method, hookDesc(owner, method), if (link.any) dispatcher(new, method) else bodyName(method.name, method.isStatic))
        }
        noteStatics(old, new)
        if (!same(old.method("hashCode", "()I"), new.method("hashCode", "()I"))) notes += "${owner.shown} has another hashCode: a map or set that holds one already may not find it"
        return patch
    }

    /** What a method that is gone from [owner] overrode: calls go there now. */
    private fun above(owner: String, method: MethodNode) = world.ancestors(owner).drop(1)
        .firstNotNullOfOrNull { a -> a.method(method.name, method.desc)?.takeIf { it.access and ACC_ABSTRACT == 0 }?.let { a to it } }

    private fun implement(patch: ClassNode, type: String, method: MethodNode, desc: String, body: String) {
        if (type in patch.interfaces) return
        patch.interfaces.add(type)
        patch.methods.add(MethodNode(ACC_PUBLIC, linkMethod(type), desc, null, null).apply {
            instructions.loadArgs(desc, 1)
            instructions.add(MethodInsnNode(INVOKESTATIC, patch.name, body, desc, false))
            instructions.give(desc)
        })
    }

    /** A name of its own for each: one patch may take over several methods that are called the same. */
    private fun linkMethod(type: String) = "a" + type.substringAfterLast("\$kodok$").replace('$', '_')

    /**
     * Code of this patch may be held on to, by a callback for instance, after the next one is in place. What such code calls
     * directly, not through the running class, hands over to the newest patch that has it.
     */
    private fun handOver(copy: MethodNode, owner: String, method: MethodNode, any: Boolean = false) {
        val exists = !any && overrides.of(owner, method).isEmpty() && shipped.getValue(owner).method(method.name, method.desc)?.isStatic == method.isStatic
        val original = LabelNode()
        copy.instructions.insert(InsnList().apply {
            add(FieldInsnNode(GETSTATIC, hooks(owner), "patch", "L${hooks(owner)};"))
            add(InsnNode(DUP))
            add(TypeInsnNode(INSTANCEOF, patchName(owner)))
            add(JumpInsnNode(IFNE, original))
            unlessResumed(copy, copy.desc, world, original)
            if (exists) {
                add(InsnNode(DUP))
                add(JumpInsnNode(IFNULL, original))
                loadArgs(copy.desc, 0)
                add(MethodInsnNode(INVOKEVIRTUAL, hooks(owner), hookName(method), copy.desc, false))
            } else {
                val link = Link(owner, method.name, method.desc, method.isStatic, any)
                val type = links.getOrPut(link) {
                    "${hooks(owner)}\$$number\$${linkClasses.size}".also { name ->
                        linkClasses += ClassNode().apply {
                            version = V1_8; access = ACC_PUBLIC or ACC_INTERFACE or ACC_ABSTRACT; this.name = name; superName = OBJECT
                            methods.add(MethodNode(ACC_PUBLIC or ACC_ABSTRACT, linkMethod(name), copy.desc, null, null))
                        }
                    }
                }
                add(InsnNode(DUP))
                add(TypeInsnNode(INSTANCEOF, type))
                add(JumpInsnNode(IFEQ, original))
                add(TypeInsnNode(CHECKCAST, type))
                loadArgs(copy.desc, 0)
                add(MethodInsnNode(INVOKEINTERFACE, type, linkMethod(type), copy.desc, true))
            }
            give(copy.desc)
            add(original)
            add(InsnNode(POP))
        })
    }

    private fun body(owner: String, method: MethodNode, name: String = bodyName(method.name, method.isStatic)): MethodNode {
        val copy = MethodNode(ACC_PUBLIC or ACC_STATIC or (method.access and ACC_VARARGS), name, hookDesc(owner, method), null, null)
        method.accept(copy)
        copy.visibleParameterAnnotations = null
        copy.invisibleParameterAnnotations = null
        copy.parameters = null
        if (COMPOSER in method.desc && !name.endsWith("\$was")) keepKeys("$owner.${method.name}${method.desc}", copy)
        rewrite(copy, owner, inPatch = true)
        // The others are called through the running class; a lambda's number means nothing to the next patch.
        val running = shipped.getValue(owner)
        val isDirect = running.method(method.name, method.desc)?.isStatic != method.isStatic || !method.isStatic && (method.access and ACC_PRIVATE != 0 || running.isInterface) ||
            overrides.of(owner, method).isNotEmpty()
        // Kotlin's way in to a private method only passes the call on, sometimes to resume in this very patch.
        val isPassage = method.access and ACC_BRIDGE != 0 || method.name.startsWith("access$")
        if (isDirect && !method.isLambdaBody && !isPassage) handOver(copy, owner, method)
        return copy
    }

    /** [origin]: the class's name before this edit gave it its own. */
    fun rewriteReal(node: ClassNode, origin: String) {
        node.drawing().forEach { (key, method) -> keepKeys("$origin.$key", method) }
        rewriteAll(node)
    }

    private fun keepKeys(key: String, method: MethodNode) {
        GroupKeys.keep(method, drawnBefore[key], number) { handle ->
            val lambda = world.app[handle.owner]?.takeIf { handle.owner in patched }?.method(handle.name, handle.desc)
            lambda != null && lambda.isLambdaBody && (!follows(handle.owner, lambda) || functionOf(handle.owner, lambda) in stuckBefore)
        }
        drawn[key] = method.copy()
        GroupKeys.makeRoom(method, number)
    }

    /**
     * Whether a lambda made before this edit can run [lambda] instead of its own body: only if its function still has the
     * same ones. With one added or moved, the numbers stand for others.
     */
    private fun follows(owner: String, lambda: MethodNode): Boolean {
        val function = lambda.name.substringBefore("\$lambda$")
        fun of(node: ClassNode) = node.methods.filter { it.isLambdaBody && it.name.substringBefore("\$lambda$") == function }
        return lambdas.getOrPut(functionOf(owner, lambda)) {
            val old = of(shipped.getValue(owner)).associateBy { it.name + it.desc }
            val new = of(world.app.getValue(owner)).associateBy { it.name + it.desc }
            old.keys == new.keys && new.all { (key, m) ->
                val text = methodText(m)
                text == methodText(old.getValue(key)) || old.none { (other, o) -> other != key && methodText(o) == text }
            }
        }
    }

    private fun functionOf(owner: String, lambda: MethodNode) = owner + "." + lambda.name.substringBefore("\$lambda$")

    private val lambdas = HashMap<String, Boolean>()

    private fun rewriteAll(node: ClassNode) = node.methods.forEach { rewrite(it, node.name, inPatch = false, resumes = node.isContinuation && it.name == "invokeSuspend") }

    private fun isReal(name: String) = name in real || name !in shipped || shipped.getValue(name).isGenerated

    private sealed interface Target {
        object Keep : Target
        class Static(val owner: String, val name: String, val desc: String) : Target
        class OnSelf(val owner: String, val name: String) : Target
    }

    private fun target(opcode: Int, owner: String, name: String, desc: String, current: String, inPatch: Boolean, resumes: Boolean): Target {
        if (owner.startsWith("[") || owner == OBJECT && name == "clone") return Target.Keep // `clone` of an array, which anyone may call.
        val (c, m) = world.method(owner, name, desc) ?: return removed(opcode, owner, name, desc, current, inPatch)
        val isPrivate = m.access and ACC_PRIVATE != 0 && !m.isStatic
        val isSuper = opcode == INVOKESPECIAL && !isPrivate && name != "<init>"
        val isOwn = isSuper && c.name == current // `super` in name only: an interface's bridge to its own default method.
        if (isSuper && c.isInterface && !isOwn && c.name in patched) return Target.Static(patchName(c.name), bodyName(name, false), hookDesc(c.name, m))
        if (isSuper && inPatch && c.isInterface && !isOwn) throw Refusal("${current.shown} calls super.$name() of an interface")
        // Not through the running class where that would send the call back down.
        if (isSuper && inPatch && shipped[c.name]?.let { it.method(name, desc) == null } != true) overrides.landing(current, name, desc)?.takeIf { overrides.of(it, m).isNotEmpty() }
            ?.let { return Target.Static(patchName(it), bodyName(name, false), selfDesc(it, desc)) }
        if (c.name !in world.app) return when {
            !inPatch || name == "<init>" -> Target.Keep
            isSuper -> Target.OnSelf(current, superBridge(current, name))
            m.access and ACC_PROTECTED == 0 -> Target.Keep
            m.isStatic -> throw Refusal("${current.shown} calls $name(), which is protected and static")
            else -> Target.OnSelf(current, CALL + current.replace('/', '$') + "$" + name)
        }
        if (isReal(c.name)) return Target.Keep
        val exists = shipped.getValue(c.name).methods.any { it.name == name && it.desc == desc && it.isStatic == m.isStatic }
        if (name == "<init>") return if (exists) Target.Keep else Target.Static(patchName(c.name), INIT, selfDesc(c.name, desc))
        val direct = Target.Static(patchName(c.name), bodyName(name, m.isStatic), hookDesc(c.name, m))
        // Through the running class where it has the method, so that whatever holds on to this edit's code follows the next one.
        if (exists && m.isStatic && c.name in patched && (if (m.isLambdaBody) follows(c.name, m) else !resumes)) return Target.Keep
        if (c.name in patched) when {
            m.isStatic || isPrivate || isOwn -> return direct
            // A saved position goes on in the body of its own edit, whatever came after.
            resumes && Type.getArgumentTypes(desc).lastOrNull()?.internalName == "kotlin/coroutines/Continuation" -> return direct
            !exists && isSuper -> return direct
            !exists -> return Target.Static(patchName(c.name), dispatcher(c, m), hookDesc(c.name, m))
        }
        if (!exists || isPrivate) throw Refusal("${c.name.shown}.$name() can't be reached from ${current.shown}")
        return if (isSuper && inPatch) Target.OnSelf(current, superBridge(current, name)) else Target.Keep
    }

    /** Called only by code that is itself on its way out. */
    private fun removed(opcode: Int, owner: String, name: String, desc: String, current: String, inPatch: Boolean): Target {
        val (c, m) = World(shipped, world.library).method(owner, name, desc) ?: return Target.Keep
        if (inPatch && opcode == INVOKESPECIAL && name != "<init>" && m.access and ACC_PRIVATE == 0) {
            return if (c.name in patched) Target.Static(patchName(c.name), bodyName(name, false), hookDesc(c.name, m)) else Target.OnSelf(current, superBridge(current, name))
        }
        return if (c.name in patched && m.access and ACC_PRIVATE != 0 && !m.isStatic) Target.Static(patchName(c.name), bodyName(name, false), hookDesc(c.name, m)) else Target.Keep
    }

    /** A method added to a class has no place in the running one, so `x.added()` finds the right version by asking what x is. */
    private fun dispatcher(owner: ClassNode, method: MethodNode): String {
        val isAbstract = method.access and ACC_ABSTRACT != 0
        val below = world.app.values.filter { type ->
            type.name != owner.name && type.method(method.name, method.desc)?.let { it.access and ACC_ABSTRACT == 0 } == true && world.isSubtype(type.name, owner.name)
        }.sortedByDescending { world.ancestors(it.name).size }
        // One that a later edit can override goes the long way already.
        if (below.isEmpty() && !isAbstract && (owner.access or method.access) and ACC_FINAL != 0) return bodyName(method.name, false)
        val name = "${method.name}\$any"
        val patch = patchOf(owner.name)
        val desc = hookDesc(owner.name, method)
        if (patch.method(name, desc) != null) return name
        patch.methods.add(MethodNode(ACC_PUBLIC or ACC_STATIC, name, desc, null, null).apply {
            fun call(type: String?, insn: MethodInsnNode) {
                instructions.add(VarInsnNode(ALOAD, 0))
                if (type != null) instructions.add(TypeInsnNode(CHECKCAST, type))
                instructions.loadArgs(method.desc, 1)
                instructions.add(insn)
                instructions.give(desc)
            }
            for (type in below) {
                val next = LabelNode()
                instructions.add(VarInsnNode(ALOAD, 0))
                instructions.add(TypeInsnNode(INSTANCEOF, type.name))
                instructions.add(JumpInsnNode(IFEQ, next))
                call(
                    type.name,
                    // One the running class has already: the plain call finds it, and what came since.
                    if (isReal(type.name) || shipped.getValue(type.name).method(method.name, method.desc) != null) MethodInsnNode(INVOKEVIRTUAL, type.name, method.name, method.desc, false)
                    else MethodInsnNode(INVOKESTATIC, patchName(type.name), bodyName(method.name, false), selfDesc(type.name, method.desc), false),
                )
                instructions.add(next)
            }
            if (!isAbstract) call(null, MethodInsnNode(INVOKESTATIC, patch.name, bodyName(method.name, false), desc, false))
            else {
                instructions.add(TypeInsnNode(NEW, "java/lang/AbstractMethodError"))
                instructions.add(InsnNode(DUP))
                instructions.add(MethodInsnNode(INVOKESPECIAL, "java/lang/AbstractMethodError", "<init>", "()V", false))
                instructions.add(InsnNode(ATHROW))
            }
            handOver(this, owner.name, method, any = true)
        })
        return name
    }

    private fun rewrite(method: MethodNode, current: String, inPatch: Boolean, resumes: Boolean = false) {
        val code = method.instructions
        val makes = constructorCalls(code)
        for (insn in code.toArray()) when (insn) {
            is MethodInsnNode -> when (val to = target(insn.opcode, insn.owner, insn.name, insn.desc, current, inPatch, resumes)) {
                Target.Keep -> Unit
                is Target.OnSelf -> code.set(insn, MethodInsnNode(INVOKEVIRTUAL, to.owner, to.name, insn.desc, false))
                is Target.Static -> {
                    if (insn.name == "<init>") {
                        // A constructor the running class lacks: make the object bare, then run the new code on it.
                        val new = makes[insn] ?: throw Refusal("${current.shown} extends a class whose constructor changed")
                        if (shipped.getValue(insn.owner).method("<init>", RAW_DESC) == null) throw Refusal("${insn.owner.shown} has another constructor")
                        code.insert(new, InsnList().apply {
                            add(InsnNode(DUP))
                            add(InsnNode(ACONST_NULL))
                            add(MethodInsnNode(INVOKESPECIAL, insn.owner, "<init>", RAW_DESC, false))
                        })
                    }
                    code.set(insn, MethodInsnNode(INVOKESTATIC, to.owner, to.name, to.desc, false))
                }
            }
            is FieldInsnNode -> field(insn, current, inPatch)?.let { code.set(insn, it) }
            is InvokeDynamicInsnNode -> insn.bsmArgs = insn.bsmArgs.map { if (it is Handle) handle(it, current, inPatch) else it }.toTypedArray()
        }
    }

    private fun handle(handle: Handle, current: String, inPatch: Boolean): Handle {
        val opcode = when (handle.tag) {
            H_INVOKESTATIC -> INVOKESTATIC
            H_INVOKEINTERFACE -> INVOKEINTERFACE
            H_INVOKEVIRTUAL, H_INVOKESPECIAL -> INVOKEVIRTUAL // The latter is the class's own private method.
            H_NEWINVOKESPECIAL -> INVOKESPECIAL
            else -> return handle
        }
        return when (val to = target(opcode, handle.owner, handle.name, handle.desc, current, inPatch, false)) {
            Target.Keep -> {
                // Also one that only the running class still has.
                val lambda = shipped[handle.owner]?.takeIf { handle.owner in patched }?.method(handle.name, handle.desc)
                if (lambda?.isLambdaBody != true) return handle
                // D8 expects a lambda's body among the classes it is given, not in the running app.
                val patch = patchOf(handle.owner)
                val name = handle.name + "\$now"
                if (patch.method(name, handle.desc) == null) patch.methods.add(MethodNode(ACC_PUBLIC or ACC_STATIC, name, handle.desc, null, null).apply {
                    instructions.loadArgs(desc, 0)
                    instructions.add(MethodInsnNode(INVOKESTATIC, handle.owner, handle.name, desc, false))
                    instructions.give(desc)
                })
                Handle(H_INVOKESTATIC, patch.name, name, handle.desc, false)
            }
            is Target.OnSelf -> Handle(H_INVOKEVIRTUAL, to.owner, to.name, handle.desc, false)
            is Target.Static -> {
                if (handle.name == "<init>") throw Refusal("a reference to a new constructor of ${handle.owner.shown}")
                Handle(H_INVOKESTATIC, to.owner, to.name, to.desc, false)
            }
        }
    }

    private fun field(insn: FieldInsnNode, current: String, inPatch: Boolean): MethodInsnNode? {
        val (c, f) = world.field(insn.owner, insn.name, insn.desc) ?: return null
        if (c.name !in world.app) {
            if (inPatch && f.access and ACC_PROTECTED != 0) throw Refusal("${current.shown} uses the protected field ${f.name}")
            return null
        }
        if (isReal(c.name) || shipped.getValue(c.name).has(f)) return null
        if (c.name !in patched) throw Refusal("${c.name.shown}.${f.name} can't be reached from ${current.shown}")
        accessors(c, f)
        val self = if (f.isStatic) "" else "L${c.name};"
        return if (insn.opcode == GETFIELD || insn.opcode == GETSTATIC) MethodInsnNode(INVOKESTATIC, patchName(c.name), "get$" + f.name, "($self)${f.desc}", false)
        else MethodInsnNode(INVOKESTATIC, patchName(c.name), "set$" + f.name, "($self${f.desc})V", false)
    }

    /**
     * A field added to a class lives in the spare slot each object has for them. An object from before the edit has no
     * value there: the first read runs what the code says the field starts with.
     */
    private fun accessors(owner: ClassNode, field: FieldNode) {
        if (!extras.add("${owner.name}.${field.name}:${field.desc}")) return
        val patch = patchOf(owner.name)
        val type = Type.getType(field.desc)
        val box = BOXES[type.sort]
        val self = if (field.isStatic) "" else "L${owner.name};"
        // Of a type that only differs in what it holds, the running class may have one already.
        val key = "${field.name}:${field.desc}" + field.signature?.let { ":$it" }.orEmpty()

        fun InsnList.load() {
            if (field.isStatic) add(FieldInsnNode(GETSTATIC, hooks(owner.name), EXTRA, EXTRA_DESC))
            else { add(VarInsnNode(ALOAD, 0)); add(FieldInsnNode(GETFIELD, owner.name, EXTRA, EXTRA_DESC)) }
        }

        fun InsnList.storage() {
            val have = LabelNode()
            load()
            add(JumpInsnNode(IFNONNULL, have))
            if (!field.isStatic) add(VarInsnNode(ALOAD, 0))
            add(TypeInsnNode(NEW, "java/util/HashMap"))
            add(InsnNode(DUP))
            add(MethodInsnNode(INVOKESPECIAL, "java/util/HashMap", "<init>", "()V", false))
            add(if (field.isStatic) FieldInsnNode(PUTSTATIC, hooks(owner.name), EXTRA, EXTRA_DESC) else FieldInsnNode(PUTFIELD, owner.name, EXTRA, EXTRA_DESC))
            add(have)
            load()
        }

        fun accessor(name: String, desc: String, access: Int = ACC_SYNCHRONIZED, code: InsnList.() -> Unit) =
            MethodNode(ACC_PUBLIC or ACC_STATIC or access, name, desc, null, null).also { it.instructions.code(); patch.methods.add(it) }

        accessor("set$" + field.name, "($self${field.desc})V") {
            storage()
            add(LdcInsnNode(key))
            add(VarInsnNode(type.getOpcode(ILOAD), if (field.isStatic) 0 else 1))
            if (box != null) add(MethodInsnNode(INVOKESTATIC, box.first, "valueOf", "(${field.desc})L${box.first};", false))
            add(MethodInsnNode(INVOKEVIRTUAL, "java/util/HashMap", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false))
            add(InsnNode(POP))
            add(InsnNode(RETURN))
        }
        accessor("get$" + field.name, "($self)${field.desc}") {
            val have = LabelNode()
            storage()
            add(LdcInsnNode(key))
            add(MethodInsnNode(INVOKEVIRTUAL, "java/util/HashMap", "containsKey", "(Ljava/lang/Object;)Z", false))
            add(JumpInsnNode(IFNE, have))
            if (!field.isStatic) { add(VarInsnNode(ALOAD, 0)); add(InsnNode(DUP)) }
            add(MethodInsnNode(INVOKESTATIC, patch.name, "first$" + field.name, "($self)${field.desc}", false))
            add(MethodInsnNode(INVOKESTATIC, patch.name, "set$" + field.name, "($self${field.desc})V", false))
            add(have)
            storage()
            add(LdcInsnNode(key))
            add(MethodInsnNode(INVOKEVIRTUAL, "java/util/HashMap", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false))
            add(TypeInsnNode(CHECKCAST, box?.first ?: type.internalName))
            if (box != null) add(MethodInsnNode(INVOKEVIRTUAL, box.first, box.second, "()${field.desc}", false))
            add(InsnNode(type.getOpcode(IRETURN)))
        }
        val first = accessor("first$" + field.name, "($self)${field.desc}", access = 0) {
            add(FirstValue(owner, shipped.getValue(owner.name), field).code())
            add(InsnNode(type.getOpcode(IRETURN)))
        }
        rewrite(first, owner.name, inPatch = true)
    }

    /** A static that would start with something else now still holds what it held: say so. */
    private fun noteStatics(old: ClassNode, new: ClassNode) {
        val before = old.method("<clinit>", "()V") ?: return
        val after = new.method("<clinit>", "()V") ?: return
        if (same(before, after)) return
        for (field in new.fields.filter { f -> f.isStatic && f.name != "\$stable" && old.has(f) }) {
            fun start(node: ClassNode) = try {
                MethodNode(ACC_STATIC, "x", "()V", null, null).apply { instructions.add(FirstValue(node, node, field).code()) }
            } catch (_: Refusal) {
                null
            }
            if (!same(start(old), start(new))) notes += "${new.name.shown}.${field.name} keeps the value it has"
        }
    }

    private companion object {
        val BOXES = mapOf(
            Type.INT to ("java/lang/Integer" to "intValue"), Type.LONG to ("java/lang/Long" to "longValue"), Type.BOOLEAN to ("java/lang/Boolean" to "booleanValue"),
            Type.FLOAT to ("java/lang/Float" to "floatValue"), Type.DOUBLE to ("java/lang/Double" to "doubleValue"), Type.CHAR to ("java/lang/Character" to "charValue"),
            Type.BYTE to ("java/lang/Byte" to "byteValue"), Type.SHORT to ("java/lang/Short" to "shortValue"),
        )
    }
}
