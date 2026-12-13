package dev.kotlingo.api

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable

/**
 * What the shell calls to show a loaded app.
 *
 * Apps never implement this themselves: the dev server generates the implementation
 * around the project's entry function, so app code has no Kotlin Go dependency and
 * builds unchanged with Gradle for release.
 */
interface KotlinGoEntry {
    @Composable
    fun Content()

    /**
     * The app's own Application class, created on [base] and started, as Android does before any of
     * the app's screens; null when the app has none. The shell then hands it out as the application
     * context, which is where the app and its libraries (WorkManager, Room setups) look for it.
     */
    fun createApplication(base: Context): Application? = null
}
