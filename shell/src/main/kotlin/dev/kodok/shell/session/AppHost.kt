package dev.kodok.shell.session

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.kodok.shell.bundle.AppResources
import dev.kodok.shell.ui.ShellTheme

/**
 * Shows one build of the loaded app as if it were the activity's own content: its resources and
 * assets resolve through the activity's Resources, and its ViewModels live in the build's own store.
 */
@Composable
fun AppHost(app: RunningApp, onDevelopmentBuild: () -> Unit) {
    // Keyed by the instance: a new build, or a reload of the same one, composes from nothing but its saved state.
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
        val failed = remember { app.startApplication(shell) }
        if (failed != null) {
            ShellTheme { StartFailed(failed, onDevelopmentBuild) }
        } else {
            AppContent(app, context, resources)
        }
    }
}

@Composable
private fun AppContent(app: RunningApp, context: Context, resources: AppResources?) {
    val savedState = remember { app.savedState.newRegistry() }
    // Android saves the activity's state before it makes a new one, as for a rotation: the app's is kept along with it.
    val activityState = LocalSaveableStateRegistry.current
    DisposableEffect(activityState) {
        val entry = activityState?.registerProvider("kodok:app") {
            app.savedState.save()
            null // Kept in [app], not in the activity: its classes are gone once Android ends the process.
        }
        onDispose { entry?.unregister() }
    }
    val locals = buildList {
        add(LocalViewModelStoreOwner provides app.viewModels)
        add(LocalSaveableStateRegistry provides savedState)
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

/** In place of an app whose Application threw as it started: what happened, and for native code what to do. */
@Composable
private fun StartFailed(error: Throwable, onDevelopmentBuild: () -> Unit) {
    val nativeLibrary = (error as? UnsatisfiedLinkError)?.let { NATIVE_LIBRARY.find(it.message.orEmpty())?.groupValues?.get(1) }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("The app couldn't start", style = MaterialTheme.typography.headlineSmall)
            if (error is UnsatisfiedLinkError) {
                Text(
                    "It loads native code${nativeLibrary?.let { " ($it)" }.orEmpty()}, which Kodok doesn't carry. " +
                        "Run it as a development build instead: your PC builds it, this phone installs it.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Button(onClick = onDevelopmentBuild) { Text("Install as a development build") }
            Text(error.stackTraceToString(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
    }
}

/** The library's file name in an UnsatisfiedLinkError's message: `couldn't find "libmmkv.so"`. */
private val NATIVE_LIBRARY = Regex(""""(lib[^"/]+\.so)"""")
