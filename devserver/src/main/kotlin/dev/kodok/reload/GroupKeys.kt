package dev.kodok.reload

import org.objectweb.asm.Handle
import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.tree.*
import org.objectweb.asm.tree.analysis.Analyzer
import org.objectweb.asm.tree.analysis.BasicInterpreter

internal const val COMPOSER = "androidx/compose/runtime/Composer"

/**
 * Compose finds what a screen remembers by the keys of its groups. Its compiler gives every `remember` the same one, so
 * within a function only their order tells them apart, and code added above one takes its value. Here each group gets a
 * key of its own from the first build on, and after an edit the groups it left alone keep theirs.
 */
internal object GroupKeys {
    private const val WRAP = "startReplaceableGroup"
    private const val REPLACE = "startReplaceGroup"
    private class Keyed(val call: MethodInsnNode, val key: AbstractInsnNode, val kind: String, val content: String)

    /** [before] is the function as the running screen knows it. [isFixed] says which lambdas can't follow an edit. */
    fun keep(method: MethodNode, before: MethodNode?, edit: Int, isFixed: (Handle) -> Boolean) {
        wrapCalls(method)
        val now = find(method)
        if (now.isEmpty()) return
        val then = before?.let(::find).orEmpty()
        val pairs = align(then, now)
        for ((index, group) in now.withIndex()) {
            val inside = generateSequence<AbstractInsnNode>(group.call) { it.next }.takeWhile { !isEnd(it) }
            // A remembered lambda that would go on running old code gets a new key: not found again, so made anew.
            val isStuck = group.kind == REPLACE && group.content.isNotEmpty() && inside.any { insn -> insn is InvokeDynamicInsnNode && insn.bsmArgs.any { it is Handle && isFixed(it) } }
            val old = pairs[index]?.takeIf { !isStuck }
            method.instructions.set(group.key, LdcInsnNode(old?.let { value(it.key) } ?: ((value(group.key) * 31 + edit) * 31 + index)))
        }
    }

    /** Where a call's composer is put on the stack: what follows are flags that say which arguments were left out or never change. */
    private fun composerOf(call: MethodInsnNode, starts: Starts): VarInsnNode? {
        val types = Type.getArgumentTypes(call.desc)
        val at = types.indexOfLast { it.internalName() == COMPOSER }
        if (at < 0 || types.getOrNull(at + 1) != Type.INT_TYPE || call.owner == COMPOSER || call.owner.startsWith("androidx/compose/runtime/internal/")) return null
        return starts.of(call, types.size - at) as? VarInsnNode
    }

    private fun Type.internalName() = if (sort == Type.OBJECT) internalName else null

    private fun flags(from: AbstractInsnNode, to: AbstractInsnNode) = generateSequence(from.next) { it.next }.takeWhile { it !== to }.toList()

    /**
     * A call says of each argument written out in the code that it never changes, and the function called then doesn't look.
     * An edit does change it: here it is to look at them all.
     */
    private fun openFlags(method: MethodNode, ends: List<AbstractInsnNode>) {
        for (end in ends) {
            val only = end.previous.takeIf { constant(it) != null && (it.previous as? VarInsnNode)?.opcode == ALOAD }
            if (only != null) method.instructions.set(only, LdcInsnNode(open(constant(only)!!)))
            else method.instructions.insertBefore(end, MethodInsnNode(INVOKESTATIC, RAW, "open", "(I)I", false))
        }
    }

    /** What comes after each of a call's numbers that tell about its arguments; those after them tell which were left out. */
    private fun flagEnds(call: MethodInsnNode, starts: Starts): List<AbstractInsnNode> {
        val types = Type.getArgumentTypes(call.desc)
        val composer = types.indexOfLast { it.internalName() == COMPOSER }
        val flags = types.size - composer - 1
        val arguments = composer + if (call.opcode == INVOKESTATIC) 0 else 1
        return (1..minOf(flags, maxOf(1, (arguments + 9) / 10))).mapNotNull { at -> if (at == flags) call else starts.of(call, flags - at) }
    }

    /** Three bits for each argument from the second bit on; 3 says it never changes, 0 that nothing is known. */
    private const val LOWEST = 0x12492492
    private fun open(flags: Int): Int = (flags and (flags ushr 1) and (flags ushr 2).inv() and LOWEST).let { flags and (it or (it shl 1)).inv() }

    /** The same as code, for flags that are worked out as the app runs. */
    fun opener() = MethodNode(ACC_PUBLIC or ACC_STATIC, "open", "(I)I", null, null).apply {
        fun add(vararg all: AbstractInsnNode) = all.forEach(instructions::add)
        add(VarInsnNode(ILOAD, 0), VarInsnNode(ILOAD, 0), InsnNode(ICONST_1), InsnNode(IUSHR), InsnNode(IAND))
        add(VarInsnNode(ILOAD, 0), InsnNode(ICONST_2), InsnNode(IUSHR), InsnNode(ICONST_M1), InsnNode(IXOR), InsnNode(IAND), LdcInsnNode(LOWEST), InsnNode(IAND), VarInsnNode(ISTORE, 1))
        add(VarInsnNode(ILOAD, 0), VarInsnNode(ILOAD, 1), VarInsnNode(ILOAD, 1), InsnNode(ICONST_1), InsnNode(ISHL), InsnNode(IOR), InsnNode(ICONST_M1), InsnNode(IXOR), InsnNode(IAND), InsnNode(IRETURN))
    }

