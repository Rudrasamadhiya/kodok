package dev.kotlingo.devserver.release

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.discovery.GradleProject
import dev.kotlingo.devserver.project.kotlingoFolder
import dev.kotlingo.protocol.DevBuildStatus
import dev.kotlingo.protocol.DevBuildStatus.State
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.fileSize
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.streams.asSequence

/**
 * The project's development build, made when the phone asks for it (Kotlin Go's "Make a development
 * build" button) and then served to it to install: `kotlingo build development` without the terminal.
 * One built before, in .kotlingo/dist, is ready at once.
 */
class DevelopmentBuild(
    private val root: Path,
    private val devClientFolder: Path,
    private val scope: CoroutineScope,
    /** Why this project can't have one, said before anything is built; null when it can. */
    blocker: String?,
) {

    private val status = AtomicReference(
        when {
            blocker != null -> DevBuildStatus(State.Unavailable, message = blocker)
            previous() != null -> DevBuildStatus(State.Ready)
            else -> DevBuildStatus(State.None)
        },
    )

    fun status(): DevBuildStatus = status.get().let { now ->
        if (now.state == State.Ready) now.copy(bytes = apk()?.fileSize() ?: 0) else now
    }

    /** The APK to install, once ready. */
    fun apk(): Path? = previous().takeIf { status.get().state == State.Ready }

    /** Starts making it for the dev server at [link], the address the phone reached it at; unless it is being made now. */
    fun start(link: String) {
        val current = status.get()
        if (current.state == State.Building || current.state == State.Unavailable || !status.compareAndSet(current, DevBuildStatus(State.Building))) return
        Console.info("The phone asked for a development build")
        scope.launch(Dispatchers.IO) {
            val built = try {
                AppBuild(GradleProject.find(root), devClientFolder).run(BuildProfile.Development, devServer = link)
            } catch (e: Exception) {
                Console.error("The development build failed: ${e.message}")
                null
            }
            status.set(
                if (built != null) DevBuildStatus(State.Ready)
                else DevBuildStatus(State.Failed, message = "The build failed. Its reason is in the terminal running kotlingo start."),
            )
            if (built != null) Console.info("The phone can install it now: tap Install on the phone")
        }
    }

    /** The newest development APK in .kotlingo/dist, as [AppBuild] names it. */
    private fun previous(): Path? {
        val dist = kotlingoFolder(root).resolve("dist")
        if (!Files.isDirectory(dist)) return null
        return Files.list(dist).use { files ->
            files.asSequence()
                .filter { it.isRegularFile() && it.name.endsWith("-${BuildProfile.Development.id}.apk") }
                .maxByOrNull { Files.getLastModifiedTime(it) }
        }
    }
}
