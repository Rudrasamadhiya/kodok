package dev.kodok.devserver.release

import dev.kodok.devserver.Console
import dev.kodok.devserver.discovery.GradleProject
import dev.kodok.devserver.project.kodokFolder
import dev.kodok.protocol.DevBuildStatus
import dev.kodok.protocol.DevBuildStatus.State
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
 * One of the app's builds the phone can ask for (Kodok's "Make a development build" and "Make a
 * preview build"), made with Gradle and then served to the phone to install or share: `kodok build`
 * without the terminal. One built before, in .kodok/dist, is ready at once.
 */
class PhoneBuildJob(
    private val root: Path,
    private val devClientFolder: Path,
    private val scope: CoroutineScope,
    private val profile: BuildProfile,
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

    /** Gradle, while it makes this build. */
    @Volatile
    private var gradle: Process? = null

    /** Set when the phone stopped the build, so its end is not reported as a failure. */
    @Volatile
    private var stopped = false

    fun status(): DevBuildStatus = status.get().let { now ->
        if (now.state == State.Ready) now.copy(bytes = apk()?.fileSize() ?: 0) else now
    }

    /** The APK to install, once ready. */
    fun apk(): Path? = previous().takeIf { status.get().state == State.Ready }

    /**
     * Starts making it, unless it is being made now. A development build is made for the dev server at
     * [link], the address the phone reached it at, and connects back to it.
     */
    fun start(link: String) {
        val current = status.get()
        if (current.state == State.Building || current.state == State.Unavailable || !status.compareAndSet(current, DevBuildStatus(State.Building))) return
        Console.info("The phone asked for a ${profile.id} build")
        scope.launch(Dispatchers.IO) {
            val built = try {
                AppBuild(GradleProject.find(root), devClientFolder)
                    .run(
                        profile,
                        devServer = link.takeIf { profile == BuildProfile.Development },
                        started = { process ->
                            gradle = process
                            // Stopped before Gradle had started.
                            if (stopped) end(process)
                        },
                        stopped = { stopped },
                    )
            } catch (e: Exception) {
                Console.error("The ${profile.id} build failed: ${e.message}")
                null
            } finally {
                gradle = null
            }
            if (stopped) {
                stopped = false
                return@launch status.set(if (previous() != null) DevBuildStatus(State.Ready) else DevBuildStatus(State.None))
            }
            status.set(
                if (built != null) DevBuildStatus(State.Ready)
                else DevBuildStatus(State.Failed, message = "The build failed. Its reason is in the terminal running kodok start."),
            )
            if (built != null) Console.info("The phone can install it now: tap Install on the phone")
        }
    }

    /**
     * Stops the build being made, for a phone that asked for it by mistake. Gradle's own process goes with
     * its children: on Windows gradlew.bat would leave the Java process behind. The daemon cancels the build
     * when its client goes.
     */
    fun stop() {
        if (status.get().state != State.Building || stopped) return
        stopped = true
        Console.info("The phone stopped the ${profile.id} build")
        gradle?.let(::end)
    }

    private fun end(process: Process) {
        process.toHandle().descendants().forEach { it.destroy() }
        process.destroy()
    }

    /** The newest APK of this profile in .kodok/dist, as [AppBuild] names it. */
    private fun previous(): Path? {
        val dist = kodokFolder(root).resolve("dist")
        if (!Files.isDirectory(dist)) return null
        return Files.list(dist).use { files ->
            files.asSequence()
                .filter { it.isRegularFile() && it.name.endsWith("-${profile.id}.apk") }
                .maxByOrNull { Files.getLastModifiedTime(it) }
        }
    }
}
