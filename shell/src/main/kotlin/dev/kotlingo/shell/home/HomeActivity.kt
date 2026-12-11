package dev.kotlingo.shell.home

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.kotlingo.shell.net.ServerAddress
import dev.kotlingo.shell.session.AppActivity
import dev.kotlingo.shell.ui.ShellTheme

/** The launcher screen: where dev servers are opened. Each one opens as its own task. */
class HomeActivity : ComponentActivity() {

    private val viewModel: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            ShellTheme {
                HomeScreen(
                    state = state,
                    onAddressInput = viewModel::onAddressInput,
                    onConnect = { viewModel.typedServer()?.let(::open) },
                    onOpenRecent = { open(viewModel.opened(it)) },
                    onForget = viewModel::forget,
                    onDismissCrash = viewModel::dismissCrash,
                )
            }
        }
    }

    private fun open(server: ServerAddress) = startActivity(AppActivity.intent(this, server))

    companion object {
        /** Brings the home screen to the front, leaving open apps running in their own tasks. */
        fun intent(context: Context): Intent = Intent(context, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
