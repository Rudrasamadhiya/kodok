package dev.kodok.devserver.project

import dev.kodok.devserver.build.entryAdapterSource
import dev.kodok.devserver.discovery.BuildConfigSource
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.streams.asSequence
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The `kodok.json` at the root of an app project. */
@Serializable
private data class ProjectFile(
    val name: String,
    /** Fully qualified `@Composable` function that draws the whole app, like `com.example.App`. */
    val entry: String,
    /** Kotlin and Java source folders, relative to the project root. */
    val sources: List<String> = listOf("src"),
    /** Android resource folders, relative to the project root; later ones override earlier ones. */
    val res: List<String> = emptyList(),
    /** Package of the generated R class, the app's `namespace` in Gradle. Needed with [res]. */
    val namespace: String? = null,
)

/** The project's entry function, split for code generation. */
data class EntryFunction(
    val packageName: String,
    val functionName: String,
    /** Name of a function next to it that creates the app's Application on a Context, when the app has one. */
    val applicationFunction: String? = null,
) {
    companion object {
        fun parse(qualifiedName: String): EntryFunction {
            val parts = qualifiedName.split('.')
            require(parts.size >= 2 && parts.all(IDENTIFIER::matches)) {
                "\"entry\" must be a fully qualified function name like com.example.App, got \"$qualifiedName\""
            }
            return EntryFunction(parts.dropLast(1).joinToString("."), parts.last())
        }
    }
}

/**
 * Android resources of a project: where they are, and the package their R class goes in.
 * [extraPackages] get an R class too: the project's other modules and libraries with resources.
 * [assets] are folders packed alongside, lowest priority first, for `context.assets` and `asset:///` URIs.
 */
data class ProjectResources(
    val roots: List<Path>,
    val namespace: String,
    val extraPackages: List<String> = emptyList(),
    val assets: List<Path> = emptyList(),
)

/**
 * A development build (`kodok build development`) runs the code instead of the Kodok app: it
 * compiles against the app's own libraries and R class, and the APK installed has the resources.
 */
data class DevClientTarget(val compileJars: List<Path>, val rClassJar: Path, val minSdk: Int)

/** Libraries a project uses beyond the shell's: compiled against, and sent to the phone as library parts. */
data class ProjectLibraries(
    val compileJars: List<Path>,
    val runtimeJars: List<Path>,
    /** `group:name` prefixes of the shell's libraries the app brings its own versions of. */
    val replaced: List<String> = emptyList(),
    /** Package prefixes of those libraries' code, where the app's classes win over the shell's. */
    val ownPackages: List<String> = emptyList(),
) {
    /** Whether the shell's copy of the library `group:name` is left out for the app's own. */
    fun replaces(key: String): Boolean = replaced.any(key::startsWith)

    companion object {
        val NONE = ProjectLibraries(emptyList(), emptyList())
    }
}

