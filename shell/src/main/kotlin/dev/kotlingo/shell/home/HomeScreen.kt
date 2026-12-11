package dev.kotlingo.shell.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.kotlingo.shell.net.ServerAddress

@Composable
fun HomeScreen(
    state: HomeState,
    onAddressInput: (String) -> Unit,
    onConnect: () -> Unit,
    onOpenRecent: (ServerAddress) -> Unit,
    onForget: (ServerAddress) -> Unit,
    onDismissCrash: () -> Unit,
) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Kotlin Go", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Text(
                "Run your Kotlin app straight from your PC. Every save rebuilds it and shows up here, no APK needed.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.heightIn(min = 8.dp))

            OutlinedTextField(
                value = state.addressInput,
                onValueChange = onAddressInput,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Dev server address") },
                placeholder = { Text("192.168.1.5:8081") },
                singleLine = true,
                isError = state.addressError != null,
                supportingText = state.addressError?.let { error -> @Composable { Text(error) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onConnect() }),
            )
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) { Text("Connect") }

            if (state.recentServers.isNotEmpty()) {
                Text("Recently opened", style = MaterialTheme.typography.titleMedium)
                state.recentServers.forEach { server -> RecentServer(server, onOpenRecent, onForget) }
            }

            Text(
                "On your PC: gradlew :devserver:run --args=\"<your project>\"\n" +
                    "Use the address it prints. Phone and PC must be on the same Wi-Fi, " +
                    "or plug in USB, run adb reverse tcp:8081 tcp:8081 and use localhost:8081.\n" +
                    "Each server opens as its own app in Recents, so several projects can run at once. " +
                    "Shake the phone inside an app for Reload and the other dev tools.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            state.lastCrash?.let { CrashCard(it, onDismissCrash) }
        }
    }
}

@Composable
private fun RecentServer(server: ServerAddress, onOpen: (ServerAddress) -> Unit, onForget: (ServerAddress) -> Unit) {
    OutlinedCard(onClick = { onOpen(server) }, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(server.toString(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { onForget(server) }) { Text("Remove") }
        }
    }
}

@Composable
private fun CrashCard(stackTrace: String, onDismiss: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "The app crashed last time",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
            Text(
                stackTrace.lineSequence().take(CRASH_PREVIEW_LINES).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                "The full trace goes to the dev server terminal when you connect.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
}

private const val CRASH_PREVIEW_LINES = 12
