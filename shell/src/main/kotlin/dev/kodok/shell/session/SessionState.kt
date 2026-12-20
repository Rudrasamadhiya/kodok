package dev.kodok.shell.session

import android.app.Application
import android.content.Context
import android.os.SystemClock
import dev.kodok.api.KodokEntry
import dev.kodok.protocol.Diagnostic
import dev.kodok.shell.bundle.AppPatcher
import dev.kodok.shell.bundle.AppResources
import dev.kodok.shell.bundle.AppSavedState
import dev.kodok.shell.bundle.AppViewModels
import dev.kodok.client.ServerAddress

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
 * One loaded instance of the app. A code change makes a new one, which starts from the [savedState] of the
 * one before; Reload makes a new one that starts over. ViewModels are always new.
 */
class RunningApp(
    bundleId: String,
    val entry: KodokEntry,
    /** Null when the app has no resources. */
    val resources: AppResources?,
    val viewModels: AppViewModels,
    val savedState: AppSavedState,
) {
    /** The build it runs. [patch] moves it on. */
    @Volatile
    var bundleId: String = bundleId
        private set

    private val patcher = AppPatcher(entry.javaClass.classLoader!!)
    private var patchedAt: Long? = null

    /** Whether edits were put into it while it ran. */
    val isPatched: Boolean get() = patchedAt != null

    /** Whether the last of them has only just gone in. */
    val justPatched: Boolean get() = patchedAt?.let { SystemClock.elapsedRealtime() - it < PATCH_MILLIS } == true

    /** Puts an edit into it, which makes it build [id]. When this throws, the app has to be loaded again. */
    fun patch(id: String, entry: String, dex: List<ByteArray>) {
        patchedAt = SystemClock.elapsedRealtime()
        patcher.apply(entry, dex)
        bundleId = id
    }

    /** Whether this instance started from another's state, which its changed code may not expect. */
    val restored: Boolean = !savedState.isEmpty

    private val loadedAt = SystemClock.elapsedRealtime()

    /** Whether it has only just started. */
    val justStarted: Boolean get() = SystemClock.elapsedRealtime() - loadedAt < START_MILLIS

    /**
     * The same for every instance. Compose names saved state after where it is on the screen, which counts in the
     * hash of the `key(app)` around it: with a hash of its own, no build would find the state of another.
     */
    override fun hashCode(): Int = 0

    override fun equals(other: Any?): Boolean = this === other

    /** The app's own Application, once [startApplication] ran; null when the app has none. */
    var application: Application? = null
        private set

    private var started = false

    /**
     * Creates and starts the app's Application on [base], once, as Android does before the first screen.
     * What it threw, if it failed: the app cannot run then, but Kodok stays up to say why.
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
            // UnsatisfiedLinkError, from System.loadLibrary: the app's native code is not in Kodok.
            e
        }
    }

    /** Called once another instance replaces this one, or the app is closed. */
    fun retire() {
        viewModels.clear()
        resources?.retire()
    }

    private companion object {
        const val START_MILLIS = 4_000L
        const val PATCH_MILLIS = 10_000L
    }
}

sealed interface Problem {
    data class BuildFailed(val diagnostics: List<Diagnostic>) : Problem
    data class LoadFailed(val details: String) : Problem
    /** The app threw while it ran; Kodok closed it and stayed up. */
    data class Crashed(val stackTrace: String, val cause: String) : Problem
}