class Project(
    val root: Path,
    val name: String,
    /** The `@Composable` function the shell calls to draw the app. */
    val entry: EntryFunction,
    /** Every folder of code to compile, generated ones included. */
    val sourceRoots: List<Path>,
    /** Null when the project has no resources. */
    val resources: ProjectResources?,
    val libraries: ProjectLibraries,
    /** Kotlin compiler plugins the code needs, by short name: compose, serialization, parcelize. */
    val kotlinPlugins: List<String>,
    /** Folders the developer edits: saving a file in them starts a build. */
    val watchedRoots: List<Path>,
    /** Sources Kodok writes for the project on every build, by file name. */
    private val generators: Map<String, () -> String> = emptyMap(),
    /** Set when the code is for a development build of the app rather than the Kodok app. */
    val devClient: DevClientTarget? = null,
    /**
     * Gradle plugins that write part of the app's code while Gradle builds it (Hilt): in the Kodok app
     * that code is missing, so when the app does not build, only a development build can run it.
     */
    val buildTimePlugins: List<String> = emptyList(),
    /** The Kotlin version the app's build uses, `2.1.10`; null when unknown. */
    val kotlinVersion: String? = null,
    /** The app's application id, which its development build is installed as; null for kodok.json projects. */
    val applicationId: String? = null,
    /** Kotlin Multiplatform folders among [sourceRoots] shared with other platforms, each layer building on those before it. */
    private val commonLayers: List<List<Path>> = emptyList(),
) {
    /**
     * Where the dev server keeps generated code and build output, inside the project. Code for the
     * development build has a folder of its own: one dev server builds for both at once.
     */
    val workDir: Path = kodokFolder(root).let { if (devClient != null) it.resolve("dev-client").createDirectories() else it }

    fun kotlinSources(): List<Path> = sources("kt")

    /**
     * [files] in the layers the Kotlin compiler needs them in when some are multiplatform: shared code first,
     * Android code last. Empty when the project has no multiplatform code.
     */
    fun layers(files: List<Path>): List<List<Path>> {
        if (commonLayers.isEmpty()) return emptyList()
        val byLayer = files.groupBy { file ->
            commonLayers.indexOfFirst { roots -> roots.any(file::startsWith) }.let { if (it < 0) commonLayers.size else it }
        }
        return byLayer.toSortedMap().values.toList()
    }

    /**
     * The app's Java files. Left out: R.java, since Kodok makes the R classes from the resources, and each
     * BuildConfig.java that Kodok writes again in Kotlin. A BuildConfig it can't rewrite is compiled as Java.
     */
    fun javaSources(): List<Path> {
        val rewritten = BuildConfigSource.find(sourceRoots).toSet()
        return sources("java").filterNot { it.fileName.toString() == "R.java" || it in rewritten }
    }

    private fun sources(extension: String): List<Path> = sourceRoots.filter(Path::isDirectory).flatMap { root ->
        Files.walk(root).use { paths -> paths.asSequence().filter { it.extension == extension }.toList() }
    }.distinct().sorted()

    /** The generated sources as they should be now: the entry adapter, and whatever the project adds. */
    fun generatedSources(): Map<String, String> =
        // The development build starts its own activities, so it needs no entry adapter.
        (if (devClient != null) emptyMap() else mapOf(ENTRY_ADAPTER to entryAdapterSource(entry))) +
            generators.mapValues { (_, generate) -> generate() }

    /** Whether a change to [file] can affect the build. */
    fun isBuildInput(file: Path): Boolean =
        file.extension == "kt" || file.extension == "java" || resources?.roots.orEmpty().any(file::startsWith)

    /** [file] as shown to the developer: relative to the project when it is inside it. */
    fun displayPath(file: Path): String {
        val absolute = file.toAbsolutePath().normalize()
        return if (absolute.startsWith(root)) root.relativize(absolute).toString().replace('\\', '/') else absolute.toString()
    }

    companion object {
        const val FILE_NAME = "kodok.json"
        private const val ENTRY_ADAPTER = "Entry.kt"
        private val json = Json { ignoreUnknownKeys = true }

        fun load(directory: Path): Project {
            val root = directory.toAbsolutePath().normalize()
            val file = root.resolve(FILE_NAME)
            require(file.exists()) { "No $FILE_NAME in $root" }
            val config = json.decodeFromString(ProjectFile.serializer(), file.readText())

            fun folders(paths: List<String>) = paths.map { root.resolve(it).normalize() }.onEach {
                require(it.isDirectory()) { "Folder $it does not exist" }
            }

            val resources = config.res.takeIf { it.isNotEmpty() }?.let { res ->
                val namespace = requireNotNull(config.namespace) {
                    "\"namespace\" is needed with \"res\": the package of the app's R class, like com.example.app"
                }
                require(namespace.split('.').all(IDENTIFIER::matches)) { "\"namespace\" must be a package name, got \"$namespace\"" }
                ProjectResources(folders(res), namespace)
            }
            val sources = folders(config.sources)
            return Project(
                root = root,
                name = config.name,
                entry = EntryFunction.parse(config.entry),
                sourceRoots = sources,
                resources = resources,
                libraries = ProjectLibraries.NONE,
                // What the shell's own code is compiled with.
                kotlinPlugins = listOf("compose", "serialization"),
                watchedRoots = sources + resources?.roots.orEmpty(),
            )
        }
    }
}

private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")

/**
 * The `.kodok` folder in [root], made if missing. Everything in it is made again by Kodok, so
 * it carries a .gitignore that keeps all of it out of git, the way `.gradle` is kept out.
 */
fun kodokFolder(root: Path): Path {
    val folder = root.resolve(".kodok").createDirectories()
    val ignore = folder.resolve(".gitignore")
    if (!ignore.exists()) ignore.writeText("# Kodok's build cache, made again by kodok start: not for git.\n*\n")
    return folder
}
