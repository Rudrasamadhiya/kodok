package dev.kotlingo.shell.session

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import dev.kotlingo.protocol.KOTLINGO_SDK
import dev.kotlingo.protocol.PhoneBuild
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.Settings
import dev.kotlingo.shell.ui.ProjectAvatar
import dev.kotlingo.shell.ui.SectionTitle
import dev.kotlingo.shell.ui.ShellIcons

/** Opened by the Tools button, shaking the phone, the menu key, or tapping the status pill. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevMenu(
    session: Session,
    settings: Settings,
    onSettings: ((Settings) -> Settings) -> Unit,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
    onReconnect: () -> Unit,
    onGoHome: () -> Unit,
    /** Opens the sheet that makes the app's development or preview build. */
    onBuild: (PhoneBuild) -> Unit,
    onClose: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ProjectAvatar(session.server, session.title, hasIcon = true, size = 52.dp)
                Column(Modifier.weight(1f)) {
                    Text(session.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        status(session),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDismiss) { Icon(ShellIcons.Close, contentDescription = "Close the menu") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigAction(ShellIcons.Reload, "Reload", onReload, enabled = session.app != null, modifier = Modifier.weight(1f))
                BigAction(ShellIcons.Home, "Go home", onGoHome, modifier = Modifier.weight(1f))
            }
            if (session.link !is Link.Connected) {
                BigAction(ShellIcons.Reload, "Reconnect now", onReconnect, modifier = Modifier.fillMaxWidth())
            }

            SectionTitle("Tools")
            Group {
                Line(ShellIcons.Install, "Install as a development build") { onBuild(PhoneBuild.Development) }
                Line(ShellIcons.Share, "Preview build: install or share as an APK") { onBuild(PhoneBuild.Preview) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Line(ShellIcons.Shake, "Shake for this menu") {
                    Switch(checked = settings.shakeForMenu, onCheckedChange = { on -> onSettings { it.copy(shakeForMenu = on) } })
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Line(ShellIcons.ToolsButton, "Tools button") {
                    Switch(checked = settings.toolsButton, onCheckedChange = { on -> onSettings { it.copy(toolsButton = on) } })
                }
            }

            ConnectedTo(session.server.link)
            SystemInfo()

            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Close this app") }
        }
    }
}

@Composable
private fun BigAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Group(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column { content() }
    }
}

/** One row of the Tools group: tapped as a whole, or carrying a switch at its end. */
@Composable
private fun Line(icon: ImageVector, label: String, onClick: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null) {
    val row = @Composable {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (end != null) 6.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            end?.invoke()
        }
    }
    if (onClick != null) Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainerHigh) { row() } else row()
}

@Composable
private fun ConnectedTo(link: String) {
    val clipboard = LocalClipboardManager.current
    Group {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Connected to", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(link, style = MaterialTheme.typography.bodyLarge)
            }
            IconButton(onClick = { clipboard.setText(AnnotatedString(link)) }) {
                Icon(ShellIcons.Copy, contentDescription = "Copy the link", Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun SystemInfo() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lines = listOf(
        "Kotlin Go" to context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
        "SDK" to "$KOTLINGO_SDK",
        // The activity's application: inside an app, the application context is the app's own.
        "Runtime" to (requireNotNull(LocalActivity.current).application as KotlinGoApplication).hello.runtimeId.take(12),
        "Device" to "${Build.MODEL} · Android ${Build.VERSION.RELEASE}",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("System")
        lines.forEach { (label, value) ->
            Row {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.bodyMedium)
            }
        }
        TextButton(onClick = { clipboard.setText(AnnotatedString(lines.joinToString("\n") { "${it.first}: ${it.second}" })) }) {
            Text("Copy system info")
        }
    }
}

private fun status(session: Session): String = when (val link = session.link) {
    Link.Connecting -> "Connecting"
    is Link.Connected -> if (session.building) "Building" else "Connected"
    is Link.Reconnecting -> "Reconnecting: ${link.reason}"
    is Link.Rejected -> link.reason
}
