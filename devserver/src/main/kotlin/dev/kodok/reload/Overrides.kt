package dev.kodok.reload

import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.tree.*

internal fun fits(a: FieldNode, b: FieldNode) = a.name == b.name && a.desc == b.desc && a.isStatic == b.isStatic &&
    // The same `List`, but of something else: what it holds would not fit the new code.
    a.signature == b.signature

internal fun ClassNode.has(field: FieldNode) = fields.any { fits(it, field) }

/**
 * Methods that classes of the app override since the start. The running class has no such method, so calls arrive at the
 * one above it, whose patch looks at what the object is and sends them down.
 */
internal class Overrides(shipped: Map<String, ClassNode>, library: Library, private val now: World) {
    private val before = World(shipped, library)
    private val found = HashMap<Triple<String, String, String>, MutableList<String>>()
    /** What is overridden that can't send calls down. */
    val beyond = ArrayList<String>()

    init {
        for (node in now.app.values) {
            val old = shipped[node.name]?.takeIf { !it.isGenerated && !node.isGenerated } ?: continue
            for (method in node.methods) {
                if (method.isStatic || method.access and (ACC_PRIVATE or ACC_ABSTRACT) != 0 || method.name.startsWith("<") || old.method(method.name, method.desc) != null) continue
                val (above, its) = before.ancestors(node.name).drop(1).firstNotNullOfOrNull { a -> a.method(method.name, method.desc)?.takeIf { !it.isStatic && it.access and ACC_PRIVATE == 0 }?.let { a to it } } ?: continue
                if (its.access and ACC_BRIDGE != 0) continue // Only passes the call on to a method of which the same is true.
                if (above.name in now.app && !above.isGenerated && its.isHooked) found.getOrPut(Triple(above.name, method.name, method.desc)) { ArrayList() } += node.name
                else if (its.access and ACC_ABSTRACT == 0 || node.access and ACC_ABSTRACT == 0) beyond += "${node.name.shown} now overrides ${method.name}() of ${above.name.shown}"
            }
        }
    }

    /** The class above [type] where `super.name()` ends up in the running app. */
    fun landing(type: String, name: String, desc: String): String? = before.ancestors(type).drop(1)
        .firstOrNull { a -> a.method(name, desc)?.let { !it.isStatic && it.access and ACC_PRIVATE == 0 } == true }?.name

    val owners get() = found.keys.map { it.first }.toSet()

    /** The classes that override [method] of [owner] since, the furthest down first. */
    fun of(owner: String, method: MethodNode): List<String> =
        found[Triple(owner, method.name, method.desc)].orEmpty().sortedByDescending { now.ancestors(it).size }
}

/**
 * Where a class extends one of a library, it gets the few methods it could override from the start, so that it can later:
 * `toString()` and so on as a class becomes a data class, or `onCleared()` in a ViewModel.
 */
internal fun openUp(node: ClassNode, world: World) {
    // Kotlin's stand-in for an interface's own version of a method is marked as a bridge, but an override can take its place.
    if (!node.isGenerated) for (method in node.methods) if (method.access and ACC_BRIDGE != 0 && method.instructions.any { it.opcode == INVOKESPECIAL && it is MethodInsnNode && it.name == method.name && it.desc == method.desc }) {
        method.access = method.access and ACC_BRIDGE.inv()
    }
    if (node.isInterface || node.isEnum || node.isGenerated || node.superName in world.app || node.methods.none { it.name == "<init>" }) return
    val seen = node.methods.map { it.name + it.desc }.toHashSet()
    val open = world.supers(node.name).drop(1).flatMap { above -> above.methods.filter { !it.isStatic && it.access and ACC_PRIVATE == 0 && !it.name.startsWith("<") && seen.add(it.name + it.desc) } .map { above to it } }
        .filter { (above, m) -> m.access and (ACC_FINAL or ACC_ABSTRACT or ACC_BRIDGE or ACC_NATIVE) == 0 || above.name == OBJECT && m.name == "hashCode" }
        .filter { (above, m) -> m.access and (ACC_PUBLIC or ACC_PROTECTED) != 0 && (above.name != OBJECT || m.access and ACC_PROTECTED == 0) }.toList()
    if (open.size > MOST) return
    for ((_, method) in open) node.methods.add(MethodNode(method.access and (ACC_PUBLIC or ACC_PROTECTED), method.name, method.desc, null, null).apply {
        instructions.add(VarInsnNode(ALOAD, 0))
        instructions.loadArgs(desc, 1)
        instructions.add(MethodInsnNode(INVOKESPECIAL, node.superName, name, desc, false))
        instructions.add(InsnNode(org.objectweb.asm.Type.getReturnType(desc).getOpcode(IRETURN)))
    })
}

private const val MOST = 30
