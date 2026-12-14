package dev.kotlingo.shell.session

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.kotlingo.client.ConnectionEvent
import dev.kotlingo.client.DevServerConnection
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.protocol.AgentResult
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.PartKind
import dev.kotlingo.protocol.ServerMessage
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.agent.AppAgent
import dev.kotlingo.shell.bundle.AppLoader
import dev.kotlingo.shell.bundle.AppResources
import dev.kotlingo.shell.bundle.AppViewModels
import dev.kotlingo.shell.home.LauncherIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One open app: its link to [server] and the build it shows. Lives as long as its task. */
class SessionViewModel(private val app: KotlinGoApplication, server: ServerAddress) : ViewModel() {

    private val _session = MutableStateFlow(Session(server))
    val session: StateFlow<Session> = _session.asStateFlow()

    private var connection: Job? = null

    private val mainThread = Handler(Looper.getMainLooper())

    /** The newest build the server announced, so Reload can start it over without the network. */
    private var latestBundle: ServerMessage.BundleReady? = null

    /** Writes to the current connection; null while there is none. */
    private var send: ((ClientMessage) -> Unit)? = null

    /** The activity showing this session while it is started, for AI agents to act on. */
    private var shownIn: ComponentActivity? = null
    private val agent = AppAgent(activity = { shownIn }, session = { _session.value }, reload = ::reload)

    init {
        connect()
        viewModelScope.launch {
            session.collect { app.launcherIcons.report(this@SessionViewModel, it.iconState()) }
        }
    }

    /** Starts the app over from its current build: fresh screens, fresh ViewModels. */
    fun reload() {
        if (_session.value.link !is Link.Connected) connect()
        val bundle = latestBundle ?: return
        viewModelScope.launch { show(bundle, fresh = true) }
    }

    /** Drops any waiting between attempts and tries the server right now. */
    fun reconnectNow() {
        if (_session.value.link !is Link.Connected) connect()
    }

    fun dismissProblem() = _session.update { it.copy(problem = null) }

    /** [activity] shows this session now, or nothing does when null. */
    fun shownIn(activity: ComponentActivity?) {
        shownIn = activity
        val crashes = app.crashes
        if (activity != null) {
            crashes.onAppCrash = ::appCrashed
            crashes.server = _session.value.server
        } else if (crashes.onAppCrash == ::appCrashed) {
            crashes.onAppCrash = null
            crashes.server = null
        }
    }

    /**
     * What the app in front threw, on any thread: it goes, its terminal hears why, and the screen says so
     * with a way to start it again. False when no app is running, so the crash is Kotlin Go's own.
     */
    private fun appCrashed(error: Throwable): Boolean {
        val crashed = _session.value.app ?: return false
        val stackTrace = error.stackTraceToString()
        // The exception at the bottom of the chain says what went wrong; the ones above only wrap it.
        val root = generateSequence(error) { it.cause }.last()
        val cause = "${root.javaClass.simpleName}: ${root.message.orEmpty()}".removeSuffix(": ")
        _session.update { it.copy(app = null, building = false, problem = Problem.Crashed(stackTrace, cause)) }
        send?.invoke(ClientMessage.Crash(stackTrace))
        mainThread.post {
            crashed.retire()
            // The crash may have stopped the window's Compose mid-frame; a new activity draws with a fresh one.
            shownIn?.recreate()
        }
        return true
    }

    override fun onCleared() {
        app.launcherIcons.forget(this)
        _session.value.app?.retire()
    }

    private fun connect() {
        connection?.cancel()
        _session.update { it.copy(link = Link.Connecting, building = false) }
        connection = viewModelScope.launch {
            DevServerConnection(app.httpClient, _session.value.server, app.hello).events().collect(::handle)
        }
    }

    private suspend fun handle(event: ConnectionEvent) {
        when (event) {
            is ConnectionEvent.Opened -> {
                send = event.send
                // Only the server whose app crashed: another project's terminal would show a stranger's crash.
                val crash = app.unsentCrash.get()
                if (crash?.server == _session.value.server && app.unsentCrash.compareAndSet(crash, null)) {
                    event.send(ClientMessage.Crash(crash.stackTrace))
                }
            }
            is ConnectionEvent.Lost -> _session.update { session ->
                if (session.link is Link.Rejected) session else session.copy(link = Link.Reconnecting(event.reason), building = false)
            }
            is ConnectionEvent.Received -> when (val message = event.message) {
                is ServerMessage.Welcome -> {
                    app.projects.named(_session.value.server, message.projectName)
                    _session.update { it.copy(link = Link.Connected(message.projectName), projectName = message.projectName) }
                }
                is ServerMessage.Rejected -> {
                    _session.update { it.copy(link = Link.Rejected(message.reason)) }
                    connection?.cancel() // retrying on its own cannot help
                }
                ServerMessage.Building -> _session.update { it.copy(building = true) }
                ServerMessage.SaveVersion -> Unit // for development builds: Kotlin Go always runs the newest
                is ServerMessage.BuildFailed -> _session.update {
                    it.copy(building = false, problem = Problem.BuildFailed(message.diagnostics))
                }
                is ServerMessage.BundleReady -> {
                    latestBundle = message
                    show(message, fresh = false)
                }
                is ServerMessage.AgentRequest -> {
                    val reply = send
                    viewModelScope.launch {
                        val result = try {
                            agent.run(message.command)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AgentResult("The phone failed: ${e.stackTraceToString().take(2000)}", failed = true)
                        }
                        reply?.invoke(ClientMessage.AgentReply(message.id, result))
                    }
                }
            }
        }
    }

    /** Fetches (or reuses) the bundle's parts and swaps it in; the last working app stays up if that fails. */
    private suspend fun show(bundle: ServerMessage.BundleReady, fresh: Boolean) {
        val previous = _session.value.app
        if (!fresh && previous?.bundleId == bundle.id) {
            return _session.update { it.copy(building = false, problem = null) }
        }
        val loaded = try {
            load(bundle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return _session.update { it.copy(building = false, problem = Problem.LoadFailed(e.stackTraceToString())) }
        }
        _session.update { it.copy(app = loaded, building = false, problem = null) }
        previous?.retire()
    }

    private suspend fun load(bundle: ServerMessage.BundleReady): RunningApp {
        val server = _session.value.server
        val files = bundle.parts.map { it.kind to app.parts.get(server, it) }
        fun of(kind: PartKind) = files.filter { it.first == kind }.map { it.second }
        val code = of(PartKind.Dex).ifEmpty { error("The bundle has no code") }
        val resources = of(PartKind.Resources).singleOrNull()?.let { table -> AppResources.open(app, table) }
        return RunningApp(bundle.id, AppLoader.load(code, of(PartKind.Library), bundle.ownPackages), resources, AppViewModels(app))
    }
}

/** What Kotlin Go's home-screen icon shows for this session; null before it has an app or a build. */
private fun Session.iconState(): LauncherIcons.State? = when {
    building -> LauncherIcons.State.Building
    problem != null -> LauncherIcons.State.Failed
    app != null -> LauncherIcons.State.Running
    else -> null
}
