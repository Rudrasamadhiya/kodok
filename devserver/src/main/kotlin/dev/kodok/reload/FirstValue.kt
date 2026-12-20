package dev.kodok.reload

import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.tree.*

/**
 * Finds the code that gives a new [field] of [node] its first value, and makes it stand on its own, for objects whose
 * constructor ran before the field was there. [running] is the class as loaded.
 */
internal class FirstValue(private val node: ClassNode, private val running: ClassNode, private val field: FieldNode) {

    fun code(): InsnList {
        val makers = node.methods.filter { if (field.isStatic) it.name == "<clinit>" else it.name == INIT || it.name == REST }
        val (method, writes) = makers.map { m -> m to m.instructions.filter(::writes) }.firstOrNull { it.second.isNotEmpty() }
            ?: return zero() // lateinit, or left at 0 or null.
        val write = writes.singleOrNull() ?: throw refuse("is set in more than one place")
        val from = start(method, write, if (field.isStatic) 1 else 2)
        val code = method.instructions
        val slice = complete(method, slice(from, write), write)
        val skipped = code.any { it is JumpInsnNode && it !in slice && code.indexOf(it) < code.indexOf(write) && code.indexOf(it.label) > code.indexOf(from) }
        if (skipped) throw refuse("is set only in some cases")
        return standalone(method, slice).apply {
            // Left over: the object the value was for, and the value.
            if (!field.isStatic) when (Type.getType(field.desc).size) {
                2 -> { add(InsnNode(DUP2_X1)); add(InsnNode(POP2)); add(InsnNode(POP)) }
                else -> { add(InsnNode(SWAP)); add(InsnNode(POP)) }
            }
        }
    }

    private fun writes(insn: AbstractInsnNode) = insn is FieldInsnNode && (insn.opcode == PUTFIELD || insn.opcode == PUTSTATIC) &&
        insn.name == field.name && insn.desc == field.desc && insn.owner == node.name

    private fun zero() = InsnList().apply {
        add(InsnNode(when (Type.getType(field.desc).sort) {
            Type.LONG -> LCONST_0
            Type.FLOAT -> FCONST_0
            Type.DOUBLE -> DCONST_0
            Type.OBJECT, Type.ARRAY -> ACONST_NULL
            else -> ICONST_0
        }))
    }

    private fun refuse(why: String) = Refusal("${node.name.shown}.${field.name} is new and $why, so objects from before can't have it")

    private fun slice(first: AbstractInsnNode, end: AbstractInsnNode) =
        generateSequence(first) { it.next }.takeWhile { it !== end }.toCollection(LinkedHashSet())

    /** `listOf(a, b)` fills a temporary array first, in steps of their own before [slice]: those belong to it too. */
    private fun complete(method: MethodNode, slice: Set<AbstractInsnNode>, end: AbstractInsnNode): Set<AbstractInsnNode> {
        val parameters = Type.getArgumentTypes(method.desc).sumOf { it.size }
        val stored = slice.filter { it.opcode in ISTORE..ASTORE }.map { (it as VarInsnNode).`var` }
        val missing = slice.filterIsInstance<VarInsnNode>().firstOrNull { it.opcode in ILOAD..ALOAD && it.`var` >= parameters && it.`var` !in stored } ?: return slice
        val store = generateSequence(slice.first().previous) { it.previous }.firstOrNull { it is VarInsnNode && it.opcode in ISTORE..ASTORE && it.`var` == missing.`var` }
            ?: throw refuse("starts in a way that can't be taken apart")
        return complete(method, slice(start(method, store, 1), end), end)
    }

    private fun start(method: MethodNode, end: AbstractInsnNode, takes: Int) =
        Starts(method).of(end, takes) ?: throw refuse("starts in a way that can't be taken apart")

    private fun standalone(method: MethodNode, slice: Set<AbstractInsnNode>): InsnList {
        val own = slice.filter { it.opcode in ISTORE..ASTORE }.map { (it as VarInsnNode).`var` }.toSet()
        val labels = slice.filterIsInstance<LabelNode>().associateWith { LabelNode() }
        if (method.tryCatchBlocks.any { it.start in labels }) throw refuse("starts with a try")
        val result = InsnList()
        for (insn in slice) when {
            insn is LineNumberNode || insn is FrameNode -> Unit
            insn is JumpInsnNode && insn.label !in labels -> throw refuse("starts in a way that can't be taken apart")
            insn is VarInsnNode && insn.opcode in ILOAD..ALOAD && insn.`var` !in own && (field.isStatic || insn.`var` != 0) ->
                result.add(parameter(method, insn.`var`))
            else -> result.add(insn.clone(labels))
        }
        return result
    }

    /** A constructor's parameter: an old object no longer has it, but may hold it in a field, or it may have a default. */
    private fun parameter(method: MethodNode, slot: Int): InsnList {
        if (field.isStatic || slot >= Type.getArgumentTypes(method.desc).sumOf { it.size }) throw refuse("starts in a way that can't be taken apart")
        val kept = method.instructions.filterIsInstance<FieldInsnNode>().firstOrNull { put ->
            val value = put.previous as? VarInsnNode
            put.opcode == PUTFIELD && put.owner == node.name && value?.`var` == slot && value.opcode in ILOAD..ALOAD &&
                (value.previous as? VarInsnNode)?.`var` == 0 && node.fields.any { it.name == put.name && it.desc == put.desc && !it.isStatic && running.has(it) }
        }
        if (kept != null) return InsnList().apply {
            add(VarInsnNode(ALOAD, 0))
            add(FieldInsnNode(GETFIELD, node.name, kept.name, kept.desc))
        }
        // Kotlin keeps defaults in a second constructor: `if (not given) parameter = default`.
        val defaults = node.methods.firstOrNull {
            it.name == method.name && it.desc.endsWith("Lkotlin/jvm/internal/DefaultConstructorMarker;)V") && it.desc.startsWith(method.desc.removeSuffix(")V"))
        }
        val store = defaults?.instructions?.firstOrNull { it is VarInsnNode && it.opcode in ISTORE..ASTORE && it.`var` == slot }
            ?: throw refuse("comes from the constructor without a default")
        return standalone(defaults, complete(defaults, slice(start(defaults, store, 1), store), store))
    }
}
