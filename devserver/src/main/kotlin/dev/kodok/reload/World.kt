package dev.kodok.reload

import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes.*
import org.objectweb.asm.tree.*
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readBytes

const val OBJECT = "java/lang/Object"

/** The classes the app does not own: libraries, as jars or folders, and the platform. Read for their members, never changed. */
class Library(paths: List<Path>) {
    private val folders = paths.filter { it.isDirectory() }
    private val zips = (paths - folders.toSet()).map { ZipFile(it.toFile()) }
    private val found = HashMap<String, ClassNode?>()

    fun find(name: String): ClassNode? = found.getOrPut(name) {
        val path = "$name.class"
        val bytes = zips.firstNotNullOfOrNull { zip -> zip.getEntry(path)?.let { zip.getInputStream(it).use { s -> s.readBytes() } } }
            ?: folders.firstNotNullOfOrNull { folder -> folder.resolve(path).takeIf { it.exists() }?.readBytes() }
            ?: ClassLoader.getPlatformClassLoader().getResourceAsStream(path)?.use { it.readBytes() }
        bytes?.let { ClassNode().also { node -> ClassReader(it).accept(node, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG) } }
    }
}

/** The app's classes as one build has them, on top of the libraries. */
class World(val app: Map<String, ClassNode>, val library: Library) {
    fun find(name: String): ClassNode? = app[name] ?: library.find(name)

    fun supers(name: String): Sequence<ClassNode> = generateSequence(find(name)) { it.superName?.let(::find) }

    /** Every class and interface above [name], itself first, nearest first. */
    fun ancestors(name: String): List<ClassNode> {
        val seen = LinkedHashMap<String, ClassNode>()
        val queue = ArrayDeque(supers(name).toList())
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (seen.put(next.name, next) == null) next.interfaces.mapNotNullTo(queue, ::find)
        }
        return seen.values.toList()
    }

    fun method(owner: String, name: String, desc: String): Pair<ClassNode, MethodNode>? =
        (if (name == "<init>") listOfNotNull(find(owner)) else ancestors(owner)).firstNotNullOfOrNull { c ->
            c.method(name, desc)?.let { c to it }
        }

    fun field(owner: String, name: String, desc: String): Pair<ClassNode, FieldNode>? =
        ancestors(owner).firstNotNullOfOrNull { c -> c.fields.firstOrNull { it.name == name && it.desc == desc }?.let { c to it } }

    fun isSubtype(name: String, of: String) = ancestors(name).any { it.name == of }

    fun commonSuper(a: String, b: String): String = when {
        find(a)?.isInterface != false || find(b)?.isInterface != false -> OBJECT
        else -> { val above = supers(b).map { it.name }.toSet(); supers(a).firstOrNull { it.name in above }?.name ?: OBJECT }
    }

    fun write(node: ClassNode): ByteArray {
        val writer = object : ClassWriter(COMPUTE_FRAMES) {
            override fun getCommonSuperClass(a: String, b: String) = if (a == b) a else commonSuper(a, b)
        }
        node.accept(writer)
        return writer.toByteArray()
    }
}

fun readClass(bytes: ByteArray) = ClassNode().also { ClassReader(bytes).accept(it, ClassReader.SKIP_FRAMES) }

val ClassNode.isInterface get() = access and ACC_INTERFACE != 0
val ClassNode.isEnum get() = access and ACC_ENUM != 0
val MethodNode.isStatic get() = access and ACC_STATIC != 0
val FieldNode.isStatic get() = access and ACC_STATIC != 0
fun MethodNode.copy() = MethodNode(access, name, desc, null, null).also { accept(it) }
fun ClassNode.method(name: String, desc: String) = methods.firstOrNull { it.name == name && it.desc == desc }

private val COROUTINE_CLASSES = "kotlin/coroutines/jvm/internal/"

/** A suspend function's own saved position. Its class goes with one version of that function's body. */
val ClassNode.isContinuation get() = superName == COROUTINE_CLASSES + "ContinuationImpl"

/**
 * Whether the compiler named the class: lambdas, anonymous objects, continuations. Their numbers shift as code is added
 * above them, so one of these never stands for the class of the same name in another build.
 */
val ClassNode.isGenerated
    get() = outerClass != null || superName?.startsWith(COROUTINE_CLASSES) == true || superName == "kotlin/jvm/internal/Lambda" ||
        "ComposableSingletons$" in name || name.endsWith("\$WhenMappings")

/** A lambda's body, numbered by the compiler. */
val MethodNode.isLambdaBody get() = LAMBDA.containsMatchIn(name)
private val LAMBDA = Regex("""\${'$'}lambda\${'$'}|^lambda\${'$'}""")

/**
 * The functions of a class that make or draw a screen, by a key that stays the same over edits. Lambdas without captures
 * are kept in a class of their own and named after their place in the source, so those go by their order.
 */
fun ClassNode.drawing(): List<Pair<String, MethodNode>> {
    val all = methods.filter { m -> COMPOSER in m.desc || "ComposableSingletons$" in name }
    return if ("ComposableSingletons$" !in name) all.map { it.name + it.desc to it }
    else all.groupBy { it.desc + it.isLambdaBody }.flatMap { (kind, same) -> same.mapIndexed { index, m -> "$kind#$index/${same.size}" to m } }
}

/** Finds which NEW each constructor call completes; the call to this(...) or super(...) completes none. */
fun constructorCalls(code: InsnList): Map<MethodInsnNode, TypeInsnNode?> {
    val open = ArrayDeque<TypeInsnNode>()
    val calls = LinkedHashMap<MethodInsnNode, TypeInsnNode?>()
    for (insn in code) when {
        insn.opcode == NEW -> open.addLast(insn as TypeInsnNode)
        insn is MethodInsnNode && insn.name == "<init>" -> calls[insn] = if (open.lastOrNull()?.desc == insn.owner) open.removeLast() else null
    }
    return calls
}
