package dev.kodok.shell.session

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.kodok.client.ConnectionEvent
import dev.kodok.client.DevServerConnection
import dev.kodok.client.ServerAddress
import dev.kodok.protocol.AgentResult
import dev.kodok.protocol.ClientMessage
import dev.kodok.protocol.PartKind
import dev.kodok.protocol.ServerMessage
import dev.kodok.shell.KodokApplication
import dev.kodok.shell.agent.AppAgent
import dev.kodok.shell.bundle.AppLoader
import dev.kodok.shell.bundle.AppResources
import dev.kodok.shell.bundle.AppSavedState
import dev.kodok.shell.bundle.AppViewModels
import dev.kodok.shell.home.LauncherIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One open app: its link to [server] and the build it shows. Lives as long as its task. */
class SessionViewModel(private val app: KodokApplication, server: ServerAddress) : ViewModel() {

    private val _session = MutableStateFlow(Session(server))
    val session: StateFlow<Session> = _session.asStateFlow()

    private var connection: Job? = null

    private val mainThread = Handler(Looper.getMainLooper())

    /**
     * The newest build the server announced, so Reload can start it over without the network. Null once edits
     * went into the running app: the PC has to make the whole app then.
     */
    private var latestBundle: ServerMessage.BundleReady? = null

    /** The next whole app starts over, without the state of the one before. */
    private var startOver = false

    /** What an app kept that crashed on an edit, for the whole app that replaces it. */
    private var rescued: AppSavedState? = null

    private var replacing = false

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
        rescued = null
        val bundle = latestBundle
        startOver = bundle == null
        if (_session.value.link !is Link.Connected) connect() else if (bundle == null) askForWhole()
        if (bundle != null) viewModelScope.launch { show(bundle, fresh = true) }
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
     * with a way to start it again. False when no app is running, so the crash is Kodok's own.
     */
    private fun appCrashed(error: Throwable): Boolean {
        val crashed = _session.value.app ?: return false
        // An edit put into the running app may be what fails: the whole app again, which keeps what a save keeps.
        if (crashed.isPatched && (crashed.justPatched || error.isFromPatch()) && send != null) {
            if (replacing) return true
            replacing = true
            send?.invoke(ClientMessage.Crash(error.stackTraceToString()))
            mainThread.post {
                replacing = false
                crashed.savedState.detach()
                rescued = crashed.savedState
                _session.update { it.copy(app = null) }
                crashed.retire()
                shownIn?.recreate()
                askForWhole()
            }
            return true
        }
        // The state carried over from the last build may be what the changed code fails on: once more, without it.
        if (crashed.restored && crashed.justStarted) {
            _session.update { it.copy(app = null) }
            mainThread.post {
                crashed.retire()
                shownIn?.recreate()
                reload()
            }
            return true
        }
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

    /** Asks the PC for the whole app, not only the last edit. */
    private fun askForWhole() {
        latestBundle = null
        _session.update { it.copy(building = send != null) }
        send?.invoke(ClientMessage.NeedWhole)
    }

    override fun onCleared() {
        app.launcherIcons.forget(this)
        _session.value.app?.retire()
    }

    private fun connect() {
        connection?.cancel()
        _session.update { it.copy(link = Link.Connecting, building = false) }
        connection = viewModelScope.launch {
            DevServerConnection(app.httpClient, _session.value.server, ::hello).events().collect(::handle)
        }
    }

    private fun hello() = app.hello.copy(takesPatches = true, running = _session.value.app?.bundleId.takeUnless { startOver })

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
            is ConnectionEvent.Lost -> {
                send = null
                _session.update { session ->
                    if (session.link is Link.Rejected) session else session.copy(link = Link.Reconnecting(event.reason), building = false)
                }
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
                ServerMessage.SaveVersion -> Unit // for development builds: Kodok always runs the newest
                is ServerMessage.BuildFailed -> _session.update {
                    it.copy(building = false, problem = Problem.BuildFailed(message.diagnostics))
                }
                is ServerMessage.BundleReady -> {
                    latestBundle = message
                    show(message, fresh = startOver)
                    startOver = false
                }
                is ServerMessage.Patch -> patch(message)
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

    /** Puts an edit into the running app. Whatever goes wrong, the whole app does it. */
    private suspend fun patch(patch: ServerMessage.Patch) {
        val running = _session.value.app
        if (running == null || startOver || (running.bundleId != patch.onto && running.bundleId != patch.id)) return askForWhole()
        if (running.bundleId != patch.id) {
            try {
                val files = patch.parts.map { app.parts.get(_session.value.server, it) }
                val code = withContext(Dispatchers.IO) { files.map { it.readBytes() } }
                if (_session.value.app !== running) return // it crashed or started over meanwhile, and asked for what it needs
                running.patch(patch.id, patch.entry, code)
                latestBundle = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w("Kodok", "The edit did not go into the running app", e)
                return askForWhole()
            }
        }
        _session.update { it.copy(building = false, problem = null) }
    }

    /** Fetches (or reuses) the bundle's parts and swaps it in; the last working app stays up if that fails. */
    private suspend fun show(bundle: ServerMessage.BundleReady, fresh: Boolean) {
        val previous = _session.value.app
        if (!fresh && previous?.bundleId == bundle.id) {
            return _session.update { it.copy(building = false, problem = null) }
        }
        val loaded = try {
            load(bundle) { code -> if (fresh) null else (_session.value.app?.savedState ?: rescued)?.carryOver(code) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return _session.update { it.copy(building = false, problem = Problem.LoadFailed(e.stackTraceToString())) }
        }
        rescued = null
        _session.update { it.copy(app = loaded, building = false, problem = null) }
        previous?.retire()
    }

    /** [state]: what the new instance starts from, given its class loader; null for a fresh start. */
    private suspend fun load(bundle: ServerMessage.BundleReady, state: (ClassLoader) -> AppSavedState?): RunningApp {
        val server = _session.value.server
        val files = bundle.parts.map { it.kind to app.parts.get(server, it) }
        fun of(kind: PartKind) = files.filter { it.first == kind }.map { it.second }
        val code = of(PartKind.Dex).ifEmpty { error("The bundle has no code") }
        val resources = of(PartKind.Resources).singleOrNull()?.let { table -> AppResources.open(app, table) }
        val entry = AppLoader.load(code, of(PartKind.Library), bundle.ownPackages)
        // Last, with nothing left to wait for: what was typed while the build loaded is kept too.
        val savedState = state(entry.javaClass.classLoader!!) ?: AppSavedState()
        return RunningApp(bundle.id, entry, resources, AppViewModels(app), savedState)
    }
}

/** Whether this is what code put together wrongly throws, rather than a mistake in it. */
private fun Throwable.isFromPatch() = generateSequence(this) { it.cause }.take(20).any { it is LinkageError || it is ClassNotFoundException }

/** What Kodok's home-screen icon shows for this session; null before it has an app or a build. */
private fun Session.iconState(): LauncherIcons.State? = when {
    building -> LauncherIcons.State.Building
    problem != null -> LauncherIcons.State.Failed
    app != null -> LauncherIcons.State.Running
    else -> null
}
