package dev.kodok.devserver.discovery

import dev.kodok.devserver.project.RuntimeManifest
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

/**
 * Where each library the app uses comes from, the way Expo Go splits JavaScript from native code:
 *
 * - **built in**: the Kodok app carries it; the app uses the Kodok app's version.
 * - **sent**: plain JVM code (with its Android resources), dexed on this computer and downloaded once.
 *   A library the shell has too is sent when it belongs to one of [OWN_VERSION_FAMILIES] and the app's
 *   version differs from the shell's: the app then loads its own copy (see [ownPackages]).
 * - **limited**: sent too, but part of it cannot work without a build of the app itself: native code,
 *   components it declares in its manifest, or a Gradle plugin that changes code at build time.
 */
class LibraryPlan private constructor(
    val builtIn: List<LibraryModel>,
    val sent: List<LibraryModel>,
    /** Library id or plugin name → why it will not fully work in Kodok. */
    val limits: Map<String, String>,
    /** Libraries whose manifests declare components (services, receivers…) the Kodok app cannot start. */
    val withComponents: List<String>,
    /** Libraries the project wants newer than the Kodok app has: `id` → the app's version. */
    val olderInShell: Map<String, String>,
    /** `group:name` prefixes of the shell's libraries the app's own copies replace. */
    val replaced: List<String>,
    /** Package prefixes of the libraries sent in place of the shell's own, as in `androidx.compose.material3.`. */
    val ownPackages: List<String>,
) {
    /**
     * Jars the app's code compiles against beyond the shell's own. A library only needed at run time
     * (play-services-basement) has no compile jar, but its classes can be supertypes of ones the app
     * uses (GeofencingRequest), so its runtime jar stands in.
     */
    val compileJars: List<Path> get() = sent.flatMap { it.compileJars.ifEmpty { it.jars } }.distinct().map(::Path)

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
        append("${builtIn.size} libraries built into Kodok")
        if (sent.isNotEmpty()) append(", ${sent.size} sent to the phone (${shortList(sent.map { it.key.substringAfter(':') })})")
        olderInShell.forEach { (id, shellVersion) -> append("\n    ! $id: Kodok has $shellVersion; the app runs with that") }
        limits.forEach { (what, why) -> append("\n    ! $what: $why") }
        if (withComponents.isNotEmpty()) {
            // Common (WorkManager, Firebase…) and rarely in the way, so one line for all of them.
            val names = withComponents.map { it.substringBeforeLast(':').substringAfter(':') }
            append("\n    ! ${names.size} libraries declare services or receivers that only a development build starts: ")
            append(shortList(names))
        }
    }

    /** At most a few names, so each note stays on one line. */
    private fun shortList(names: List<String>): String =
        if (names.size <= 4) names.joinToString() else names.take(3).joinToString() + " and ${names.size - 3} more"

    companion object {
        private val PACKAGE = Regex("""\bpackage="([\w.]+)"""")
        private val COMPONENT = Regex("""<(service|receiver|provider|activity)\b""")

        /** Empty since Kotlin 1.8, kept so old dependency declarations resolve: their version never matters. */
        private val EMPTY_ARTIFACTS = setOf("org.jetbrains.kotlin:kotlin-stdlib-jdk7", "org.jetbrains.kotlin:kotlin-stdlib-jdk8")

        fun of(app: ModuleModel, runtime: RuntimeManifest): LibraryPlan {
            // Kodok's own modules are among its components; the app's modules are never those.
            val shell = runtime.components.filterNot(LibraryModel::isModule).associate { sameLibrary(it.substringBeforeLast(':')) to it.substringAfterLast(':') }
            // A family where any version differs comes from the app as a whole: its parts only fit each other.
            val own = OWN_VERSION_FAMILIES.filter { family ->
                app.libraries.any { library ->
                    family.has(library.key) && shell[sameLibrary(library.key)]?.let { featureVersion(it) != featureVersion(library.version) } == true
                }
            }
            val (builtIn, sent) = app.libraries.partition { library ->
                sameLibrary(library.key) in shell && own.none { it.has(library.key) }
            }
            val withComponents = mutableListOf<String>()
            val limits = buildMap {
                app.buildTimePlugins.forEach { put(it, "changes the app's code while Gradle builds it; that code is missing in Kodok") }
                sent.forEach { library ->
                    when {
                        library.nativeCode -> put(library.id, "has native code, which only a build of the app can carry")
                        library.manifest?.let(::Path)?.takeIf { it.exists() }?.readText()?.let(COMPONENT::containsMatchIn) == true ->
                            withComponents += library.id
                    }
                }
            }
            val older = builtIn.filterNot { it.key in EMPTY_ARTIFACTS }.mapNotNull { library ->
                val shellVersion = shell.getValue(sameLibrary(library.key))
                library.id.takeIf { isNewer(library.version, shellVersion) }?.let { it to shellVersion }
            }.toMap()
            return LibraryPlan(builtIn, sent, limits, withComponents, older, own.flatMap { it.members }, own.flatMap { it.packages })
        }

        /** Libraries, by `group:name` prefix, that come as a whole, and the packages of their code. */
        private class Family(val members: List<String>, val packages: List<String>) {
            fun has(key: String) = members.any(key::startsWith)
        }

        /**
         * Libraries an app may bring its own version of, when it differs from the shell's. Their API
         * changes between versions (Material 3 renames MenuAnchorType, OkHttp 5 makes bodies non-null),
         * so an app compiles only against the one it was written for. Only the app's code uses them,
         * never Kodok's around it, so two versions load side by side. A family holds every built-in
         * library that hands the app its types: Coil's OkHttp fetcher takes the app's OkHttpClient.
         */
        private val OWN_VERSION_FAMILIES = listOf(
            Family(listOf("androidx.compose.material3"), listOf("androidx.compose.material3.")),
            Family(listOf("com.squareup.okhttp3:", "io.coil-kt.coil3:coil-network-okhttp"), listOf("okhttp3.", "coil3.network.okhttp.")),
        )

        /** `1.3` of `1.3.1`: patch releases do not change the API. */
        private fun featureVersion(version: String): String = version.split('.').take(2).joinToString(".")

        /**
         * One name for a library across its artifacts: Navigation 2.8 is `navigation-common`, 2.9 and
         * later (Kotlin Multiplatform) `navigation-common-android`. Both are the same classes, and two
         * copies cannot be dexed together.
         */
        internal fun sameLibrary(key: String): String = key.removeSuffix("-android").removeSuffix("-jvm")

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
