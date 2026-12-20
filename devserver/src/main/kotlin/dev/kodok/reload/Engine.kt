package dev.kodok.reload

import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper
import org.objectweb.asm.tree.*
import org.objectweb.asm.util.Textifier
import org.objectweb.asm.util.TraceMethodVisitor

sealed interface Outcome {
    /** [entry] is the class whose static `apply()` switches the running app over, once all of [classes] can be loaded. */
    class Patch(val classes: Map<String, ByteArray>, val entry: String, val patched: List<String>, val notes: List<String>) : Outcome
    object Nothing : Outcome
    /** Edits that can't be made in place: the app has to be loaded afresh. */
    class Refused(val reason: String) : Outcome
}

internal class Refusal(message: String) : Exception(message)

internal val String.shown get() = replace('/', '.')

/** One running app: the code it was started with, and the edits since. */
class Engine(private val library: Library, firstBuild: Map<String, ByteArray>) {
    /** Every class the app has loaded under its own name, as it was then. */
    private val shipped = HashMap<String, ClassNode>()
    private var patchedBefore = emptySet<String>()
    private var number = 0
    /** Functions that draw, as last sent, with the keys the running screens know. */
    private var drawn: Map<String, MethodNode>
    /** Compiler-made classes the last edit sent again, and functions whose lambdas it could not let follow. */
    private var renamedBefore = emptySet<String>()
    private var stuckBefore = emptySet<String>()
    /** Methods added since the start, each with the interface by which a later patch takes over from an earlier one. */
    private var links = emptyMap<Link, String>()

    /** Compiler-made classes as last sent, and which versions of each the running app may hold that follow the newest. */
    private var blocks: Map<String, ClassNode>
    private var versions = emptyMap<String, List<String>>()
    /** The same for content that Compose keeps: by class, each version with the field that leads on from one of its contents. */
    private var shown = emptyMap<String, List<Pair<String, String>>>()

    private val told = HashSet<String>()

    /** What the app starts with instead of its first build. */
    val start: Map<String, ByteArray>

    init {
        shipped += normalized(firstBuild).app
        val world = normalized(firstBuild)
        drawn = world.app.values.flatMap { node -> node.drawing().map { (key, method) ->
            GroupKeys.keep(method, null, 0) { false }
            "${node.name}.$key" to method.copy()
        } }.toMap()
        blocks = normalized(firstBuild).app.filterValues { it.isGenerated }
        start = runnable(world, world.app.keys) + (RAW to rawClass()) +
            listOf(nextClass(), contentClass()).associate { it.name to World(emptyMap(), library).write(it) }
    }

    private fun normalized(classes: Map<String, ByteArray>): World {
        val world = World(classes.mapValues { readClass(it.value) }, library)
        Constructors(world).run {
            world.app.keys.forEach(::movable)
            world.app.values.forEach(::move)
        }
        world.app.values.forEach { openUp(it, world); GroupKeys.nameTypes(it) }
        return world
    }

    /** [names] of [world], ready to load: the app's own get their hooks, compiler-made ones are only opened up. */
    private fun runnable(world: World, names: Collection<String>): Map<String, ByteArray> {
        val hooks = ArrayList<ClassNode>()
        for (name in names) world.app.getValue(name).let { if (it.isGenerated) { publish(it); follow(it, world); followContents(it) } else hooks += instrument(it, world) }
        val all = World(world.app + hooks.associateBy { it.name }, library)
        return (names + hooks.map { it.name }).associateWith { all.write(all.app.getValue(it)) }
    }

    private fun rawClass() = World(emptyMap(), library).write(ClassNode().apply {
        version = V1_8; access = ACC_PUBLIC or ACC_FINAL or ACC_SUPER; name = RAW; superName = OBJECT
        methods.add(GroupKeys.opener())
    })

    /** What turns the running app into [build]. A patch holds every edit since the start, so it replaces the one before. */
    fun update(build: Map<String, ByteArray>): Outcome = try {
        patch(build)
    } catch (e: Refusal) {
        Outcome.Refused(e.message!!)
    }

