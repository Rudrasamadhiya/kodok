package dev.kotlingo.shell.session

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.kotlingo.shell.bundle.AppResources

/**
 * Shows one build of the loaded app as if it were the activity's own content: its resources
 * resolve through the activity's Resources, and its ViewModels live in the build's own store.
 */
@Composable
fun AppHost(app: RunningApp) {
    // Keyed by the instance: a new build, or a reload of the same one, starts with fresh state.
    key(app) {
        val resources = LocalContext.current.resources
        // Attached during composition, before the app's content below asks for any resource.
        app.resources?.let { appResources -> remember(resources) { ResourcesAttachment(appResources, resources) } }
        CompositionLocalProvider(LocalViewModelStoreOwner provides app.viewModels) {
            app.entry.Content()
        }
    }
}

/** Keeps [appResources] added to [resources] for as long as it stays in the composition. */
private class ResourcesAttachment(
    private val appResources: AppResources,
    private val resources: Resources,
) : RememberObserver {
    init {
        appResources.attach(resources)
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = appResources.detach(resources)
    override fun onAbandoned() = appResources.detach(resources)
}
