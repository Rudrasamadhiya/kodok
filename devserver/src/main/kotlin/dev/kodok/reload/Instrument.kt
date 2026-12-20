package dev.kodok.reload

import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.Type
import org.objectweb.asm.tree.*

/** Marks the constructor that makes an object without running any of the app's code. */
const val RAW = "dev/kodok/reload/Raw"
const val RAW_DESC = "(L$RAW;)V"
/** A constructor's code, as a static method that gets the new object first. */
const val INIT = "kodok\$init"
/** The same for a class that can't be made bare: what its constructor does after `super(...)`. */
const val REST = "kodok\$rest"
const val EXTRA = "kodok\$extra"
const val EXTRA_DESC = "Ljava/util/HashMap;"
const val SUPER = "kodok\$super\$"
const val CALL = "kodok\$call\$"

fun hooks(name: String) = "$name\$kodok"
fun selfDesc(owner: String, desc: String) = "(L$owner;" + desc.drop(1)
fun hookName(m: MethodNode) = (if (m.isStatic) "s$" else "i$") + m.name
fun hookDesc(owner: String, m: MethodNode) = if (m.isStatic) m.desc else selfDesc(owner, m.desc)

/** Methods an edit can replace in a running app. */
val MethodNode.isHooked
    get() = access and (ACC_ABSTRACT or ACC_NATIVE or ACC_BRIDGE) == 0 && !name.startsWith("<") &&
        !name.startsWith(SUPER) && !name.startsWith(CALL)

fun InsnList.loadArgs(desc: String, first: Int): Int {
    var slot = first
    for (type in Type.getArgumentTypes(desc)) { add(VarInsnNode(type.getOpcode(ILOAD), slot)); slot += type.size }
    return slot
}

/**
 * Moves constructors' code into static methods, where it can be replaced like any other. `C(args)` then makes a bare
 * object and calls that method with it. Left alone where the class above needs arguments to be made at all.
 */
class Constructors(private val world: World) {
    private val known = HashMap<String, Boolean>()

    fun movable(name: String): Boolean = known.getOrPut(name) {
        val node = world.app[name] ?: return@getOrPut false
        !node.isInterface && !node.isEnum && !node.isGenerated && superTakesNothing(node.superName) &&
            node.methods.filter { it.name == "<init>" }.all { constructor ->
                val call = constructorCalls(constructor.instructions).entries.singleOrNull { it.value == null }?.key
                call != null && (call.owner == name || call.owner in world.app || call.desc == "()V")
            }
    }

    private fun superTakesNothing(name: String) = if (name in world.app) movable(name)
    else world.find(name)?.method("<init>", "()V")?.let { it.access and (ACC_PUBLIC or ACC_PROTECTED) != 0 } == true

    private fun split(node: ClassNode, constructor: MethodNode) {
        val call = constructorCalls(constructor.instructions).entries.singleOrNull { it.value == null }?.key ?: return
        if (call.owner == node.name) return
        val before = constructor.instructions.takeWhile { it !== call }
        if (before.any { it is JumpInsnNode || it.opcode in ISTORE..ASTORE || it.opcode == PUTFIELD } || constructor.tryCatchBlocks.any { it.start in before }) return
        val rest = MethodNode(ACC_PUBLIC or ACC_STATIC or ACC_SYNTHETIC, REST, selfDesc(node.name, constructor.desc), null, null)
        generateSequence(call.next) { it.next }.toList().forEach { constructor.instructions.remove(it); rest.instructions.add(it) }
        rest.tryCatchBlocks = constructor.tryCatchBlocks
        rest.maxLocals = constructor.maxLocals
        rest.maxStack = constructor.maxStack
        constructor.tryCatchBlocks = mutableListOf()
        constructor.localVariables = null
        constructor.instructions.add(VarInsnNode(ALOAD, 0))
        constructor.instructions.loadArgs(constructor.desc, 1)
        constructor.instructions.add(MethodInsnNode(INVOKESTATIC, node.name, REST, rest.desc, false))
        constructor.instructions.add(InsnNode(RETURN))
        node.methods.add(rest)
    }

