package dev.kotlingo.shell.home

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.shell.KotlinGoApplication
import dev.kotlingo.shell.Settings
import dev.kotlingo.shell.ThemeMode
import dev.kotlingo.shell.ui.SectionTitle
import dev.kotlingo.shell.ui.ShellIcons

/**
 * The Profile tab: a local profile (Kotlin Go has no accounts, so nothing leaves the phone), every
 * project opened here, settings, and what this app is.
 */
@Composable
fun ProfileTab(
    state: HomeState,
    onOpen: (ServerAddress) -> Unit,
    onClearHistory: () -> Unit,
    onSettings: ((Settings) -> Settings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingName by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        ProfileHeader(state.settings.displayName, onEdit = { editingName = true })
        Stats(state)

        if (state.recent.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Your projects", Modifier.weight(1f))
                    TextButton(onClick = onClearHistory) { Text("Clear") }
                }
                state.recent.forEach { project ->
                    ProjectRow(
                        server = project.server,
                        title = project.title,
                        subtitle = project.server.link,
                        hasIcon = true,
                        onClick = { onOpen(project.server) },
                        trailing = { Icon(ShellIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Settings")
            SettingsCard(state.settings, onSettings)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("About")
            AboutCard(state.sdk)
        }
    }

    if (editingName) {
        NameDialog(
            current = state.settings.displayName,
            onDone = { name ->
                onSettings { it.copy(displayName = name.trim()) }
                editingName = false
            },
            onDismiss = { editingName = false },
        )
    }
}

@Composable
private fun ProfileHeader(name: String, onEdit: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Text(
                name.firstOrNull { it.isLetter() }?.uppercase() ?: "K",
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(name.ifEmpty { "Developer" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Local profile · stays on this phone",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onEdit) { Text("Edit") }
    }
}

@Composable
private fun Stats(state: HomeState) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Stat(state.recent.size.toString(), "Projects", Modifier.weight(1f))
        Stat(state.nearby.size.toString(), "On Wi-Fi", Modifier.weight(1f))
        Stat("SDK ${state.sdk}", "Runtime", Modifier.weight(1f))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Card(modifier, shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsCard(settings: Settings, onSettings: ((Settings) -> Settings) -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.theme == mode,
                            onClick = { onSettings { it.copy(theme = mode) } },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                            icon = {
                                val icon = when (mode) {
                                    ThemeMode.System -> ShellIcons.System
                                    ThemeMode.Light -> ShellIcons.Light
                                    ThemeMode.Dark -> ShellIcons.Dark
                                }
                                Icon(icon, contentDescription = null, Modifier.size(18.dp))
                            },
                        ) { Text(mode.name) }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Toggle(
                title = "Shake for developer menu",
                description = "Reload, reconnect and more while an app is open.",
                checked = settings.shakeForMenu,
                onChange = { on -> onSettings { it.copy(shakeForMenu = on) } },
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Toggle(
                title = "USB connections",
                description = "Show how to connect over a USB cable with adb. Kotlin Go never needs USB or wireless debugging otherwise.",
                checked = settings.developerConnections,
                onChange = { on -> onSettings { it.copy(developerConnections = on) } },
            )
        }
    }
}

@Composable
private fun Toggle(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AboutCard(sdk: Int) {
    val context = LocalContext.current
    val app = requireNotNull(LocalActivity.current).application as KotlinGoApplication
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoLine("Kotlin Go", version.orEmpty())
            InfoLine("SDK", "$sdk")
            InfoLine("Runtime", app.hello.runtimeId.take(12))
            InfoLine("Device", "${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                TextButton(
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DOCS_URL))) },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(ShellIcons.Book, contentDescription = null, Modifier.size(18.dp))
                    Text("  Documentation")
                }
                TextButton(
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GITHUB_URL))) },
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(ShellIcons.Link, contentDescription = null, Modifier.size(18.dp))
                    Text("  GitHub")
                }
            }
            Text(
                "Developed by Rudra Samadhiya",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun NameDialog(current: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your name") },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, placeholder = { Text("Developer") })
        },
        confirmButton = { TextButton(onClick = { onDone(name) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Where Kotlin Go's documentation is published. */
const val DOCS_URL = "https://rudrasamadhiya.github.io/kotlin-go/"
const val GITHUB_URL = "https://github.com/Rudrasamadhiya/kotlin-go"
