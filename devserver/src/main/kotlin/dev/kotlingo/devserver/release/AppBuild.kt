package dev.kotlingo.devserver.release

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.discovery.GradleProject
import dev.kotlingo.devserver.project.kotlingoFolder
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
import dev.kotlingo.devserver.discovery.GradleSteps
import kotlin.time.TimeSource

/** `kotlingo build <profile>`: the project's own Gradle build makes the app, which lands in .kotlingo/dist. */
class AppBuild(private val gradle: GradleProject, private val devClientFolder: Path) {

    /**
     * The built file, copied to the project's dist folder; null when the build failed. A development
     * build made for [devServer] (`kotlingo://host:port`) connects to it on its first start. [started]
     * gets the Gradle process, for whoever may stop it; [stopped] says whether they did.
     */
    fun run(profile: BuildProfile, devServer: String? = null, started: (Process) -> Unit = {}, stopped: () -> Boolean = { false }): Path? {
        Console.info("Building the ${profile.id} ${profile.extension.uppercase()}: ${profile.description}")
        val start = TimeSource.Monotonic.markNow()
        val properties = if (profile != BuildProfile.Development) emptyMap()
            else mapOf("kotlingo.devClientDir" to devClientFolder.toString()) + listOfNotNull(devServer?.let { "kotlingo.devServer" to it })
        val built = gradle.build(profile.id, properties, started) ?: run {
            if (stopped()) return null
            Console.error("The ${profile.id} build failed; Gradle's reason is above.")
            return null
        }
        built.notes.forEach { Console.info(it) }
        val artifact = newest(built.outputs, profile.extension) ?: run {
            Console.error("Gradle finished, but there is no .${profile.extension} in ${built.outputs}")
            return null
        }
        val dist = kotlingoFolder(gradle.root).resolve("dist").createDirectories()
        val name = "${built.applicationId.ifEmpty { gradle.root.name }}-${profile.id}.${profile.extension}"
        val copy = Files.copy(artifact, dist.resolve(name), StandardCopyOption.REPLACE_EXISTING)
        val time = GradleSteps.minutes(start.elapsedNow().inWholeSeconds)
        Console.success("Built ${copy.name} (${copy.fileSize() / 1024 / 1024} MB) in $time: $copy")
        return copy
    }

    private fun newest(folder: Path, extension: String): Path? =
        if (!Files.isDirectory(folder)) null
        else Files.walk(folder).use { paths ->
            paths.asSequence().filter { it.isRegularFile() && it.extension == extension }.maxByOrNull { it.getLastModifiedTime() }
        }
}
