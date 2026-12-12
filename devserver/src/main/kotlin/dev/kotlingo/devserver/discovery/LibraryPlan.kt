package dev.kotlingo.devserver.discovery

import dev.kotlingo.devserver.project.RuntimeManifest
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

/**
 * Where each library the app uses comes from, the way Expo Go splits JavaScript from native code:
 *
 * - **built in**: the Kotlin Go app carries it; the app uses the Kotlin Go app's version.
 * - **sent**: plain JVM code (with its Android resources), dexed on this computer and downloaded once.
 * - **limited**: sent too, but part of it cannot work without a build of the app itself: native code,
 *   components it declares in its manifest, or a Gradle plugin that changes code at build time.
 */
class LibraryPlan private constructor(
    val builtIn: List<LibraryModel>,
    val sent: List<LibraryModel>,
    /** Library id or plugin name → why it will not fully work in Kotlin Go. */
    val limits: Map<String, String>,
    /** Libraries the project wants newer than the Kotlin Go app has: `id` → the app's version. */
    val olderInShell: Map<String, String>,
) {
    /** Jars the app's code compiles against beyond the shell's own. */
    val compileJars: List<Path> get() = sent.flatMap { it.compileJars }.map(::Path)

    /** Jars dexed into the library parts. */
    val runtimeJars: List<Path> get() = sent.flatMap { it.jars }.map(::Path)

    val resourceFolders: List<Path> get() = sent.flatMap { it.resources }.map(::Path)

    /** Assets of the sent libraries; the shell's own libraries have theirs in the shell. */
    val assetFolders: List<Path> get() = sent.flatMap { it.assets }.map(::Path)

    /** Packages of the sent libraries' R classes, read from their manifests. */
    val resourcePackages: List<String>
        get() = sent.filter { it.resources.isNotEmpty() }.mapNotNull { library ->
            library.manifest?.let(::Path)?.takeIf { it.exists() }?.readText()?.let { PACKAGE.find(it)?.groupValues?.get(1) }
        }.distinct()

    /** A few lines for the terminal: what is sent, and what will not fully work. */
    fun summary(): String = buildString {
        append("${builtIn.size} libraries built into Kotlin Go")
        if (sent.isNotEmpty()) append(", ${sent.size} sent to the phone (${sent.joinToString { it.key.substringAfter(':') }})")
        olderInShell.forEach { (id, shellVersion) -> append("\n    ! $id: Kotlin Go has $shellVersion; the app runs with that") }
        limits.forEach { (what, why) -> append("\n    ! $what: $why") }
    }

    companion object {
        private val PACKAGE = Regex("""\bpackage="([\w.]+)"""")
        private val COMPONENT = Regex("""<(service|receiver|provider|activity)\b""")

        /** Empty since Kotlin 1.8, kept so old dependency declarations resolve: their version never matters. */
        private val EMPTY_ARTIFACTS = setOf("org.jetbrains.kotlin:kotlin-stdlib-jdk7", "org.jetbrains.kotlin:kotlin-stdlib-jdk8")

        fun of(app: ModuleModel, runtime: RuntimeManifest): LibraryPlan {
            val shell = runtime.components.associate { it.substringBeforeLast(':') to it.substringAfterLast(':') }
            val (builtIn, sent) = app.libraries.partition { it.key in shell }
            val limits = buildMap {
                app.buildTimePlugins.forEach { put(it, "changes the app's code while Gradle builds it; that code is missing in Kotlin Go") }
                sent.forEach { library ->
                    val components = library.manifest?.let(::Path)?.takeIf { it.exists() }?.readText()
                        ?.let { COMPONENT.findAll(it).map { match -> match.groupValues[1] }.toSet() }.orEmpty()
                    when {
                        library.nativeCode -> put(library.id, "has native code, which only a build of the app can carry")
                        components.isNotEmpty() -> put(library.id, "its manifest declares ${components.joinToString(", ")} components, which Kotlin Go cannot start")
                    }
                }
            }
            val older = builtIn.filterNot { it.key in EMPTY_ARTIFACTS }.mapNotNull { library ->
                val shellVersion = shell.getValue(library.key)
                library.id.takeIf { isNewer(library.version, shellVersion) }?.let { it to shellVersion }
            }.toMap()
            return LibraryPlan(builtIn, sent, limits, older)
        }

        /** Whether version [a] is newer than [b], comparing numeric parts (1.10.0 > 1.9.2). */
        internal fun isNewer(a: String, b: String): Boolean {
            val left = a.split('.', '-').map { it.toIntOrNull() }
            val right = b.split('.', '-').map { it.toIntOrNull() }
            for (i in 0 until maxOf(left.size, right.size)) {
                val x = left.getOrNull(i) ?: return false
                val y = right.getOrNull(i) ?: return true
                if (x != y) return x > y
            }
            return false
        }
    }
}