    /**
     * Puts a group around each call of a function that draws. Two calls of the same function are told apart by it, and one
     * whose flags changed is not taken for the old: what it keeps, and in which order, depends on them.
     */
    private fun wrapCalls(method: MethodNode) {
        val calls = method.instructions.filterIsInstance<MethodInsnNode>().filter { COMPOSER in it.desc }
        if (calls.isEmpty()) return
        val starts = Starts(method)
        val found = calls.mapNotNull { call -> composerOf(call, starts)?.let { call to it } }
        // All looked up before the first change, which moves what comes after it.
        val flagEnds = found.associate { (call) -> call to flagEnds(call, starts) }
        for ((call, composer) in found) {
            // Compose starting a function again by itself: that begins at the function's own group.
            if (flags(composer, call).any { it is MethodInsnNode && it.name == "updateChangedFlags" }) continue
            openFlags(method, flagEnds.getValue(call))
            method.instructions.insertBefore(call, InsnList().apply {
                add(VarInsnNode(ALOAD, composer.`var`))
                add(LdcInsnNode(call.name.hashCode()))
                add(MethodInsnNode(INVOKEINTERFACE, COMPOSER, WRAP, "(I)V", true))
            })
            method.instructions.insert(call, InsnList().apply {
                add(VarInsnNode(ALOAD, composer.`var`))
                add(MethodInsnNode(INVOKEINTERFACE, COMPOSER, "endReplaceableGroup", "()V", true))
            })
        }
    }

    /**
     * Compose drops a group that is not the one it expects next, as branches of an `if` should be, but then loses all that
     * comes below added code. Once it has met one difference it does look further on. So each body starts with one: an
     * empty group with a key of this edit.
     */
    fun makeRoom(method: MethodNode, edit: Int) {
        val calls = method.instructions.filterIsInstance<MethodInsnNode>().filter { it.owner == COMPOSER }
        val starts = Starts(method)
        val places = ArrayList<Pair<AbstractInsnNode, AbstractInsnNode>>()
        val execute = calls.firstOrNull { it.name == "shouldExecute" }
        // After the function has compared its arguments: those are kept ahead of the groups.
        if (execute != null && execute.next.opcode == IFEQ) starts.of(execute, 3)?.let { places += execute.next to it }
        for (group in find(method)) if (group.kind == REPLACE && group.content.isEmpty()) starts.of(group.call, 2)?.let { places += group.call to it }
        for ((index, place) in places.withIndex()) {
            val (after, composer) = place
            if (composer !is VarInsnNode) continue
            method.instructions.insert(after, InsnList().apply {
                add(VarInsnNode(ALOAD, composer.`var`))
                add(LdcInsnNode((method.name.hashCode() * 31 + edit) * 31 + index))
                add(MethodInsnNode(INVOKEINTERFACE, COMPOSER, WRAP, "(I)V", true))
                add(VarInsnNode(ALOAD, composer.`var`))
                add(MethodInsnNode(INVOKEINTERFACE, COMPOSER, "endReplaceableGroup", "()V", true))
            })
        }
    }

    private fun isEnd(insn: AbstractInsnNode) = insn is MethodInsnNode && insn.owner == COMPOSER && insn.name.startsWith("end")

    private fun find(method: MethodNode): List<Keyed> {
        val calls = method.instructions.filterIsInstance<MethodInsnNode>().filter { kind(it) != null }
        if (calls.isEmpty()) return emptyList()
        val starts = Starts(method)
        return calls.mapNotNull { call ->
            val takes = Type.getArgumentTypes(call.desc).size
            // What comes first is the key; on Composer itself, it comes after the composer.
            val key = starts.of(call, takes) ?: return@mapNotNull null
            if (constant(key) == null) return@mapNotNull null
            if (call.name == WRAP) {
                val wrapped = call.next as? MethodInsnNode ?: return@mapNotNull null
                val from = composerOf(wrapped, starts) ?: return@mapNotNull null
                return@mapNotNull Keyed(call, key, WRAP, "${wrapped.owner}.${wrapped.name}${wrapped.desc}" + text(method, flags(from, key.previous)))
            }
            val content = if (kind(call) != REPLACE) "" else {
                val inside = generateSequence(call.next) { it.next }.takeWhile { !isEnd(it) && !(it is MethodInsnNode && kind(it) != null) }.toList()
                val end = inside.lastOrNull()?.next
                // Only a group holding nothing but a remembered value has to be the same throughout.
                if (end == null || !isEnd(end) || inside.none { it is MethodInsnNode && it.name == "rememberedValue" }) "" else text(method, inside) + typeOf(method, end)
            }
            Keyed(call, key, kind(call)!!, content)
        }
    }