    /** Changes [node] itself. */
    fun move(node: ClassNode) {
        if (!movable(node.name)) {
            if (!node.isInterface && !node.isEnum && !node.isGenerated) node.methods.filter { it.name == "<init>" }.forEach { split(node, it) }
            return
        }
        for (constructor in node.methods.filter { it.name == "<init>" }) {
            val call = constructorCalls(constructor.instructions).entries.single { it.value == null }.key
            if (call.owner in world.app) {
                constructor.instructions.set(call, MethodInsnNode(INVOKESTATIC, call.owner, INIT, selfDesc(call.owner, call.desc), false))
            } else constructor.instructions.set(call, InsnNode(POP)) // It ran already, as the bare object was made.
            val desc = constructor.desc
            constructor.name = INIT
            constructor.desc = selfDesc(node.name, desc)
            constructor.access = ACC_PUBLIC or ACC_STATIC or ACC_SYNTHETIC
            constructor.visibleParameterAnnotations = null
            constructor.invisibleParameterAnnotations = null
            constructor.parameters = null
            node.methods.add(MethodNode(ACC_PUBLIC, "<init>", desc, null, null).apply {
                instructions.add(VarInsnNode(ALOAD, 0))
                instructions.add(InsnNode(ACONST_NULL))
                instructions.add(MethodInsnNode(INVOKESPECIAL, node.name, "<init>", RAW_DESC, false))
                instructions.add(VarInsnNode(ALOAD, 0))
                instructions.loadArgs(desc, 1)
                instructions.add(MethodInsnNode(INVOKESTATIC, node.name, INIT, constructor.desc, false))
                instructions.add(InsnNode(RETURN))
            })
        }
        node.methods.add(MethodNode(ACC_PUBLIC or ACC_SYNTHETIC, "<init>", RAW_DESC, null, null).apply {
            instructions.add(VarInsnNode(ALOAD, 0))
            if (node.superName in world.app) instructions.add(VarInsnNode(ALOAD, 1))
            instructions.add(MethodInsnNode(INVOKESPECIAL, node.superName, "<init>", if (node.superName in world.app) RAW_DESC else "()V", false))
            instructions.add(InsnNode(RETURN))
        })
    }
}

/** Opens [node] to patches, which live in other classes: Android and the JVM check access between them. */
fun publish(node: ClassNode) {
    node.access = node.access and (ACC_PRIVATE or ACC_PROTECTED).inv() or ACC_PUBLIC
    node.nestHostClass = null
    node.nestMembers = null
    node.permittedSubclasses = null // A class added later comes from another loader, which the JVM takes for an outsider.
    if (!node.isInterface) node.fields.forEach { it.access = it.access and (ACC_PRIVATE or ACC_PROTECTED or ACC_FINAL).inv() or ACC_PUBLIC }
    // A private instance method stays so: public, a method of the same name further down would override it.
    node.methods.filter { (it.access and ACC_PRIVATE == 0 || it.isStatic || it.name == "<init>") && it.name != "<clinit>" }
        .forEach { it.access = it.access and (ACC_PRIVATE or ACC_PROTECTED).inv() or ACC_PUBLIC }
}

/**
 * Gives each method of [node] a first step: if an edit replaced it, run that instead. Returns the class holding the
 * replacement: one typed method for each, so calls pass their arguments as they are.
 */
