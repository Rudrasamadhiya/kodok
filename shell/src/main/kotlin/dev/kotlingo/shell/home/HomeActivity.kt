package dev.kotlingo.shell.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.shell.session.AppActivity
import dev.kotlingo.shell.ui.ShellIcons
import dev.kotlingo.shell.ui.ShellTheme

/**
 * The launcher screen, where projects are opened: Projects and Profile tabs, and the QR scanner.
 * Each project opens as its own task. `kotlingo://` links open their project straight away.
 */
class HomeActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()
    private var scanning by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openLink(intent)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            var tab by rememberSaveable { mutableStateOf(Tab.Projects) }
            ShellTheme {
                if (scanning) {
                    BackHandler { scanning = false }
                    QrScanner(onFound = { scanning = false; open(it) }, onClose = { scanning = false })
                    return@ShellTheme
                }
                val arrival = state.arrival.takeIf { tab == Tab.Projects }
                // Behind the nearby sheet the home screen goes out of focus, like behind AirDrop's.
                val focus by animateDpAsState(if (arrival != null) 18.dp else 0.dp, tween(320), label = "focus")
                Scaffold(
                    modifier = Modifier.blur(focus),
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach { entry ->
                                NavigationBarItem(
                                    selected = tab == entry,
                                    onClick = { tab = entry },
                                    icon = { Icon(entry.icon, contentDescription = null) },
                                    label = { Text(entry.label) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    when (tab) {
                        Tab.Projects -> ProjectsTab(
                            state = state,
                            onScan = { scanning = true },
                            onAddressInput = viewModel::onAddressInput,
                            onConnect = { viewModel.typedServer()?.let(::open) },
                            onOpen = ::open,
                            onForget = viewModel::forget,
                            onDismissCrash = viewModel::dismissCrash,
                            modifier = Modifier.padding(padding),
                        )
                        Tab.Profile -> ProfileTab(
                            state = state,
                            onOpen = ::open,
                            onClearHistory = viewModel::clearHistory,
                            onSettings = viewModel::updateSettings,
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                if (arrival != null) BackHandler { viewModel.putAway(arrival.server) }
                NearbySheet(arrival, onOpen = { open(it.server) }, onDismiss = { viewModel.putAway(it.server) })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openLink(intent)
    }

    /** Opens the project a `kotlingo://` link names, when the activity was started by one. */
    private fun openLink(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        intent.dataString?.let(ServerAddress::parse)?.let(::open)
    }

    private fun open(server: ServerAddress) {
        viewModel.opened(server)
        startActivity(AppActivity.intent(this, server))
    }

    private enum class Tab(val label: String, val icon: ImageVector) {
        Projects("Projects", ShellIcons.Projects),
        Profile("Profile", ShellIcons.Profile),
    }

    companion object {
        /** Brings the home screen to the front, leaving open apps running in their own tasks. */
        fun intent(context: Context): Intent = Intent(context, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
