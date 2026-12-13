package dev.kotlingo.shell.session

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.kotlingo.shell.bundle.AppResources

/**
 * Shows one build of the loaded app as if it were the activity's own content: its resources and
 * assets resolve through the activity's Resources, and its ViewModels live in the build's own store.
 */
@Composable
fun AppHost(app: RunningApp) {
    // Keyed by the instance: a new build, or a reload of the same one, starts with fresh state.
    key(app) {
        val context = LocalContext.current
        val shell = requireNotNull(LocalActivity.current).application
        val resources = app.resources
        // Loaded resources exist from Android 11 on; the version check says so to lint.
        if (resources is AppResources.Loaded && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Attached during composition, before the app's content below asks for any resource. Also to the
            // application's: libraries keep the application context (Media3, image loaders, WorkManager) and
            // read resources and assets through it. Two apps open at once share it, the newer one winning.
            remember(context.resources) { ResourcesAttachment(resources, context.resources) }
            remember(shell.resources) { ResourcesAttachment(resources, shell.resources) }
        }
        // With its resources in place, which it may read as it starts. From then on it is the application context.
        remember { app.startApplication(shell) }
        val locals = buildList {
            add(LocalViewModelStoreOwner provides app.viewModels)
            if (resources is AppResources.Combined) {
                // Compose read the activity's Resources before this build arrived; hand it the combined ones.
                val combined = remember(context, resources) { CombinedResourcesContext(context, resources.resources) }
                add(LocalContext provides combined)
                add(LocalResources provides resources.resources)
            }
        }
        CompositionLocalProvider(*locals.toTypedArray()) {
            app.entry.Content()
        }
    }
}

/** [base], with the app's resources and assets in place of the shell's. */
private class CombinedResourcesContext(base: Context, private val combined: Resources) : ContextWrapper(base) {
    override fun getResources(): Resources = combined
    override fun getAssets(): AssetManager = combined.assets
}

/** Keeps [appResources] added to [resources] for as long as it stays in the composition. */
@RequiresApi(Build.VERSION_CODES.R)
private class ResourcesAttachment(
    private val appResources: AppResources.Loaded,
    private val resources: Resources,
) : RememberObserver {
    init {
        appResources.attach(resources)
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = appResources.detach(resources)
    override fun onAbandoned() = appResources.detach(resources)
}