fun instrument(node: ClassNode, world: World): ClassNode {
    val holder = hooks(node.name)
    val hooks = ClassNode().apply {
        version = node.version; access = ACC_PUBLIC or ACC_SUPER or ACC_SYNTHETIC; name = holder; superName = OBJECT
        fields.add(FieldNode(ACC_PUBLIC or ACC_STATIC or ACC_VOLATILE, "patch", "L$holder;", null, null))
        fields.add(FieldNode(ACC_PUBLIC or ACC_STATIC, EXTRA, EXTRA_DESC, null, null))
        methods.add(MethodNode(ACC_PUBLIC, "<init>", "()V", null, null).apply {
            instructions.add(VarInsnNode(ALOAD, 0))
            instructions.add(MethodInsnNode(INVOKESPECIAL, OBJECT, "<init>", "()V", false))
            instructions.add(InsnNode(RETURN))
        })
    }
    for (method in node.methods.filter { it.isHooked }) {
        val desc = hookDesc(node.name, method)
        hooks.methods.add(MethodNode(ACC_PUBLIC, hookName(method), desc, null, null).apply {
            instructions.add(TypeInsnNode(NEW, "java/lang/AbstractMethodError"))
            instructions.add(InsnNode(DUP))
            instructions.add(MethodInsnNode(INVOKESPECIAL, "java/lang/AbstractMethodError", "<init>", "()V", false))
            instructions.add(InsnNode(ATHROW))
        })
        val original = LabelNode()
        val first = InsnList().apply {
            add(FieldInsnNode(GETSTATIC, holder, "patch", "L$holder;"))
            add(InsnNode(DUP))
            add(JumpInsnNode(IFNULL, original))
            unlessResumed(method, desc, world, original)
            loadArgs(desc, 0)
            add(MethodInsnNode(INVOKEVIRTUAL, holder, hookName(method), desc, false))
            add(InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)))
            add(original)
            add(InsnNode(POP))
        }
        method.instructions.insert(first)
    }
    if (!node.isInterface) {
        node.fields.add(FieldNode(ACC_PUBLIC or ACC_SYNTHETIC or ACC_TRANSIENT, EXTRA, EXTRA_DESC, null, null))
        bridges(node, world)
    }
    publish(node)
    return hooks
}

/** A suspend function resumes by calling itself with its saved position: that goes on in the body that made it, at [stay]. */
fun InsnList.unlessResumed(method: MethodNode, desc: String, world: World, stay: LabelNode) {
    val arguments = Type.getArgumentTypes(desc)
    val position = method.instructions.firstOrNull { it.opcode == INSTANCEOF && world.find((it as TypeInsnNode).desc)?.isContinuation == true } ?: return
    if (arguments.lastOrNull()?.internalName != "kotlin/coroutines/Continuation") return
    add(VarInsnNode(ALOAD, arguments.dropLast(1).sumOf { it.size }))
    add(TypeInsnNode(INSTANCEOF, (position as TypeInsnNode).desc))
    add(JumpInsnNode(IFNE, stay))
}

/** Ways in for patches to what only the class itself may call: `super.x()`, and the library's protected methods. */
private fun bridges(node: ClassNode, world: World) {
    val seen = HashSet<String>()
    for (above in world.supers(node.name).drop(1)) for (method in above.methods) {
        val access = method.access
        if (access and (ACC_PUBLIC or ACC_PROTECTED) == 0 || access and ACC_STATIC != 0 || method.name.startsWith("<") || method.name.startsWith("kodok$")) continue
        if (above.name == OBJECT && (access and ACC_FINAL != 0 || access and ACC_PROTECTED != 0)) continue
        if (!seen.add(method.name + method.desc)) continue
        fun bridge(prefix: String, opcode: Int) = node.methods.add(MethodNode(ACC_PUBLIC or ACC_FINAL or ACC_SYNTHETIC, prefix + method.name, method.desc, null, null).apply {
            instructions.add(VarInsnNode(ALOAD, 0))
            instructions.loadArgs(method.desc, 1)
            instructions.add(MethodInsnNode(opcode, if (opcode == INVOKESPECIAL) node.superName else node.name, method.name, method.desc, false))
            instructions.add(InsnNode(Type.getReturnType(method.desc).getOpcode(IRETURN)))
        })
        // Named after the class: one further down has its own, going to another `super`.
        if (access and (ACC_ABSTRACT or ACC_FINAL) == 0) bridge(SUPER + node.name.replace('/', '$') + "$", INVOKESPECIAL)
        if (access and ACC_PROTECTED != 0 && above.name !in world.app) bridge(CALL + node.name.replace('/', '$') + "$", INVOKEVIRTUAL)
    }
}
