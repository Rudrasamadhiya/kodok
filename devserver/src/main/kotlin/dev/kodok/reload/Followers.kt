package dev.kodok.reload

import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.commons.GeneratorAdapter
import org.objectweb.asm.tree.*

/** What the newest version of a compiler-made class can do for objects of the earlier ones: make one like them. */
const val NEXT = "dev/kodok/reload/Next"
const val MAKE_DESC = "([Ljava/lang/Object;)Ljava/lang/Object;"
private const val MAKE = "kodok\$make"

fun nextClass() = ClassNode().apply {
    version = V1_8; access = ACC_PUBLIC or ACC_INTERFACE or ACC_ABSTRACT; name = NEXT; superName = OBJECT
    methods.add(MethodNode(ACC_PUBLIC or ACC_ABSTRACT, MAKE, MAKE_DESC, null, null))
}

/**
 * A running app holds on to objects of compiler-made classes: `combine { }` keeps the block it was given for as long as
 * it runs. Such an object is only what it captured, so each call to it can go to one of the newest version with the same.
 */
private val ClassNode.isSuspendBlock get() = superName == "kotlin/coroutines/jvm/internal/SuspendLambda" || superName == "kotlin/coroutines/jvm/internal/RestrictedSuspendLambda"

/** The field each constructor argument goes to, null for a suspend block's continuation. Null if there is more to an object than those. */
internal fun ClassNode.captured(): List<FieldNode?>? {
    if (!isGenerated || isContinuation || isInterface) return null
    val constructor = methods.singleOrNull { it.name == "<init>" } ?: return null
    val code = constructor.instructions.filter { it.opcode >= 0 }
    if (code.any { it !is VarInsnNode && it !is FieldInsnNode && it !is MethodInsnNode && it.opcode != RETURN && it.opcode !in ACONST_NULL..SIPUSH }) return null
    if (code.count { it is MethodInsnNode } != 1) return null
    var slot = 1
    val result = Type.getArgumentTypes(constructor.desc).map { type ->
        val put = code.firstOrNull { it is FieldInsnNode && (it.previous as? VarInsnNode)?.`var` == slot } as FieldInsnNode?
        slot += type.size
        fields.firstOrNull { it.name == put?.name && it.desc == put?.desc }
    }
    if (result.filterNotNull().size != code.count { it is FieldInsnNode }) return null
    val others = result.count { it == null }
    // A suspend block's other fields are its position, which a fresh call starts without.
    return result.takeIf { if (isSuspendBlock) others == 1 && result.last() == null else others == 0 && fields.count { !it.isStatic } == result.size }
}

