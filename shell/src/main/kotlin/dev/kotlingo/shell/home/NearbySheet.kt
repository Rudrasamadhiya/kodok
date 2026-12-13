package dev.kotlingo.shell.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kotlingo.client.FoundServer
import dev.kotlingo.shell.ui.ProjectAvatar
import dev.kotlingo.shell.ui.ShellIcons

/**
 * A dev server that just appeared on this Wi-Fi, offered the way AirDrop offers a file: a glass card
 * drops from the top over the blurred home screen, the project's icon at the middle of a radar.
 * Open runs it; Not now, a tap outside or Back puts it away (it stays under On this network).
 */
@Composable
fun NearbySheet(arrival: FoundServer?, onOpen: (FoundServer) -> Unit, onDismiss: (FoundServer) -> Unit) {
    val haptics = LocalHapticFeedback.current
    // Kept while the card animates away, after the arrival is gone.
    val shown = remember { LastShown() }
    if (arrival != null) shown.value = arrival
    LaunchedEffect(arrival?.server?.link) {
        if (arrival != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    AnimatedVisibility(arrival != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(180))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isDark()) 0.35f else 0.18f))
                .clickable(remember { MutableInteractionSource() }, indication = null) { shown.value?.let(onDismiss) },
        )
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(
            arrival != null,
            enter = slideInVertically(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow)) { -it } +
                scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow), initialScale = 0.86f) +
                fadeIn(tween(160)),
            exit = slideOutVertically(tween(220)) { -it / 2 } + scaleOut(tween(220), targetScale = 0.92f) + fadeOut(tween(180)),
        ) {
            shown.value?.let { found -> GlassCard(found, onOpen = { onOpen(found) }, onDismiss = { onDismiss(found) }) }
        }
    }
}

@Composable
private fun GlassCard(found: FoundServer, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val dark = isDark()
    val shape = RoundedCornerShape(36.dp)
    Column(
        Modifier
            .widthIn(max = 440.dp)
            .fillMaxWidth()
            .clip(shape)
            // Frosted glass: the blurred home screen shows through a milky fill...
            .background(
                Brush.verticalGradient(
                    if (dark) listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.07f))
                    else listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.66f)),
                ),
            )
            // ...under a rim that catches the light at the top left and again at the bottom right.
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
                        Color.White.copy(alpha = 0.06f),
                        Color.White.copy(alpha = if (dark) 0.28f else 0.6f),
                    ),
                ),
                shape,
            )
            .padding(horizontal = 22.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(ShellIcons.Wifi, contentDescription = null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                "Nearby on this Wi-Fi",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Radar { ProjectAvatar(found.server, found.info.name, found.info.hasIcon, size = 76.dp) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                found.info.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${statusOf(found.info.build)} · kotlingo start on ${found.server.link.removePrefix("kotlingo://")}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Not now", Modifier.weight(1f), filled = false, onClick = onDismiss)
            Pill("Open", Modifier.weight(1f), filled = true, onClick = onOpen)
        }
    }
}

/** Rings that leave the icon and fade, three at a time, as AirDrop looks for nearby devices. */
@Composable
private fun Radar(content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    val motion = rememberInfiniteTransition(label = "radar")
    val waves = List(RINGS) { index ->
        motion.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(RING_MILLIS, easing = LinearEasing), RepeatMode.Restart, StartOffset(index * RING_MILLIS / RINGS)),
            label = "ring$index",
        )
    }
    Box(
        Modifier
            .size(156.dp)
            .drawBehind {
                val start = 40.dp.toPx()
                waves.forEach { wave ->
                    val t = wave.value
                    drawCircle(
                        color = color.copy(alpha = 0.42f * (1f - t)),
                        radius = start + (size.minDimension / 2 - start) * t,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
                drawCircle(color.copy(alpha = 0.12f), radius = start + 6.dp.toPx())
            },
        contentAlignment = Alignment.Center,
    ) {
        val lift by motion.animateFloat(0.97f, 1.03f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "lift")
        Box(Modifier.graphicsLayer { scaleX = lift; scaleY = lift }) { content() }
    }
}

@Composable
private fun Pill(label: String, modifier: Modifier, filled: Boolean, onClick: () -> Unit) {
    val dark = isDark()
    Box(
        modifier
            .height(50.dp)
            .clip(CircleShape)
            .background(
                when {
                    filled -> MaterialTheme.colorScheme.primary
                    dark -> Color.White.copy(alpha = 0.12f)
                    else -> Color.Black.copy(alpha = 0.06f)
                },
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The arrival last shown: read while its card animates away. Not state: it never redraws anything. */
private class LastShown {
    var value: FoundServer? = null
}

private fun statusOf(build: String) = when (build) {
    "ready" -> "Ready"
    "building" -> "Building"
    else -> "Has errors"
}

@Composable
private fun isDark() = MaterialTheme.colorScheme.background.luminance() < 0.5f

private const val RINGS = 3
private const val RING_MILLIS = 2400
