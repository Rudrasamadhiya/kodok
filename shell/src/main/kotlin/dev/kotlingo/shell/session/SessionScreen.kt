package dev.kotlingo.shell.session

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.kotlingo.shell.ui.BlursBehind
import dev.kotlingo.shell.ui.ProjectLoader
import dev.kotlingo.shell.ui.ShellTheme
import kotlinx.coroutines.delay

/** The loaded app, full screen, with the shell's status and errors drawn on top. */
@Composable
fun SessionScreen(
    session: Session,
    onOpenMenu: () -> Unit,
    onRetry: () -> Unit,
    onDismissProblem: () -> Unit,
    onClose: () -> Unit,
) {
    // Registered before the app's content, so the app's own back handling takes precedence.
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize()) {
        val app = session.app
        val step = updateStep(session)
        if (app != null) {
            // Behind the update veil the app goes out of focus (where Android can blur, from 12 on).
            val focus by animateDpAsState(if (step != null && BlursBehind) 20.dp else 0.dp, tween(300), label = "focus")
            Box(Modifier.blur(focus)) { AppHost(app) }
        } else {
            ShellTheme { WaitingScreen(session, onRetry, onClose) }
        }

        ShellTheme {
            if (app != null) {
                UpdateVeil(step, session, onOpenMenu)
                RejectedPill(session.link, onOpenMenu, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
            }
            session.problem?.let { problem ->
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
            if (link !is Link.Rejected) ProjectLoader(session.server)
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

/**
 * What the update veil shows over the running app: Reconnecting (once the link has been down a few
 * seconds: a server restart or a network hiccup is not worth it), Building, and Updated for a moment
 * after a new build is in. Null while the app just runs.
 */
@Composable
private fun updateStep(session: Session): UpdateStep? {
    val link = session.link
    val reconnecting = link is Link.Reconnecting || link is Link.Connecting
    var reconnectingShown by remember(reconnecting) { mutableStateOf(false) }
    if (reconnecting) {
        LaunchedEffect(Unit) {
            delay(RECONNECT_GRACE_MILLIS)
            reconnectingShown = true
        }
    }
    // The build the developer has seen; a newer one is Updated until it has been shown a moment.
    val bundle = session.app?.bundleId
    var seen by remember { mutableStateOf(bundle) }
    val updated = bundle != null && seen != null && bundle != seen
    LaunchedEffect(bundle) {
        if (updated) delay(UPDATED_MILLIS)
        seen = bundle ?: seen
    }
    return when {
        session.app == null || link is Link.Rejected -> null
        updated -> UpdateStep.Updated
        reconnecting && reconnectingShown -> UpdateStep.Reconnecting
        session.building -> UpdateStep.Building
        else -> null
    }
}

/** Says why the server turned this phone away; tapping it opens the dev menu. */
@Composable
private fun RejectedPill(link: Link, onOpenMenu: () -> Unit, modifier: Modifier) {
    AnimatedVisibility(visible = link is Link.Rejected, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Surface(
            onClick = onOpenMenu,
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 4.dp,
        ) {
            Text(
                (link as? Link.Rejected)?.reason.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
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
private const val UPDATED_MILLIS = 900L
