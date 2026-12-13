package dev.kotlingo.shell.home

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import dev.kotlingo.shell.Settings
import dev.kotlingo.shell.ThemeMode
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

/**
 * Kotlin Go's home-screen icon tells what the app open in it is doing: building, failed, running.
 * With several apps open it is Kotlin Go's own rocket; with none it stays as the last one left it.
 *
 * Each icon is an alias of [HomeActivity] in the manifest, one rocket on a light or a dark tile
 * (brand/make_icons.py writes them), dark when Kotlin Go is. The one turned on is the icon shown.
 */
class LauncherIcons(private val context: Context, private val settings: StateFlow<Settings>) {

    /** What an open app is doing, and the rocket that shows it. */
    enum class State(val rocket: String) {
        Running("Default"),
        Building("Accelerator"),
        Failed("Canary"),
    }

    private val packageManager = context.packageManager
    private val states = mutableMapOf<Any, State?>()
    // Package manager calls wait on the system: off the main thread, one at a time, in order.
    private val worker = Executors.newSingleThreadExecutor()

    private val aliases: List<ComponentName> by lazy {
        packageManager.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
            .activities.orEmpty()
            .filter { it.targetActivity == HomeActivity::class.java.name }
            .map { ComponentName(context, it.name) }
    }

    /** [session] is open and doing [state]; null while it has nothing to show yet. */
    @Synchronized
    fun report(session: Any, state: State?) {
        if (states.containsKey(session) && states[session] == state) return
        states[session] = state
        update()
    }

    /** [session] closed. The icon stays as it is. */
    @Synchronized
    fun forget(session: Any) {
        states.remove(session)
    }

    /** The app open last time crashed Kotlin Go. */
    fun showCrashed() = show(State.Failed.rocket)

    /** The light or dark tile follows the theme, which may just have changed. */
    @Synchronized
    fun update() {
        when (states.size) {
            0 -> return
            1 -> show(states.values.single()?.rocket ?: return)
            else -> show(KOTLIN_GO)
        }
    }

    private fun show(rocket: String) {
        val wanted = "$rocket${if (dark()) "Dark" else "Light"}"
        worker.execute {
            val icon = aliases.firstOrNull { it.className.substringAfterLast('.') == wanted } ?: return@execute
            if (packageManager.getComponentEnabledSetting(icon) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return@execute
            // The new one first, so the app always has an icon to open it with. The launcher redraws it in a moment.
            packageManager.setComponentEnabledSetting(icon, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            aliases.filter { it != icon }.forEach { other ->
                packageManager.setComponentEnabledSetting(other, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            }
        }
    }

    private fun dark(): Boolean = when (settings.value.theme) {
        ThemeMode.Dark -> true
        ThemeMode.Light -> false
        ThemeMode.System ->
            context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    private companion object {
        /** Kotlin Go's own rocket, for several apps at once. */
        const val KOTLIN_GO = "Primary"
    }
}
