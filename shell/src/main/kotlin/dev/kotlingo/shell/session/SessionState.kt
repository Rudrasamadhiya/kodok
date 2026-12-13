package dev.kotlingo.shell.session

import android.app.Application
import android.content.Context
import dev.kotlingo.api.KotlinGoEntry
import dev.kotlingo.protocol.Diagnostic
import dev.kotlingo.shell.bundle.AppResources
import dev.kotlingo.shell.bundle.AppViewModels
import dev.kotlingo.client.ServerAddress

/** Everything one open app (one dev server, one task in Recents) shows. */
data class Session(
    val server: ServerAddress,
    val link: Link = Link.Connecting,
    val app: RunningApp? = null,
    val building: Boolean = false,
    val problem: Problem? = null,
    /** The name the server last gave the project; kept while the link is down. */
    val projectName: String? = null,
) {
    /** What the app is called: the project's name once a server said it, its address before. */
    val title: String get() = projectName ?: server.toString()
}

sealed interface Link {
    data object Connecting : Link
    data class Connected(val projectName: String) : Link
    data class Reconnecting(val reason: String) : Link
    /** The server will not serve this shell; retrying is up to the developer. */
    data class Rejected(val reason: String) : Link
}

/**
 * One loaded instance of the app. Reloading the same build makes a new instance, so its
 * screens and ViewModels start over just as they do after a code change.
 */
class RunningApp(
    val bundleId: String,
    val entry: KotlinGoEntry,
    /** Null when the app has no resources. */
    val resources: AppResources?,
    val viewModels: AppViewModels,
) {
    /** The app's own Application, once [startApplication] ran; null when the app has none. */
    var application: Application? = null
        private set

    private var started = false

    /**
     * Creates and starts the app's Application on [base], once, as Android does before the first screen.
     * What it threw, if it failed: the app cannot run then, but Kotlin Go stays up to say why.
     */
    fun startApplication(base: Context): Throwable? {
        if (started) return null
        started = true
        return try {
            application = entry.createApplication(base)
            null
        } catch (e: Exception) {
            e
        } catch (e: LinkageError) {
            // UnsatisfiedLinkError, from System.loadLibrary: the app's native code is not in Kotlin Go.
            e
        }
    }

    /** Called once another instance replaces this one, or the app is closed. */
    fun retire() {
        viewModels.clear()
        resources?.retire()
    }
}

sealed interface Problem {
    data class BuildFailed(val diagnostics: List<Diagnostic>) : Problem
    data class LoadFailed(val details: String) : Problem
    /** The app threw while it ran; Kotlin Go closed it and stayed up. */
    data class Crashed(val stackTrace: String, val cause: String) : Problem
}