/** Gives [node] its side of both: to send calls on, and to be made by earlier versions. */
internal fun follow(node: ClassNode, world: World) {
    val captured = node.captured() ?: return
    val above = world.ancestors(node.name).drop(1)
    val calls = node.methods.filter { m ->
        !m.isStatic && m.access and (ACC_ABSTRACT or ACC_NATIVE or ACC_PRIVATE) == 0 && !m.name.startsWith("<") && m.name != "invokeSuspend"
    }.mapNotNull { m -> above.firstOrNull { a -> a.method(m.name, m.desc)?.let { it.access and ACC_PUBLIC != 0 && !it.isStatic } == true }?.let { m to it } }
    for ((method, type) in calls) {
        val original = LabelNode()
        method.instructions.insert(InsnList().apply {
            add(FieldInsnNode(GETSTATIC, node.name, "kodok\$next", "L$NEXT;"))
            add(InsnNode(DUP))
            add(JumpInsnNode(IFNULL, original))
            unlessResumed(method, selfDesc(node.name, method.desc), world, original)
            add(code(method.desc) {
                push(captured.size)
                newArray(Type.getObjectType(OBJECT))
                captured.forEachIndexed { index, field ->
                    if (field == null) return@forEachIndexed
                    dup()
                    push(index)
                    visitVarInsn(ALOAD, 0)
                    visitFieldInsn(GETFIELD, node.name, field.name, field.desc)
                    valueOf(Type.getType(field.desc))
                    arrayStore(Type.getObjectType(OBJECT))
                }
            })
            add(MethodInsnNode(INVOKEINTERFACE, NEXT, MAKE, MAKE_DESC, true))
            add(TypeInsnNode(CHECKCAST, type.name))
            loadArgs(method.desc, 1)
            add(MethodInsnNode(if (type.isInterface) INVOKEINTERFACE else INVOKEVIRTUAL, type.name, method.name, method.desc, type.isInterface))
            add(InsnNode(Type.getReturnType(method.desc).getOpcode(IRETURN)))
            add(original)
            add(InsnNode(POP))
        })
    }
    node.interfaces = node.interfaces + NEXT
    node.fields.add(FieldNode(ACC_PUBLIC or ACC_STATIC or ACC_VOLATILE or ACC_SYNTHETIC, "kodok\$next", "L$NEXT;", null, null))
    val constructor = node.methods.single { it.name == "<init>" }.desc
    node.methods.add(MethodNode(ACC_PUBLIC or ACC_SYNTHETIC, MAKE, MAKE_DESC, null, null).apply {
        instructions.add(code(MAKE_DESC) {
            visitTypeInsn(NEW, node.name)
            dup()
            Type.getArgumentTypes(constructor).forEachIndexed { index, type ->
                if (captured[index] == null) visitInsn(ACONST_NULL) else {
                    loadArg(0)
                    push(index)
                    arrayLoad(Type.getObjectType(OBJECT))
                    unbox(type)
                }
            }
            visitMethodInsn(INVOKESPECIAL, node.name, "<init>", constructor, false)
            visitInsn(ARETURN)
        })
    })
}

/** Draws in place of an earlier version, by the number of the content. */
const val CONTENT = "dev/kodok/reload/Content"
private const val DRAW_DESC = "(I[Ljava/lang/Object;)Ljava/lang/Object;"

fun contentClass() = ClassNode().apply {
    version = V1_8; access = ACC_PUBLIC or ACC_INTERFACE or ACC_ABSTRACT; name = CONTENT; superName = OBJECT
    methods.add(MethodNode(ACC_PUBLIC or ACC_ABSTRACT, "kodok\$draw", DRAW_DESC, null, null))
}

internal val ClassNode.holdsContent get() = "ComposableSingletons$" in name && methods.any { it.name == "<init>" && it.desc == "()V" }

/** Content that captures nothing: Compose keeps one object of each, and so may the app, as the content of a tab or of the window itself. */
internal fun ClassNode.contents(): Map<String, MethodNode> =
    if (!holdsContent) emptyMap() else drawing().filter { (_, m) -> m.isStatic && m.isLambdaBody && COMPOSER in m.desc }.associate { (key, m) -> "kodok\$to$" + Integer.toHexString(key.hashCode()) to m }

/** Those of [new] that stand for the same content as in [old]: as many as before, and none that another one was. */
internal fun sameContents(old: ClassNode, new: ClassNode): Set<String> {
    fun text(m: MethodNode) = methodText(m).replace(PLACES, "#")
    val before = old.contents().mapValues { text(it.value) }
    return new.contents().filter { (key, m) -> key in before && text(m).let { now -> before[key] == now || now !in before.values } }.keys
}

/** What only tells where in the file something is. */
private val PLACES = Regex("""LDC -?\d+|LDC "[^"]*\.kt[^"]*"|lambda[^\da-zA-Z]+\d+|SIPUSH -?\d+""")

