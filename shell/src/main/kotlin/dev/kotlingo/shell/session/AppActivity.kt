package dev.kotlingo.shell.session

import android.app.ActivityManager.TaskDescription
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.home.HomeActivity
import dev.kotlingo.shell.net.ServerAddress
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

        setContent {
            val session by viewModel.session.collectAsStateWithLifecycle()
            SessionScreen(
                session = session,
                onOpenMenu = { menuOpen = true },
                onRetry = viewModel::reconnectNow,
                onDismissProblem = viewModel::dismissProblem,
                onClose = ::finishAndRemoveTask,
            )
            if (menuOpen) {
                ShellTheme {
                    DevMenu(
                        session = session,
                        onDismiss = { menuOpen = false },
                        onReload = { menuOpen = false; viewModel.reload() },
                        onReconnect = { menuOpen = false; viewModel.reconnectNow() },
                        onGoHome = { menuOpen = false; startActivity(HomeActivity.intent(this)) },
                        onClose = ::finishAndRemoveTask,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Android may have cut the network while this app was in the background: don't wait out the backoff.
        viewModel.reconnectNow()
    }

    override fun onResume() {
        super.onResume()
        shake.start()
    }

    override fun onPause() {
        shake.stop()
        super.onPause()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_MENU) return super.onKeyUp(keyCode, event)
        menuOpen = true
        return true
    }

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
