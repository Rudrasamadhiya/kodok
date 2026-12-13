package dev.kotlingo.shell.home

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kotlingo.client.FoundServer
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.protocol.URL_SCHEME
import dev.kotlingo.shell.RecentProject
import dev.kotlingo.shell.ui.LogoMark
import dev.kotlingo.shell.ui.ProjectAvatar
import dev.kotlingo.shell.ui.SectionTitle
import dev.kotlingo.shell.ui.ShellIcons

/** The Projects tab: open a project by scanning, by link, from this Wi-Fi, or from before. */
@Composable
fun ProjectsTab(
    state: HomeState,
    onScan: () -> Unit,
    onAddressInput: (String) -> Unit,
    onConnect: () -> Unit,
    onOpen: (ServerAddress) -> Unit,
    onForget: (ServerAddress) -> Unit,
    onDismissCrash: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var typing by rememberSaveable { mutableStateOf(false) }
    // Pull down to look for dev servers on the Wi-Fi again.
    PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Header(state.sdk)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onScan, modifier = Modifier.weight(1f), contentPadding = ButtonPadding) {
                    Icon(ShellIcons.Scan, contentDescription = null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan QR code")
                }
                OutlinedButton(onClick = { typing = !typing }, modifier = Modifier.weight(1f), contentPadding = ButtonPadding) {
                    Icon(ShellIcons.Link, contentDescription = null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Enter link")
                }
            }
            AnimatedVisibility(typing) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Every link starts the same: kotlingo:// is there already, and a pasted link loses its copy.
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    OutlinedTextField(
                        value = state.addressInput,
                        onValueChange = { onAddressInput(it.trim().replaceFirst(LINK_START, "")) },
                        modifier = Modifier.weight(1f).focusRequester(focus),
                        prefix = { Text("$URL_SCHEME://") },
                        placeholder = { Text("192.168.1.5:8081") },
                        singleLine = true,
                        isError = state.addressError != null,
                        supportingText = state.addressError?.let { error -> @Composable { Text(error) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { onConnect() }),
                        shape = RoundedCornerShape(16.dp),
                    )
                    Button(onClick = onConnect, modifier = Modifier.padding(top = 4.dp)) { Text("Open") }
                }
            }

            state.lastCrash?.let { CrashCard(it, onDismissCrash) }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionTitle("On this network")
                    if (state.nearby.isEmpty()) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
                }
                if (state.nearby.isEmpty()) EmptyNearby() else state.nearby.forEach { NearbyRow(it, onOpen) }
            }

            if (state.recent.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionTitle("Recently opened")
                    val building = state.nearby.filter { it.info.build == "building" }.mapTo(HashSet()) { it.server.link }
                    state.recent.take(RECENT_SHOWN).forEach { RecentRow(it, it.server.link in building, onOpen, onForget) }
                }
            }

            if (state.settings.developerConnections) UsbCard()
        }
    }
}

@Composable
private fun Header(sdk: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LogoMark(44.dp)
        Column(Modifier.weight(1f)) {
            Text("Kotlin Go", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Run your Compose app live from your PC",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                "SDK $sdk",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun EmptyNearby() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(ShellIcons.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Looking for dev servers", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Run kotlingo start in your project on a PC on this Wi-Fi. It shows up here by itself.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NearbyRow(found: FoundServer, onOpen: (ServerAddress) -> Unit) {
    ProjectRow(
        server = found.server,
        title = found.info.name,
        subtitle = found.server.link,
        hasIcon = found.info.hasIcon,
        building = found.info.build == "building",
        onClick = { onOpen(found.server) },
        trailing = { BuildBadge(found.info.build) },
    )
}

@Composable
private fun RecentRow(project: RecentProject, building: Boolean, onOpen: (ServerAddress) -> Unit, onForget: (ServerAddress) -> Unit) {
    ProjectRow(
        server = project.server,
        title = project.title,
        subtitle = "${project.server.link} · ${DateUtils.getRelativeTimeSpanString(project.openedAt)}",
        hasIcon = true,
        building = building,
        onClick = { onOpen(project.server) },
        trailing = {
            IconButton(onClick = { onForget(project.server) }) {
                Icon(ShellIcons.Close, contentDescription = "Remove ${project.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

/** One project: its icon, name and link, opened with a tap. */
@Composable
fun ProjectRow(
    server: ServerAddress,
    title: String,
    subtitle: String,
    hasIcon: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
    building: Boolean = false,
) {
    OutlinedCard(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ProjectAvatar(server, title, hasIcon, building = building)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trailing()
        }
    }
}

@Composable
private fun BuildBadge(build: String) {
    val (label, color) = when (build) {
        "ready" -> "Ready" to Color(0xFF16A34A)
        "building" -> "Building" to Color(0xFFD97706)
        else -> "Error" to MaterialTheme.colorScheme.error
    }
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.14f), modifier = Modifier.padding(end = 8.dp)) {
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun UsbCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Over USB", style = MaterialTheme.typography.titleSmall)
            Text(
                "With USB debugging on, run adb reverse tcp:8081 tcp:8081 on the PC, then enter kotlingo://localhost:8081. " +
                    "Hide this card in Profile.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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

private val ButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
private const val CRASH_PREVIEW_LINES = 12
private const val RECENT_SHOWN = 5

/** `kotlingo://` or `http://` at the start of a pasted link: the field shows the first already. */
private val LINK_START = Regex("^($URL_SCHEME|http)://", RegexOption.IGNORE_CASE)