    private fun patch(build: Map<String, ByteArray>): Outcome {
        val fresh = normalized(build)
        val added = fresh.app.values.filter { !it.isGenerated && it.name !in shipped }.map { it.name }.toSet()
        val patched = HashSet<String>()
        val renamed = HashSet<String>()
        fun mark(name: String) = (if (fresh.app.getValue(name).isGenerated) renamed else patched).add(name)
        for (node in fresh.app.values) if (node.name !in added) {
            val old = shipped[node.name]
            if (old == null || !same(old, node)) mark(node.name)
        }
        if (patched.isEmpty() && renamed.isEmpty() && added.isEmpty() && patchedBefore.isEmpty()) return Outcome.Nothing
        // No way back to the first build's code, only a patch that does the same: code of earlier patches may still be held
        // on to, and asks the newest one; and screens know the keys of the last edit.
        for (name in patchedBefore) if (name in fresh.app) mark(name)
        for (name in renamedBefore) if (fresh.app[name]?.drawing()?.isNotEmpty() == true) mark(name)
        for (name in versions.keys) if (name in fresh.app) mark(name)
        val overrides = Overrides(shipped, library, fresh)
        if (overrides.beyond.isNotEmpty()) throw Refusal(overrides.beyond.joinToString("; "))
        overrides.owners.forEach { mark(it) }
        spread(fresh, added, patched, renamed, ::mark)
        check(fresh, patched)

        number++
        val names = renamed.associateWith { "$it\$e$number" }
        val mapper = object : Remapper(ASM9) { override fun map(name: String) = names[name] ?: name }
        val world = World(fresh.app.values.associate { node ->
            ClassNode().also { node.accept(ClassRemapper(it, mapper)) }.let { it.name to it }
        }, library)
        val real = added + names.values
        val writer = PatchWriter(world, shipped, patched, real, number, drawn, stuckBefore, links, overrides)
        val patches = patched.map(writer::patchClass)
        real.forEach { writer.rewriteReal(world.app.getValue(it), it.removeSuffix("\$e$number")) }
        val newBlocks = normalized(build).app.filterValues { it.isGenerated }
        val pairs = Pairs(blocks, newBlocks)
        val following = renamed.filter(pairs::same).sorted().associateWith { versions[it] ?: listOf(it) }
        val left = renamed.filter { it !in following && it in blocks && blocks.getValue(it).captured() != null && !same(blocks.getValue(it), newBlocks.getValue(it)) }
        val showing = renamed.filter { newBlocks.getValue(it).holdsContent }.associateWith { name ->
            val old = blocks[name] ?: return@associateWith emptyList()
            val same = sameContents(old, newBlocks.getValue(name))
            (shown[name] ?: old.contents().keys.map { name to it }).filter { it.second in same }
        }
        val entry = entryClass(writer, patched, showing.map { (name, all) -> world.app.getValue(names.getValue(name)) to all }, following.map { (name, all) -> world.app.getValue(names.getValue(name)) to all })
        val realBytes = runnable(world, real)
        val all = World(shipped + world.app + (patches + writer.linkClasses).associateBy { it.name }, library)
        val classes = realBytes + (patches + writer.linkClasses).associate { it.name to all.write(it) } + (entry.name to all.write(entry))
        // Only now that all went well is the app taken to have it.
        val original = normalized(build).app
        added.forEach { shipped[it] = original.getValue(it) }
        patchedBefore = patched
        renamedBefore = renamed
        drawn = drawn + writer.drawn
        stuckBefore = writer.stuck
        links = writer.links
        blocks = newBlocks
        shown = showing.mapValues { (name, all) -> all + newBlocks.getValue(name).contents().keys.map { names.getValue(name) to it } }
        // One whose place was taken keeps to the version it last followed.
        versions = renamed.filter { newBlocks.getValue(it).captured() != null }.associateWith { following[it].orEmpty() + names.getValue(it) }
        return Outcome.Patch(classes, entry.name, patched.sorted(), (writer.notes + left.sorted().map { "${it.shown}: if it is running already, it keeps its old code" }).filter(told::add))
    }

