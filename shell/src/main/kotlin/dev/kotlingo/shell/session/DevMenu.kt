package dev.kotlingo.shell.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Opened by shaking the phone, the menu key, or tapping the status pill. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevMenu(
    session: Session,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
    onReconnect: () -> Unit,
    onGoHome: () -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(session.title, style = MaterialTheme.typography.titleLarge)
            Text(
                "${session.server} · ${status(session)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onReload, enabled = session.app != null, modifier = Modifier.weight(1f)) { Text("Reload") }
                FilledTonalButton(onClick = onGoHome, modifier = Modifier.weight(1f)) { Text("Go home") }
            }
            if (session.link !is Link.Connected) {
                FilledTonalButton(onClick = onReconnect, modifier = Modifier.fillMaxWidth()) { Text("Reconnect now") }
            }
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close this app") }
        }
    }
}

private fun status(session: Session): String = when (val link = session.link) {
    Link.Connecting -> "connecting"
    is Link.Connected -> if (session.building) "building" else "connected"
    is Link.Reconnecting -> "reconnecting: ${link.reason}"
    is Link.Rejected -> link.reason
}
