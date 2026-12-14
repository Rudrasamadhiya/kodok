package dev.kotlingo.shell.session

import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.protocol.DevBuildStatus.State
import dev.kotlingo.protocol.PhoneBuild
import dev.kotlingo.shell.KotlinGoApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where making the app's build stands, as the sheet shows it. */
private sealed interface Step {
    data object Checking : Step
    data object NotMade : Step
    data object Building : Step
    /** [note] says why it is back here, when an install did not happen. */
    data class Ready(val megabytes: Long, val note: String? = null) : Step
    data class Downloading(val share: Float) : Step
    data object Installing : Step
    /** Given to the browser to download and install: Kotlin Go from Google Play can't install apps. */
    data object InBrowser : Step
    /** Installed as [packageName]; null when Android did not say. */
    data class Installed(val packageName: String?) : Step
    /** [rebuild] when the build itself failed: trying again builds again. */
    data class Failed(val reason: String, val rebuild: Boolean = false) : Step
}

/**
 * One tap from running in Kotlin Go to the app's own APK on this phone: the PC builds it with Gradle,
 * Kotlin Go downloads it, Android installs it. A development build, for apps that need what Kotlin Go
 * lacks (native code, their own services, Hilt), still runs the PC's code live; a preview build is the
 * app as it will ship, which runs alone and can be shared with friends as an APK.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuildSheet(server: ServerAddress, build: PhoneBuild, appName: String, onDismiss: () -> Unit) {
    // The activity's application is Kotlin Go's; the application context, inside an app, is the app's own.
    val shell = requireNotNull(LocalActivity.current).application as KotlinGoApplication
    val installer = remember(server, build) { DevBuildInstaller(shell, shell.httpClient, server, build) }
    val development = build == PhoneBuild.Development
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<Step>(Step.Checking) }
    // Each new value checks the PC again: on opening, after asking for a build, and to retry.
    var checks by remember { mutableIntStateOf(0) }

    LaunchedEffect(checks) {
        step = try {
            var status = installer.status()
            while (status.state == State.Building) {
                step = Step.Building
                delay(POLL_MILLIS)
                status = installer.status()
            }
            when (status.state) {
                State.None -> Step.NotMade
                State.Ready -> Step.Ready(status.bytes / 1024 / 1024)
                State.Building -> Step.Building
                State.Failed -> Step.Failed(status.message ?: "The ${build.id} build failed", rebuild = true)
                State.Unavailable -> Step.Failed(status.message ?: "This project can't have a ${build.id} build")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Step.Failed("Couldn't reach the dev server: ${e.message}")
        }
    }

    fun make() = scope.launch {
        step = Step.Building
        try {
            installer.start()
            checks++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step = Step.Failed("Couldn't reach the dev server: ${e.message}")
        }
    }

    /** For a build asked for by mistake: Gradle stops on the PC, and the sheet shows what is left. */
    fun stop() = scope.launch {
        try {
            installer.stop()
            checks++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            step = Step.Failed("Couldn't stop the build: ${e.message}")
        }
    }

    fun install() = scope.launch {
        if (!installer.installsItself) {
            installer.openInBrowser()
            step = Step.InBrowser
            return@launch
        }
        step = try {
            val apk = installer.download { step = Step.Downloading(it) }
            step = Step.Installing
            when (val result = installer.install(apk)) {
                is DevBuildInstaller.Result.Installed -> Step.Installed(result.packageName)
                is DevBuildInstaller.Result.NotInstalled -> Step.Failed(result.reason)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Step.Failed(e.message ?: "The download failed")
        }
    }

    /** Downloads the APK, then offers it to WhatsApp and other apps. */
    fun share() = scope.launch {
        val ready = step
        step = try {
            installer.share(installer.download { step = Step.Downloading(it) }, "$appName ${build.id}")
            ready
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Step.Failed(e.message ?: "The download failed")
        }
    }

    // Android 9 says nothing when its install screen is closed without installing: back in Kotlin Go
    // with no answer after a while, the install didn't happen. A late answer still shows Installed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (step == Step.Installing) scope.launch {
            delay(NO_INSTALL_AFTER_MILLIS)
            if (step == Step.Installing) {
                // The size again from the PC; unknown (0) if it can't be reached now.
                val megabytes = runCatching { installer.status().bytes / 1024 / 1024 }.getOrDefault(0L)
                step = Step.Ready(megabytes, "Not installed: Android's install screen was closed. Tap Install to try again.")
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (development) "Development build" else "Preview build", style = MaterialTheme.typography.titleLarge)
            Text(
                if (development) {
                    "Your app as its own APK, with everything Kotlin Go can't carry: native code, its own services, Hilt. " +
                        "Your PC builds it; this phone installs it. It still runs your code live from the PC."
                } else {
                    "Your app as it will ship: its own APK that runs alone, no PC needed. Install it, or share it with " +
                        "friends. It replaces a development build of the app on this phone."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (val now = step) {
                Step.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                Step.NotMade -> Button(onClick = { make() }, modifier = Modifier.fillMaxWidth()) { Text("Make a ${build.id} build") }
                Step.Building -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Note(
                        if (development) "Gradle is building it on your PC. The first time takes a few minutes; you can follow it in the terminal."
                        else "Gradle is building the release on your PC: shrinking and signing take a few minutes. You can follow it in the terminal.",
                    )
                    OutlinedButton(onClick = { stop() }, modifier = Modifier.fillMaxWidth()) { Text("Stop building") }
                }
                is Step.Ready -> {
                    now.note?.let { Note(it) }
                    Button(onClick = { install() }, modifier = Modifier.fillMaxWidth()) { Text("Install (${now.megabytes} MB)") }
                    if (!development) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { share() }, modifier = Modifier.weight(1f)) { Text("Share") }
                            // The browser saves it in Downloads.
                            OutlinedButton(onClick = { installer.openInBrowser() }, modifier = Modifier.weight(1f)) { Text("Download") }
                        }
                    }
                    TextButton(onClick = { make() }, modifier = Modifier.fillMaxWidth()) { Text("Build it again") }
                }
                is Step.Downloading -> {
                    LinearProgressIndicator(progress = { now.share }, modifier = Modifier.fillMaxWidth())
                    Note("Downloading from your PC")
                }
                Step.Installing -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Note("Confirm the install when Android asks. The first time, allow installs from Kotlin Go.")
                }
                Step.InBrowser -> {
                    Note(
                        "Your browser is downloading it. Open the download and tap Install; the first time, " +
                            "Android asks to allow installs from the browser." +
                            if (development) " Then open your app: it connects to this PC by itself." else "",
                    )
                    TextButton(onClick = { installer.openInBrowser() }, modifier = Modifier.fillMaxWidth()) { Text("Download again") }
                }
                is Step.Installed -> {
                    // The build knows this PC: it connects on its own, and kotlingo start keeps serving both.
                    val launch = now.packageName?.let(shell.packageManager::getLaunchIntentForPackage)
                    Note(
                        if (development) "Installed. It runs your code from this PC and updates on every save, like here."
                        else "Installed. It runs on its own, as it will for the people you share it with.",
                    )
                    if (launch != null) {
                        Button(
                            onClick = {
                                onDismiss()
                                shell.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Open the ${build.id} build") }
                    }
                }
                is Step.Failed -> {
                    Note(now.reason)
                    Button(onClick = { if (now.rebuild) make() else checks++ }, modifier = Modifier.fillMaxWidth()) { Text("Try again") }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

private const val POLL_MILLIS = 2_000L
private const val NO_INSTALL_AFTER_MILLIS = 6_000L