    /** Classes that did not change themselves, but use something that moved, are patched too. */
    private fun spread(world: World, added: Set<String>, patched: Set<String>, renamed: Set<String>, mark: (String) -> Boolean) {
        do {
            var grew = false
            for (node in world.app.values.toList()) {
                val isNew = node.name in added
                var ours = isNew || node.name in patched || node.name in renamed
                val members = node.methods.flatMap { m -> m.instructions.mapNotNull { memberOf(it, world) } }
                    .filter { it.owner in shipped && it.owner !in added && !world.app.getValue(it.owner).isGenerated }
                if (!ours && (members.any { !it.existsIn(shipped.getValue(it.owner)) } || references(node).any { it in renamed })) {
                    mark(node.name)
                    grew = true
                    ours = true
                }
                // Continuations go with one body: even one that looks the same would resume in the version it was made for.
                if (ours) references(node).filter { it !in renamed && world.app[it]?.isContinuation == true }.forEach { mark(it); grew = true }
                // Private to a class that stays as it is: only a patch of that class can call it from outside.
                // `super<I>.f()` of an interface: the same.
                if (ours) node.methods.flatMap { it.instructions.filterIsInstance<MethodInsnNode>() }.filter { it.opcode == INVOKESPECIAL && it.name != "<init>" && it.owner != node.name }
                    .mapNotNull { world.method(it.owner, it.name, it.desc)?.first }.filter { it.isInterface && it.name in world.app && it.name in shipped && it.name !in patched && it.name !in added }
                    .forEach { mark(it.name); grew = true }
                if (ours) members.filter { it.isPrivateInstance && it.owner != node.name && it.owner !in patched }.forEach { mark(it.owner); grew = true }
            }
        } while (grew)
    }

    private class Member(val owner: String, val name: String, val desc: String, val isStatic: Boolean, val field: FieldNode?, val isPrivateInstance: Boolean) {
        fun existsIn(node: ClassNode) = if (field != null) node.has(field)
        else node.methods.any { it.name == name && it.desc == desc && it.isStatic == isStatic }
    }

    private fun memberOf(insn: AbstractInsnNode, world: World): Member? {
        fun method(owner: String, name: String, desc: String) = world.method(owner, name, desc)?.takeIf { (c) -> c.name in world.app }
            ?.let { (c, m) -> Member(c.name, name, desc, m.isStatic, null, m.access and ACC_PRIVATE != 0 && !m.isStatic && name != "<init>") }
        return when (insn) {
            is MethodInsnNode -> method(insn.owner, insn.name, insn.desc)
            is FieldInsnNode -> world.field(insn.owner, insn.name, insn.desc)?.takeIf { (c) -> c.name in world.app }
                ?.let { (c, f) -> Member(c.name, f.name, f.desc, f.isStatic, f, false) }
            is InvokeDynamicInsnNode -> insn.bsmArgs.filterIsInstance<Handle>().firstNotNullOfOrNull { method(it.owner, it.name, it.desc) }
            else -> null
        }
    }

    /** The classes [node]'s code and members name. The list of its nested classes is no use of them. */
    private fun references(node: ClassNode): Set<String> {
        val names = HashSet<String>()
        val bare = ClassNode().also { node.accept(it) }
        bare.innerClasses.clear()
        bare.nestMembers = null
        bare.visibleAnnotations = null
        bare.accept(ClassRemapper(ClassNode(), object : Remapper(ASM9) { override fun map(name: String) = name.also { names += it } }))
        return names - node.name
    }

    private fun check(world: World, patched: Set<String>) {
        val problems = patched.sorted().flatMap { name ->
            val old = shipped.getValue(name)
            val new = world.app.getValue(name)
            buildList {
                val bare = old.method("<init>", RAW_DESC) != null
                if (old.superName != new.superName || old.interfaces.toSet() != new.interfaces.toSet()) {
                    add("${name.shown} extends or implements something else")
                    return@buildList
                }
                if (old.isEnum != new.isEnum || old.isInterface != new.isInterface) add("${name.shown} is another kind of class")
                else if (new.isEnum && !same(old.method("<clinit>", "()V"), new.method("<clinit>", "()V"))) add("${name.shown} has other enum entries")
                else if (bare != (new.method("<init>", RAW_DESC) != null)) add("${name.shown} is constructed another way")
                else if (!bare) for (constructor in new.methods.filter { it.name == "<init>" }) {
                    if (!same(old.method("<init>", constructor.desc), constructor)) add("${name.shown} has another constructor, or passes something else to the class it extends")
                }
            }
        }
        if (problems.isNotEmpty()) throw Refusal(problems.distinct().joinToString("; "))
    }

