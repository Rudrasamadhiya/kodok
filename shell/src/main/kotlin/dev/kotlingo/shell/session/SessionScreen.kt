package dev.kotlingo.shell.session

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kotlingo.shell.ui.LiquidRipple
import dev.kotlingo.shell.ui.ProjectLoader
import dev.kotlingo.shell.ui.Waiting
import dev.kotlingo.shell.ui.ShellTheme
import kotlinx.coroutines.delay

/** The loaded app, full screen, with the shell's status and errors drawn on top. */
@Composable
fun SessionScreen(
    session: Session,
    onOpenMenu: () -> Unit,
    onReload: () -> Unit,
    toolsButton: Boolean,
    onRetry: () -> Unit,
    onDismissProblem: () -> Unit,
    onClose: () -> Unit,
    onDevelopmentBuild: () -> Unit,
) {
    // Registered before the app's content, so the app's own back handling takes precedence.
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize()) {
        val app = session.app
        if (app != null) {
            // Each new build, and each reload, lands as a drop at the camera, and the wave carries it across the screen.
            LiquidRipple(app) { AppHost(app, onDevelopmentBuild) }
        } else if (session.problem is Problem.Crashed) {
            ShellTheme { CrashedScreen(session.problem, onReload, onClose) }
        } else {
            ShellTheme { WaitingScreen(session, onRetry, onClose) }
        }

        ShellTheme {
            if (app != null && toolsButton) {
                // On the right edge, a little above the middle: clear of the app's top bar and its bottom navigation.
                ToolsButton(onReload, onOpenMenu, Modifier.align(BiasAlignment(1f, -0.25f)).padding(end = 10.dp))
            }
            if (app != null) {
                StatusPill(session, onOpenMenu, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
            }
            session.problem?.takeIf { it !is Problem.Crashed }?.let { problem ->
                ProblemPanel(problem, onDismissProblem, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun WaitingScreen(session: Session, onRetry: () -> Unit, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val link = session.link
            when (link) {
                Link.Connecting -> ProjectLoader(Waiting.Connecting)
                is Link.Connected -> ProjectLoader(Waiting.Building)
                is Link.Reconnecting -> ProjectLoader(Waiting.Unreachable)
                is Link.Rejected -> Unit
            }
            Text(
                when (link) {
                    Link.Connecting -> "Connecting to ${session.server}…"
                    is Link.Connected -> "Building ${link.projectName}…"
                    is Link.Reconnecting -> "Can't reach ${session.server}\n${link.reason}\nTrying again…"
                    is Link.Rejected -> link.reason
                },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
            )
            if (link is Link.Reconnecting || link is Link.Rejected) Button(onClick = onRetry) { Text("Retry now") }
            OutlinedButton(onClick = onClose) { Text("Close") }
        }
    }
}

/** Says what the shell is doing over the app; tapping it opens the dev menu. */
@Composable
private fun StatusPill(session: Session, onOpenMenu: () -> Unit, modifier: Modifier) {
    val link = session.link
    val reconnecting = link is Link.Reconnecting || link is Link.Connecting
    // A link that comes back within moments (a server restart, a network hiccup) is not worth a flash.
    var reconnectingShown by remember(reconnecting) { mutableStateOf(false) }
    if (reconnecting) {
        LaunchedEffect(Unit) {
            delay(RECONNECT_GRACE_MILLIS)
            reconnectingShown = true
        }
    }
    val text = when {
        link is Link.Rejected -> link.reason
        reconnecting -> "Reconnecting… tap for options".takeIf { reconnectingShown }
        session.building -> "Building…"
        else -> null
    }
    AnimatedVisibility(visible = text != null, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Surface(
            onClick = onOpenMenu,
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (link !is Link.Rejected) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    )
                }
                Text(text.orEmpty(), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** In place of an app that threw: Kotlin Go stayed up, and the app can start over once fixed. */
@Composable
private fun CrashedScreen(crash: Problem.Crashed, onReload: () -> Unit, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("The app crashed", style = MaterialTheme.typography.headlineSmall)
            Text(crash.cause, style = MaterialTheme.typography.titleMedium)
            Text(
                "The stack trace is in your terminal too. Save a fix to load the new build, or start this one again.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                crash.stackTrace,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onReload) { Text("Reload") }
                OutlinedButton(onClick = onClose) { Text("Close") }
            }
        }
    }
}

@Composable
private fun ProblemPanel(problem: Problem, onDismiss: () -> Unit, modifier: Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.navigationBarsPadding().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (problem) {
                        is Problem.BuildFailed -> "Build failed"
                        is Problem.LoadFailed -> "Couldn't load the app"
                        is Problem.Crashed -> "The app crashed"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
            Text(
                when (problem) {
                    is Problem.BuildFailed -> problem.diagnostics.joinToString("\n\n")
                    is Problem.LoadFailed -> problem.details
                    is Problem.Crashed -> problem.stackTrace
                },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }
    }
}

private const val RECONNECT_GRACE_MILLIS = 3_000L
