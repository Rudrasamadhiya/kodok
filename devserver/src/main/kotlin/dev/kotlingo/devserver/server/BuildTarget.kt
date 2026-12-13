package dev.kotlingo.devserver.server

import dev.kotlingo.devserver.build.Bundle
import dev.kotlingo.devserver.build.BuildPipeline
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.protocol.BundlePart
import dev.kotlingo.protocol.Diagnostic
import dev.kotlingo.protocol.ServerMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration

/**
 * One kind of phone the dev server builds for: the Kotlin Go app, or the app's own development build.
 * Each has its project as Gradle describes it for that kind, and its own build state the phones follow.
 */
class BuildTarget(val project: Project, val pipeline: BuildPipeline) {
    internal val state = MutableStateFlow<BuildState>(BuildState.Building)

    /** Whether a build has worked since the server started: after that, a failed one is the developer's to fix. */
    internal var built = false
}

internal sealed interface BuildState {
    val message: ServerMessage

    data object Building : BuildState {
        override val message = ServerMessage.Building
    }

    class Ready(val bundle: Bundle, buildTime: Duration, ownPackages: List<String>) : BuildState {
        override val message = ServerMessage.BundleReady(
            id = bundle.id,
            parts = bundle.parts.map { BundlePart(it.kind, it.hash, it.bytes.size) },
            buildMillis = buildTime.inWholeMilliseconds,
            ownPackages = ownPackages,
        )
    }

    class Failed(errors: List<Diagnostic>) : BuildState {
        override val message = ServerMessage.BuildFailed(errors)
    }
}
