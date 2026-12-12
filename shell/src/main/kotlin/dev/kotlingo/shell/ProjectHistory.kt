package dev.kotlingo.shell

import android.content.SharedPreferences
import dev.kotlingo.client.ServerAddress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A project opened before: where it was served, what it is called, and when it was last opened. */
data class RecentProject(val server: ServerAddress, val name: String?, val openedAt: Long) {
    val title: String get() = name ?: server.toString()
}

/** Projects opened on this phone, newest first. Kept on the phone only: Kotlin Go has no accounts. */
class ProjectHistory(private val preferences: SharedPreferences) {

    private val _projects = MutableStateFlow(load())
    val projects: StateFlow<List<RecentProject>> = _projects.asStateFlow()

    /** [server] is being opened now, so it leads the list. */
    fun opened(server: ServerAddress) {
        val known = _projects.value.firstOrNull { it.server == server }
        save(listOf(RecentProject(server, known?.name, System.currentTimeMillis())) + _projects.value.filter { it.server != server })
    }

    /** The dev server at [server] said its project is called [name]. */
    fun named(server: ServerAddress, name: String) =
        save(_projects.value.map { if (it.server == server && it.name != name) it.copy(name = name) else it })

    fun forget(server: ServerAddress) = save(_projects.value.filter { it.server != server })

    fun clear() = save(emptyList())

    private fun save(projects: List<RecentProject>) {
        val kept = projects.take(MAX)
        if (kept == _projects.value) return
        _projects.value = kept
        preferences.edit()
            .putString(KEY, kept.joinToString("\n") { listOf(it.server.toString(), it.openedAt, it.name.orEmpty()).joinToString(SEPARATOR) })
            .apply()
    }

    private fun load(): List<RecentProject> =
        preferences.getString(KEY, null).orEmpty().lines().mapNotNull { line ->
            val fields = line.split(SEPARATOR, limit = 3)
            val server = ServerAddress.parse(fields[0]) ?: return@mapNotNull null
            RecentProject(server, fields.getOrNull(2)?.ifEmpty { null }, fields.getOrNull(1)?.toLongOrNull() ?: 0L)
        }

    private companion object {
        const val KEY = "recentProjects"
        const val SEPARATOR = "\t"
        const val MAX = 20
    }
}
