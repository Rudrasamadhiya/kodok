package dev.kotlingo.shell.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.net.ServerAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class HomeState(
    /** What is in the address field. */
    val addressInput: String,
    val addressError: String? = null,
    /** Stack trace of a crash from the previous run, until dismissed. */
    val lastCrash: String? = null,
    /** Dev servers opened before, newest first. */
    val recentServers: List<ServerAddress> = emptyList(),
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as KotlinGoApplication
    private val history = app.servers

    private val form = MutableStateFlow(
        HomeState(addressInput = history.servers.value.firstOrNull()?.toString().orEmpty(), lastCrash = app.lastCrash),
    )

    val state: StateFlow<HomeState> = combine(form, history.servers) { form, servers -> form.copy(recentServers = servers) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), form.value)

    fun onAddressInput(text: String) = form.update { it.copy(addressInput = text, addressError = null) }

    /** The server in the address field, ready to open; null (with an error shown) when it can't be read. */
    fun typedServer(): ServerAddress? {
        val server = ServerAddress.parse(form.value.addressInput)
        if (server == null) {
            form.update { it.copy(addressError = "Enter the address the dev server printed, like 192.168.1.5:8081") }
            return null
        }
        form.update { it.copy(addressInput = server.toString()) }
        return opened(server)
    }

    /** Records that [server] is being opened, so it leads the recent list. */
    fun opened(server: ServerAddress): ServerAddress = server.also(history::remember)

    fun forget(server: ServerAddress) = history.forget(server)

    fun dismissCrash() {
        app.lastCrash = null
        form.update { it.copy(lastCrash = null) }
    }
}