internal fun followContents(node: ClassNode) {
    val contents = node.contents()
    if (contents.isEmpty()) return
    node.interfaces = node.interfaces + CONTENT
    val draw = MethodNode(ASM9, ACC_PUBLIC or ACC_SYNTHETIC, "kodok\$draw", DRAW_DESC, null, null)
    GeneratorAdapter(draw, ACC_PUBLIC, "x", DRAW_DESC).run {
        contents.values.forEachIndexed { index, method ->
            val next = newLabel()
            loadArg(0)
            push(contents.keys.elementAt(index).hashCode())
            ifICmp(GeneratorAdapter.NE, next)
            Type.getArgumentTypes(method.desc).forEachIndexed { at, type -> loadArg(1); push(at); arrayLoad(Type.getObjectType(OBJECT)); unbox(type) }
            visitMethodInsn(INVOKESTATIC, node.name, method.name, method.desc, false)
            if (Type.getReturnType(method.desc) == Type.VOID_TYPE) visitInsn(ACONST_NULL) else valueOf(Type.getReturnType(method.desc))
            visitInsn(ARETURN)
            mark(next)
        }
        visitInsn(ACONST_NULL)
        visitInsn(ARETURN)
    }
    for ((field, method) in contents) {
        node.fields.add(FieldNode(ACC_PUBLIC or ACC_STATIC or ACC_VOLATILE or ACC_SYNTHETIC, field, "L$CONTENT;", null, null))
        val original = LabelNode()
        val result = Type.getReturnType(method.desc)
        method.instructions.insert(InsnList().apply {
            add(FieldInsnNode(GETSTATIC, node.name, field, "L$CONTENT;"))
            add(InsnNode(DUP))
            add(JumpInsnNode(IFNULL, original))
            add(code(method.desc, ACC_STATIC) {
                push(field.hashCode())
                loadArgArray()
                visitMethodInsn(INVOKEINTERFACE, CONTENT, "kodok\$draw", DRAW_DESC, true)
                if (result == Type.VOID_TYPE) pop() else unbox(result)
                visitInsn(result.getOpcode(IRETURN))
            })
            add(original)
            add(InsnNode(POP))
        })
    }
    node.methods.add(draw)
}

private fun code(desc: String, access: Int = ACC_PUBLIC, write: GeneratorAdapter.() -> Unit): InsnList =
    MethodNode(ASM9, access, "x", desc, null, null).also { GeneratorAdapter(it, access, "x", desc).write() }.instructions

/** Makes one of [type] that holds nothing, to answer for its version. */
internal fun InsnList.empty(type: ClassNode) {
    val desc = type.methods.single { it.name == "<init>" }.desc
    add(TypeInsnNode(NEW, type.name))
    add(InsnNode(DUP))
    for (argument in Type.getArgumentTypes(desc)) add(InsnNode(when (argument.sort) {
        Type.LONG -> LCONST_0
        Type.FLOAT -> FCONST_0
        Type.DOUBLE -> DCONST_0
        Type.OBJECT, Type.ARRAY -> ACONST_NULL
        else -> ICONST_0
    }))
    add(MethodInsnNode(INVOKESPECIAL, type.name, "<init>", desc, false))
}

/** Tells which compiler-made classes of [new] stand for the same block as the one so named in [old]. */
internal class Pairs(private val old: Map<String, ClassNode>, private val new: Map<String, ClassNode>) {
    private val before = numbers(old.keys)
    private val after = numbers(new.keys)

    fun same(name: String): Boolean {
        val a = old[name] ?: return false
        val b = new[name] ?: return false
        return a.captured() != null && b.captured() != null && a.superName == b.superName && a.interfaces == b.interfaces &&
            same(a.methods.single { it.name == "<init>" }, b.methods.single { it.name == "<init>" }) &&
            // Numbers shift as blocks come and go, also those of the blocks around this one.
            NUMBER.findAll(name).all { cut ->
                val prefix = name.take(cut.range.first)
                before[prefix] == after[prefix] && !moved(name.take(cut.range.last + 1), prefix)
            }
    }

    /** Whether the block now so named was another one before. */
    private fun moved(name: String, prefix: String): Boolean {
        val text = new[name]?.let(::text) ?: return false
        return old[name]?.let(::text) != text && before.getValue(prefix).any { number -> "$prefix$number".let { it != name && old[it]?.let(::text) == text } }
    }

    private val texts = HashMap<ClassNode, String>()
    private fun text(node: ClassNode) = texts.getOrPut(node) { node.methods.map { it.name + methodText(it) }.sorted().joinToString("\n").replace(node.name, "?") }

    private fun numbers(names: Set<String>): Map<String, Set<String>> = names.flatMap { name -> NUMBER.findAll(name).map { name.take(it.range.first) to it.value } }
        .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }

    private companion object { val NUMBER = Regex("""\$\d+(?=\$|$)""") }
}