    private fun entryClass(writer: PatchWriter, patched: Set<String>, showing: List<Pair<ClassNode, List<Pair<String, String>>>>, following: List<Pair<ClassNode, List<String>>>) = ClassNode().apply {
        version = V1_8; access = ACC_PUBLIC or ACC_SUPER; name = "dev/kodok/reload/Edit$number"; superName = OBJECT
        methods.add(MethodNode(ACC_PUBLIC or ACC_STATIC, "apply", "()V", null, null).apply {
            // All are made before the first is put in place: if one can't load, the app stays on the old code.
            for (owner in patched) {
                instructions.add(TypeInsnNode(NEW, writer.patchName(owner)))
                instructions.add(InsnNode(DUP))
                instructions.add(MethodInsnNode(INVOKESPECIAL, writer.patchName(owner), "<init>", "()V", false))
            }
            following.forEachIndexed { index, (newest) ->
                instructions.empty(newest)
                instructions.add(VarInsnNode(ASTORE, index))
            }
            showing.forEachIndexed { index, (newest) ->
                instructions.empty(newest)
                instructions.add(VarInsnNode(ASTORE, following.size + index))
            }
            for (owner in patched.reversed()) instructions.add(FieldInsnNode(PUTSTATIC, hooks(owner), "patch", "L${hooks(owner)};"))
            for (owner in patchedBefore - patched) {
                instructions.add(InsnNode(ACONST_NULL))
                instructions.add(FieldInsnNode(PUTSTATIC, hooks(owner), "patch", "L${hooks(owner)};"))
            }
            following.forEachIndexed { index, (_, all) ->
                for (version in all) {
                    instructions.add(VarInsnNode(ALOAD, index))
                    instructions.add(FieldInsnNode(PUTSTATIC, version, "kodok\$next", "L$NEXT;"))
                }
            }
            showing.forEachIndexed { index, (_, all) ->
                for ((version, field) in all) {
                    instructions.add(VarInsnNode(ALOAD, following.size + index))
                    instructions.add(FieldInsnNode(PUTSTATIC, version, field, "L$CONTENT;"))
                }
            }
            instructions.add(InsnNode(RETURN))
        })
    }
}

/** Whether two versions of a class run the same; where its lines are in the file makes no difference. */
internal fun same(a: ClassNode, b: ClassNode): Boolean = a.superName == b.superName && a.interfaces == b.interfaces && a.access == b.access &&
    a.fields.map { listOf(it.name, it.desc, it.access, it.value, it.signature) }.toSet() == b.fields.map { listOf(it.name, it.desc, it.access, it.value, it.signature) }.toSet() &&
    a.methods.size == b.methods.size && a.methods.all { same(it, b.method(it.name, it.desc)) }

internal fun same(a: MethodNode?, b: MethodNode?): Boolean = if (a == null || b == null) a === b else a.access == b.access && methodText(a) == methodText(b)

internal fun methodText(method: MethodNode): String {
    val bare = MethodNode(method.access, method.name, method.desc, null, null)
    method.accept(bare)
    bare.localVariables = null
    bare.visibleAnnotations = null
    bare.invisibleAnnotations = null
    bare.visibleParameterAnnotations = null
    bare.invisibleParameterAnnotations = null
    bare.parameters = null
    bare.instructions.filterIsInstance<LineNumberNode>().forEach(bare.instructions::remove)
    // Labels that only marked a line go too.
    val used = bare.instructions.flatMap { insn ->
        when (insn) {
            is JumpInsnNode -> listOf(insn.label)
            is TableSwitchInsnNode -> insn.labels + insn.dflt
            is LookupSwitchInsnNode -> insn.labels + insn.dflt
            else -> emptyList()
        }
    }.toSet() + bare.tryCatchBlocks.flatMap { listOf(it.start, it.end, it.handler) }
    bare.instructions.filter { it is LabelNode && it !in used }.forEach(bare.instructions::remove)
    bare.maxLocals = 0
    bare.maxStack = 0
    val printer = Textifier()
    bare.accept(TraceMethodVisitor(printer))
    return printer.text.joinToString("")
}
