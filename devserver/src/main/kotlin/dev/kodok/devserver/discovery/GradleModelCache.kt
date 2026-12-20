package dev.kodok.devserver.discovery

import dev.kodok.devserver.project.kodokFolder
import dev.kodok.protocol.sha256Hex
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What Gradle last said about a project, kept in `.kodok/gradle-model.json`. Asking Gradle takes
 * from seconds to minutes; while no build file has changed, the answer is the same, so `kodok start`
 * reuses it. Any change to a Gradle file, the version catalog or gradle.properties asks Gradle again,
 * and so does a library file Gradle's cache has since deleted.
 */
internal class GradleModelCache(private val root: Path, private val initScript: Path, private val devClient: Boolean) {

    @Serializable
    private class Entry(val key: String, val modules: List<ModuleModel>)

    // One per way of asking: a dev server can serve the Kodok app and the development build at once.
    private val file = kodokFolder(root).resolve(if (devClient) "gradle-model-dev-client.json" else "gradle-model.json")

    fun read(): List<ModuleModel>? {
        if (!file.exists()) return null
        val entry = runCatching { json.decodeFromString(Entry.serializer(), file.readText()) }.getOrNull() ?: return null
        return entry.modules.takeIf { entry.key == key() && it.all(::filesExist) }
    }

    fun write(modules: List<ModuleModel>) {
        file.writeText(json.encodeToString(Entry.serializer(), Entry(key(), modules)))
    }

    /** A hash of every file that decides what Gradle reports, and of how it was asked. */
    private fun key(): String {
        val parts = buildFiles().joinToString("") { "${root.relativize(it)}:${sha256Hex(it.readBytes())};" }
        // The script's text too: a newer Kodok may ask Gradle for more than the one that wrote the answer.
        val script = if (initScript.exists()) sha256Hex(initScript.readBytes()) else ""
        return sha256Hex("$initScript|$script|$devClient|$parts".toByteArray())
    }

    /** Build files, without going into outputs or source sets: those can hold many thousands of files. */
    private fun buildFiles(): List<Path> {
        val found = mutableListOf<Path>()
        Files.walkFileTree(root, emptySet(), MAX_DEPTH, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult =
                if (dir != root && dir.name in SKIPPED && !(dir.name == "src" && inBuildLogic(dir))) FileVisitResult.SKIP_SUBTREE
                else FileVisitResult.CONTINUE

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                // Convention plugins in buildSrc or build-logic are Kotlin code that shapes the build.
                if (attrs.isRegularFile && (isBuildFile(file.name) || inBuildLogic(file) && file.name.endsWith(".kt"))) found.add(file)
                return FileVisitResult.CONTINUE
            }
        })
        return found.sorted()
    }

    private fun inBuildLogic(path: Path): Boolean = root.relativize(path).firstOrNull()?.name in BUILD_LOGIC

    private fun filesExist(module: ModuleModel): Boolean =
        listOfNotNull(module.manifest, module.rClassJar).all { Path(it).exists() } &&
            module.libraries.all { library -> (library.jars + library.compileJars).all { Path(it).exists() } }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        const val MAX_DEPTH = 12

        /** Folders with no build files in them: outputs, caches, and source sets. */
        val SKIPPED = setOf("build", ".gradle", ".kodok", ".git", ".idea", "node_modules", "src")
        val BUILD_LOGIC = setOf("buildSrc", "build-logic")

        fun isBuildFile(name: String): Boolean =
            name.endsWith(".gradle") || name.endsWith(".gradle.kts") || name.endsWith(".versions.toml") ||
                name == "gradle.properties" || name == "local.properties" || name == "gradle-wrapper.properties"
    }
}
