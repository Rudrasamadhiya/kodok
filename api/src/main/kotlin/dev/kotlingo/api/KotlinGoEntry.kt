package dev.kotlingo.api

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
}
