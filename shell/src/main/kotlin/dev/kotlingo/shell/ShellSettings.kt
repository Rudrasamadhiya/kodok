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
    /** A small button over an open app that opens the developer menu. */
    val toolsButton: Boolean = true,
    /** Whether the developer menu opened on its own once, the first time an app loaded, to show it exists. */
    val menuIntroduced: Boolean = false,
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
            .putBoolean(TOOLS_BUTTON, now.toolsButton)
            .putBoolean(MENU_INTRODUCED, now.menuIntroduced)
            .apply()
    }

    private fun load() = Settings(
        displayName = preferences.getString(NAME, null).orEmpty(),
        theme = ThemeMode.entries.firstOrNull { it.name == preferences.getString(THEME, null) } ?: ThemeMode.System,
        shakeForMenu = preferences.getBoolean(SHAKE, true),
        developerConnections = preferences.getBoolean(DEVELOPER, false),
        toolsButton = preferences.getBoolean(TOOLS_BUTTON, true),
        menuIntroduced = preferences.getBoolean(MENU_INTRODUCED, false),
    )

    private companion object {
        const val NAME = "displayName"
        const val THEME = "theme"
        const val SHAKE = "shakeForMenu"
        const val DEVELOPER = "developerConnections"
        const val TOOLS_BUTTON = "toolsButton"
        const val MENU_INTRODUCED = "menuIntroduced"
    }
}
