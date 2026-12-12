package dev.kotlingo.shell

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ThemeMode { System, Light, Dark }

/** The developer's choices in Profile, kept on this phone. */
data class Settings(
    /** Shown on the profile; Kotlin Go has no accounts, so it never leaves the phone. */
    val displayName: String = "",
    val theme: ThemeMode = ThemeMode.System,
    /** Shaking the phone inside an app opens the developer menu. */
    val shakeForMenu: Boolean = true,
    /**
     * Shows how to connect over USB (`adb reverse`, localhost). Off by default: Kotlin Go itself
     * needs no USB or wireless debugging, only the same Wi-Fi as the PC.
     */
    val developerConnections: Boolean = false,
)

class ShellSettings(private val preferences: SharedPreferences) {

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun update(change: (Settings) -> Settings) {
        _settings.update(change)
        val now = _settings.value
        preferences.edit()
            .putString(NAME, now.displayName)
            .putString(THEME, now.theme.name)
            .putBoolean(SHAKE, now.shakeForMenu)
            .putBoolean(DEVELOPER, now.developerConnections)
            .apply()
    }

    private fun load() = Settings(
        displayName = preferences.getString(NAME, null).orEmpty(),
        theme = ThemeMode.entries.firstOrNull { it.name == preferences.getString(THEME, null) } ?: ThemeMode.System,
        shakeForMenu = preferences.getBoolean(SHAKE, true),
        developerConnections = preferences.getBoolean(DEVELOPER, false),
    )

    private companion object {
        const val NAME = "displayName"
        const val THEME = "theme"
        const val SHAKE = "shakeForMenu"
        const val DEVELOPER = "developerConnections"
    }
}
