package dev.kotlingo.devserver.release

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.discovery.GradleProject
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.extension
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.streams.asSequence

/** `kotlingo build <profile>`: the project's own Gradle build makes the app, which lands in .kotlingo/dist. */
class AppBuild(private val gradle: GradleProject, private val devClientFolder: Path) {

    /** The built file, copied to the project's dist folder; null when the build failed. */
    fun run(profile: BuildProfile): Path? {
        Console.info("Building the ${profile.id} ${profile.extension.uppercase()}: ${profile.description}")
        val properties = if (profile == BuildProfile.Development) mapOf("kotlingo.devClientDir" to devClientFolder.toString()) else emptyMap()
        val built = gradle.build(profile.id, properties) ?: run {
            Console.error("The ${profile.id} build failed; Gradle's reason is above.")
            return null
        }
        built.notes.forEach { Console.info(it) }
        val artifact = newest(built.outputs, profile.extension) ?: run {
            Console.error("Gradle finished, but there is no .${profile.extension} in ${built.outputs}")
            return null
        }
        val dist = gradle.root.resolve(".kotlingo/dist").createDirectories()
        val name = "${built.applicationId.ifEmpty { gradle.root.name }}-${profile.id}.${profile.extension}"
        val copy = Files.copy(artifact, dist.resolve(name), StandardCopyOption.REPLACE_EXISTING)
        Console.success("Built ${copy.name} (${copy.fileSize() / 1024 / 1024} MB): $copy")
        return copy
    }

    private fun newest(folder: Path, extension: String): Path? =
        if (!Files.isDirectory(folder)) null
        else Files.walk(folder).use { paths ->
            paths.asSequence().filter { it.isRegularFile() && it.extension == extension }.maxByOrNull { it.getLastModifiedTime() }
        }
}
