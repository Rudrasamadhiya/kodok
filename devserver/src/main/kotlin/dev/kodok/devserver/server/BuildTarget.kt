package dev.kodok.devserver.server

import dev.kodok.devserver.build.Bundle
import dev.kodok.devserver.build.BuildPipeline
import dev.kodok.devserver.project.Project
import dev.kodok.protocol.BundlePart
import dev.kodok.protocol.Diagnostic
import dev.kodok.protocol.ServerMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration

/**
 * One kind of phone the dev server builds for: the Kodok app, or the app's own development build.
 * Each has its project as Gradle describes it for that kind, and its own build state the phones follow.
 */
class BuildTarget(val project: Project, val pipeline: BuildPipeline) {
    internal val state = MutableStateFlow<BuildState>(BuildState.Building)

    /** Whether a build has worked since the server started: after that, a failed one is the developer's to fix. */
    internal var built = false
}

internal sealed interface BuildState {
    /** What tells a phone, given the build it runs. Null when only the whole app will do, and this is a patch. */
    fun messagesFor(running: String?): List<ServerMessage>?

    data object Building : BuildState {
        override fun messagesFor(running: String?) = listOf(ServerMessage.Building)
    }

    class Ready(val bundle: Bundle, private val buildTime: Duration, private val ownPackages: List<String>) : BuildState {
        override fun messagesFor(running: String?): List<ServerMessage>? {
            if (bundle.patch == null) {
                return listOf(ServerMessage.BundleReady(bundle.id, bundle.announced(), buildTime.inWholeMilliseconds, ownPackages))
            }
            val line = bundle.line.toList()
            val missed = line.indexOfFirst { it.id == running }
            if (missed < 0) return null
            // With nothing missed, the last one again: it says that the build is done.
            return line.take(missed.coerceAtLeast(1)).reversed().mapNotNull { each ->
                each.patch?.let { ServerMessage.Patch(each.id, it.onto.id, it.entry, each.announced()) }
            }
        }

        private fun Bundle.announced() = parts.map { BundlePart(it.kind, it.hash, it.bytes.size) }
    }

    class Failed(val errors: List<Diagnostic>) : BuildState {
        override fun messagesFor(running: String?) = listOf(ServerMessage.BuildFailed(errors))
    }
}
