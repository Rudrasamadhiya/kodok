package dev.kotlingo.shell.session

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.PartKind
import dev.kotlingo.protocol.ServerMessage
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.bundle.AppLoader
import dev.kotlingo.shell.bundle.AppResources
import dev.kotlingo.shell.bundle.AppViewModels
import dev.kotlingo.shell.net.ConnectionEvent
import dev.kotlingo.shell.net.DevServerConnection
import dev.kotlingo.shell.net.ServerAddress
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

    /** The newest build the server announced, so Reload can start it over without the network. */
    private var latestBundle: ServerMessage.BundleReady? = null

    init {
        connect()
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

    override fun onCleared() {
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
            is ConnectionEvent.Opened -> app.unsentCrash.getAndSet(null)?.let { event.send(ClientMessage.Crash(it)) }
            is ConnectionEvent.Lost -> _session.update { session ->
                if (session.link is Link.Rejected) session else session.copy(link = Link.Reconnecting(event.reason), building = false)
            }
            is ConnectionEvent.Received -> when (val message = event.message) {
                is ServerMessage.Welcome -> _session.update {
                    it.copy(link = Link.Connected(message.projectName), projectName = message.projectName)
                }
                is ServerMessage.Rejected -> {
                    _session.update { it.copy(link = Link.Rejected(message.reason)) }
                    connection?.cancel() // retrying on its own cannot help
                }
                ServerMessage.Building -> _session.update { it.copy(building = true) }
                is ServerMessage.BuildFailed -> _session.update {
                    it.copy(building = false, problem = Problem.BuildFailed(message.diagnostics))
                }
                is ServerMessage.BundleReady -> {
                    latestBundle = message
                    show(message, fresh = false)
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
        val resources = of(PartKind.Resources).singleOrNull()?.let { table ->
            check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                "This app has Android resources; Kotlin Go loads them on Android 11 and newer"
            }
            AppResources.open(table)
        }
        return RunningApp(bundle.id, AppLoader.load(code, of(PartKind.Library)), resources, AppViewModels(app))
    }
}
