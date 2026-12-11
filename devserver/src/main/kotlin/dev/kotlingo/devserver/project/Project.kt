package dev.kotlingo.devserver.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.readText
import kotlin.streams.asSequence

/** The `kotlingo.json` at the root of an app project. */
@Serializable
private data class ProjectFile(
    val name: String,
    /** Fully qualified `@Composable` function that draws the whole app, like `com.example.App`. */
    val entry: String,
    /** Kotlin source folders, relative to the project root. */
    val sources: List<String> = listOf("src"),
    /** Android resource folders, relative to the project root; later ones override earlier ones. */
    val res: List<String> = emptyList(),
    /** Package of the generated R class, the app's `namespace` in Gradle. Needed with [res]. */
    val namespace: String? = null,
)

/** The project's entry function, split for code generation. */
data class EntryFunction(val packageName: String, val functionName: String) {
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

/** Android resources of a project: where they are, and the package their R class goes in. */
data class ProjectResources(val roots: List<Path>, val namespace: String)

class Project private constructor(
    val root: Path,
    val name: String,
    val entry: EntryFunction,
    val sourceRoots: List<Path>,
    /** Null when the project has no resources. */
    val resources: ProjectResources?,
) {
    /** Where the dev server keeps generated code and build output, inside the project. */
    val workDir: Path = root.resolve(".kotlingo")

    /** Every folder whose changes call for a rebuild. */
    val watchedRoots: List<Path> get() = sourceRoots + resources?.roots.orEmpty()

    fun kotlinSources(): List<Path> = sourceRoots.flatMap { root ->
        Files.walk(root).use { paths -> paths.asSequence().filter { it.extension == "kt" }.toList() }
    }.sorted()

    /** Whether a change to [file] can affect the build. */
    fun isBuildInput(file: Path): Boolean =
        file.extension == "kt" || resources?.roots.orEmpty().any(file::startsWith)

    /** [file] as shown to the developer: relative to the project when it is inside it. */
    fun displayPath(file: Path): String {
        val absolute = file.toAbsolutePath().normalize()
        return if (absolute.startsWith(root)) root.relativize(absolute).toString().replace('\\', '/') else absolute.toString()
    }

    companion object {
        const val FILE_NAME = "kotlingo.json"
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
            return Project(root, config.name, EntryFunction.parse(config.entry), folders(config.sources), resources)
        }
    }
}

private val IDENTIFIER = Regex("[A-Za-z_][A-Za-z0-9_]*")
