package dev.kotlingo.shell.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kotlingo.protocol.KOTLINGO_SDK
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.RecentProject
import dev.kotlingo.shell.Settings
import dev.kotlingo.client.FoundServer
import dev.kotlingo.client.LanDiscovery
import dev.kotlingo.client.ServerAddress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class HomeState(
    /** Dev servers announcing themselves on this Wi-Fi. */
    val nearby: List<FoundServer> = emptyList(),
    /** Projects opened before, newest first. */
    val recent: List<RecentProject> = emptyList(),
    val settings: Settings = Settings(),
    /** What is in the address field. */
    val addressInput: String = "",
    val addressError: String? = null,
    /** Stack trace of a crash from the previous run, until dismissed. */
    val lastCrash: String? = null,
    /** While a pull-to-refresh looks for dev servers again. */
    val refreshing: Boolean = false,
    /** Links of the nearby servers already announced (rippled or opened), so each is announced once while it runs. */
    val announced: Set<String> = emptySet(),
) {
    /** A dev server that appeared on this Wi-Fi and was not announced yet: the home screen ripples for it. */
    val arrival: FoundServer? get() = nearby.firstOrNull { it.server.link !in announced }

    val sdk: Int get() = KOTLINGO_SDK
}

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KotlinGoApplication
    private val discovery = LanDiscovery(app, app.httpClient)

    private val form = MutableStateFlow(HomeState(lastCrash = app.lastCrash))

    // A server that goes away is forgotten as announced, so starting it again ripples again.
    private val refreshes = MutableStateFlow(0)

    // A refresh starts looking afresh, as NSD can miss a server or keep one that stopped. The list stays
    // as it was while looking, rather than blinking empty, and is replaced by what is found.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val nearby = refreshes.flatMapLatest { refresh ->
        if (refresh == 0) discovery.servers() else channelFlow {
            var heard = false
            launch {
                delay(REFRESH_WAIT)
                if (!heard) send(emptyList())
                form.update { it.copy(refreshing = false) }
            }
            discovery.servers().drop(1).collect { found ->
                heard = true
                send(found)
            }
        }
    }
        .catch { emitAll(flowOf(emptyList())) }
        .onEach { found ->
            val present = found.mapTo(HashSet()) { it.server.link }
            form.update { it.copy(announced = it.announced intersect present) }
        }

    val state: StateFlow<HomeState> =
        combine(form, nearby, app.projects.projects, app.settings.settings) { form, nearby, recent, settings ->
            form.copy(nearby = nearby, recent = recent, settings = settings)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), form.value)

    fun refresh() {
        form.update { it.copy(refreshing = true) }
        refreshes.update { it + 1 }
    }

    fun onAddressInput(text: String) = form.update { it.copy(addressInput = text, addressError = null) }

    /** The server in the address field, ready to open; null (with an error shown) when it can't be read. */
    fun typedServer(): ServerAddress? {
        val server = ServerAddress.parse(form.value.addressInput)
        if (server == null) {
            form.update { it.copy(addressError = "Enter the link the dev server printed, like kotlingo://192.168.1.5:8081") }
            return null
        }
        form.update { it.copy(addressInput = "") }
        return server
    }

    /** Records that [server] is being opened, so it leads the recent list and is not announced again. */
    fun opened(server: ServerAddress) {
        app.projects.opened(server)
        rippled(server)
    }

    /** The home screen has rippled for [server]; it stays under On this network. */
    fun rippled(server: ServerAddress) = form.update { it.copy(announced = it.announced + server.link) }

    fun forget(server: ServerAddress) = app.projects.forget(server)

    fun clearHistory() = app.projects.clear()

    fun updateSettings(change: (Settings) -> Settings) = app.settings.update(change)

    fun dismissCrash() {
        app.lastCrash = null
        form.update { it.copy(lastCrash = null) }
    }
}

/** How long a refresh looks before showing what it found, nothing included. */
private val REFRESH_WAIT = 1500.milliseconds
