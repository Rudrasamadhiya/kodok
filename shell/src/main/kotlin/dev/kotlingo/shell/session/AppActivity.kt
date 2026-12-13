package dev.kotlingo.shell.session

import android.app.ActivityManager.TaskDescription
import android.content.Context
import android.content.Intent
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.client.ShakeDetector
import dev.kotlingo.protocol.PhoneBuild
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.bundle.AppResources
import dev.kotlingo.shell.home.HomeActivity
import dev.kotlingo.shell.ui.ShellTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * One app from one dev server, in its own task: like browser tabs, several projects on
 * several ports stay open side by side in Recents, each keeping its own connection and state.
 */
class AppActivity : ComponentActivity() {

    private val server: ServerAddress by lazy {
        requireNotNull(intent.data?.authority?.let(ServerAddress::parse)) { "AppActivity needs a server address" }
    }

    private val viewModel: SessionViewModel by viewModels {
        viewModelFactory { initializer { SessionViewModel(application as KotlinGoApplication, server) } }
    }

    private var menuOpen by mutableStateOf(false)
    /** The build sheet open, development or preview; null when none is. */
    private var buildSheet by mutableStateOf<PhoneBuild?>(null)

    /** On Android 8.1 to 10: the shell's and the loaded app's resources together, given out as this activity's. */
    private var combinedResources: Resources? = null

    /** The app on screen, whose own Application this activity gives out as the application context. */
    private var shown: RunningApp? = null
    private lateinit var shake: ShakeDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        shake = ShakeDetector(this) { menuOpen = true }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.session.map { it.title }.distinctUntilChanged().collect(::setTaskLabel)
            }
        }
        lifecycleScope.launch {
            viewModel.session.map { (it.app?.resources as? AppResources.Combined)?.resources }.distinctUntilChanged()
                .collect { resources ->
                    combinedResources = resources
                    if (resources != null) (application as KotlinGoApplication).combinedResources = resources
                }
        }

        setContent {
            val session by viewModel.session.collectAsStateWithLifecycle()
            val shellSettings = (application as KotlinGoApplication).settings
            val settings by shellSettings.settings.collectAsStateWithLifecycle()
            // The first app ever loaded opens the menu once, so the developer knows it is there.
            LaunchedEffect(session.app != null) {
                if (session.app != null && !settings.menuIntroduced) {
                    menuOpen = true
                    shellSettings.update { it.copy(menuIntroduced = true) }
                }
            }
            // Before the app's content composes and asks for it.
            shown = session.app
            SessionScreen(
                session = session,
                onOpenMenu = { menuOpen = true },
                onReload = viewModel::reload,
                toolsButton = settings.toolsButton,
                onRetry = viewModel::reconnectNow,
                onDismissProblem = viewModel::dismissProblem,
                onClose = ::finishAndRemoveTask,
                onDevelopmentBuild = { buildSheet = PhoneBuild.Development },
            )
            buildSheet?.let { build ->
                ShellTheme { BuildSheet(session.server, build, session.title, onDismiss = { buildSheet = null }) }
            }
            if (menuOpen) {
                ShellTheme {
                    DevMenu(
                        session = session,
                        settings = settings,
                        onSettings = shellSettings::update,
                        onDismiss = { menuOpen = false },
                        onReload = { menuOpen = false; viewModel.reload() },
                        onReconnect = { menuOpen = false; viewModel.reconnectNow() },
                        onGoHome = { menuOpen = false; startActivity(HomeActivity.intent(this)) },
                        onBuild = { build -> menuOpen = false; buildSheet = build },
                        onClose = ::finishAndRemoveTask,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.shownIn(this)
        // Android may have cut the network while this app was in the background: don't wait out the backoff.
        viewModel.reconnectNow()
    }

    override fun onResume() {
        super.onResume()
        // The app in front is the one whose resources the application context shows.
        combinedResources?.let { (application as KotlinGoApplication).combinedResources = it }
        if ((application as KotlinGoApplication).settings.settings.value.shakeForMenu) shake.start()
    }

    override fun onPause() {
        shake.stop()
        super.onPause()
    }

    override fun onStop() {
        viewModel.shownIn(null)
        super.onStop()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_MENU) return super.onKeyUp(keyCode, event)
        menuOpen = true
        return true
    }

    // Code that asks the activity itself, as the app's own activity code does, gets the app's resources too.
    override fun getResources(): Resources = combinedResources ?: super.getResources()

    override fun getAssets(): AssetManager = combinedResources?.assets ?: super.getAssets()

    // The app's code and its libraries reach the app's Application through here, as on a device.
    override fun getApplicationContext(): Context = shown?.application ?: super.getApplicationContext()

    /** The name Recents shows for this task. */
    private fun setTaskLabel(label: String) {
        setTaskDescription(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                TaskDescription.Builder().setLabel(label).build()
            } else {
                @Suppress("DEPRECATION")
                TaskDescription(label)
            },
        )
    }

    companion object {
        /** Opens [server]'s app: in its existing task when it is already open, in a new one otherwise. */
        fun intent(context: Context, server: ServerAddress): Intent =
            Intent(context, AppActivity::class.java)
                .setData("kotlingo://$server".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
    }
}