    /** The full type of the variable the value goes to: an empty list is made the same way whatever it is of. */
    private fun typeOf(method: MethodNode, end: AbstractInsnNode): String {
        val store = generateSequence(end.next) { it.next }.filter { it.opcode >= 0 }.take(4).firstOrNull { it.opcode == ASTORE } as? VarInsnNode ?: return ""
        val at = method.instructions.indexOf(store)
        return method.localVariables.orEmpty().filter { it.index == store.`var` && it.signature != null && method.instructions.indexOf(it.end) >= at }
            .minByOrNull { method.instructions.indexOf(it.start) }?.signature.orEmpty()
    }

    /** Kotlin leaves out what a variable's type is of, but has it in the getter it makes for `var x by remember { }`. */
    fun nameTypes(node: ClassNode) {
        for ((_, method) in node.drawing()) for (call in method.instructions) {
            if (call !is MethodInsnNode || call.opcode != INVOKESTATIC || call.owner != node.name || "\$lambda$" !in call.name) continue
            val slot = (call.previous as? VarInsnNode)?.takeIf { it.opcode == ALOAD }?.`var` ?: continue
            val type = node.method(call.name, call.desc)?.signature?.substringAfter('(')?.substringBefore(')')?.takeIf { '<' in it && Type.getArgumentTypes(call.desc).size == 1 } ?: continue
            val at = method.instructions.indexOf(call)
            method.localVariables.orEmpty().filter { it.index == slot && at in method.instructions.indexOf(it.start)..method.instructions.indexOf(it.end) }.forEach { it.signature = type }
        }
    }

    private fun kind(call: MethodInsnNode) = when {
        call.owner == COMPOSER && (call.name == REPLACE || call.name == WRAP) -> call.name
        call.owner == COMPOSER && call.name == "startMovableGroup" -> call.name
        call.owner.startsWith("androidx/compose/runtime/internal/ComposableLambda") && call.desc.startsWith("(I") -> call.name
        else -> null
    }

    private fun constant(insn: AbstractInsnNode): Int? = when {
        insn is LdcInsnNode -> insn.cst as? Int
        insn is IntInsnNode && (insn.opcode == BIPUSH || insn.opcode == SIPUSH) -> insn.operand
        insn.opcode in ICONST_M1..ICONST_5 -> insn.opcode - ICONST_0
        else -> null
    }

    private fun value(insn: AbstractInsnNode) = constant(insn)!!

    private fun text(method: MethodNode, code: List<AbstractInsnNode>): String {
        val copy = MethodNode(ACC_STATIC, "x", "()V", null, null)
        val labels = object : AbstractMap<LabelNode, LabelNode>() {
            private val made = HashMap<LabelNode, LabelNode>()
            override val entries get() = made.entries
            override fun get(key: LabelNode) = made.getOrPut(key) { LabelNode() }
        }
        code.filter { it !is LineNumberNode && it !is FrameNode }.forEach { copy.instructions.add(it.clone(labels)) }
        // Local variables get other numbers as code is added around them.
        val slots = HashMap<Int, Int>()
        copy.instructions.filterIsInstance<VarInsnNode>().forEach { it.`var` = slots.getOrPut(it.`var`) { slots.size } }
        return methodText(copy)
    }

    /** The longest run of groups both versions have, in order: for each of [now] the one of [then] it was. */
    private fun align(then: List<Keyed>, now: List<Keyed>): Map<Int, Keyed> {
        fun same(a: Keyed, b: Keyed) = a.kind == b.kind && a.content == b.content
        val length = Array(then.size + 1) { IntArray(now.size + 1) }
        for (i in then.indices.reversed()) for (j in now.indices.reversed()) {
            length[i][j] = if (same(then[i], now[j])) length[i + 1][j + 1] + 1 else maxOf(length[i + 1][j], length[i][j + 1])
        }
        val pairs = HashMap<Int, Keyed>()
        var i = 0
        var j = 0
        while (i < then.size && j < now.size) when {
            same(then[i], now[j]) -> pairs[j++] = then[i++]
            length[i + 1][j] >= length[i][j + 1] -> i++
            else -> j++
        }
        return pairs
    }
}

/** Finds where in [method] the values an instruction takes were put on the stack. */
internal class Starts(private val method: MethodNode) {
    private val frames = run {
        val copy = MethodNode(method.access, method.name, method.desc, null, null).also { method.accept(it) }
        Analyzer(BasicInterpreter()).analyzeAndComputeMaxs("x", copy)
    }

    private fun depth(insn: AbstractInsnNode) = frames[method.instructions.indexOf(insn)]?.stackSize

    /** Walks back from [end], which takes [takes] values, to where the first of them was put there. */
    fun of(end: AbstractInsnNode, takes: Int): AbstractInsnNode? {
        val wanted = (depth(end) ?: return null) - takes
        return generateSequence(end.previous) { it.previous }.firstOrNull { it.opcode >= 0 && depth(it) == wanted }
    }
}
