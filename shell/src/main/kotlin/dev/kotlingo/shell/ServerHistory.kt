package dev.kotlingo.shell

import android.content.SharedPreferences
import dev.kotlingo.shell.net.ServerAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Dev servers opened before, newest first, so the home screen can offer them again. */
class ServerHistory(private val preferences: SharedPreferences) {

    private val _servers = MutableStateFlow(load())
    val servers: StateFlow<List<ServerAddress>> = _servers.asStateFlow()

    fun remember(server: ServerAddress) = save(listOf(server) + _servers.value.filter { it != server })

    fun forget(server: ServerAddress) = save(_servers.value.filter { it != server })

    private fun save(servers: List<ServerAddress>) {
        val kept = servers.take(MAX)
        _servers.value = kept
        preferences.edit().putString(KEY, kept.joinToString("\n")).apply()
    }

    private fun load(): List<ServerAddress> =
        preferences.getString(KEY, null).orEmpty().lines().mapNotNull(ServerAddress::parse)

    private companion object {
        const val KEY = "recentServers"
        const val MAX = 8
    }
}
