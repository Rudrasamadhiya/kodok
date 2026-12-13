package dev.kotlingo.shell.session

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kotlingo.shell.ui.BlursBehind
import dev.kotlingo.shell.ui.ProjectAvatar
import dev.kotlingo.shell.ui.Radar
import dev.kotlingo.shell.ui.ShellIcons
import dev.kotlingo.shell.ui.isDarkShell
import dev.kotlingo.shell.ui.liquidGlass
import kotlin.math.hypot

/** Where an update of the running app is: the steps the veil shows, in order. */
enum class UpdateStep(val label: String) { Reconnecting("Reconnect"), Building("Build"), Updated("Update") }

/**
 * Covers the running app while a new build is on its way, the way AirDrop covers the screen while
 * something arrives: the app goes out of focus behind a glass card with the project's icon in a
 * radar, and the steps Reconnect, Build and Update. When the build is in, the veil opens from the
 * middle like a drop spreading, onto the new app. Tapping the card opens the dev menu.
 */
@Composable
fun UpdateVeil(step: UpdateStep?, session: Session, onOpenMenu: () -> Unit) {
    // Shown while the veil opens, after the step is gone.
    val last = remember { LastStep() }
    if (step != null) last.value = step
    val presence by animateFloatAsState(if (step != null) 1f else 0f, tween(if (step != null) 260 else 520, easing = FastOutSlowInEasing), label = "veil")
    val shown = last.value ?: return
    if (presence == 0f) return
    val dark = isDarkShell()
    val opening = step == null

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                if (opening) {
                    // The new app shows through a hole that grows from the middle to the corners.
                    drawCircle(Color.Black, radius = (1f - presence) * hypot(size.width, size.height) / 2, center = Offset(size.width / 2, size.height / 2), blendMode = BlendMode.Clear)
                }
            }
            .graphicsLayer { alpha = if (opening) 1f else presence }
            .background(veilColor(dark))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onOpenMenu),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(28.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    val scale = 0.9f + 0.1f * presence
                    scaleX = scale
                    scaleY = scale
                    alpha = presence
                }
                .liquidGlass(RoundedCornerShape(36.dp), dark)
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Radar { ProjectAvatar(session.server, session.title, hasIcon = true, size = 76.dp) }
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    session.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when (shown) {
                        UpdateStep.Reconnecting -> "Waiting for kotlingo start on ${session.server}. Tap for options."
                        UpdateStep.Building -> "Compiling your changes on the computer"
                        UpdateStep.Updated -> "Your change is on the phone"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            Steps(shown)
        }
    }
}

/** Reconnect, Build, Update: done ones ticked, the current one breathing. */
@Composable
private fun Steps(current: UpdateStep) {
    val breath by rememberInfiniteTransition(label = "step").animateFloat(
        0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "breath",
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        UpdateStep.entries.forEach { step ->
            val done = step < current || current == UpdateStep.Updated
            val now = step == current && current != UpdateStep.Updated
            val primary = MaterialTheme.colorScheme.primary
            Row(
                Modifier
                    .background(
                        if (done || now) primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                        CircleShape,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (done) {
                    Icon(ShellIcons.Check, contentDescription = null, Modifier.size(14.dp), tint = primary)
                } else {
                    Box(
                        Modifier
                            .size(8.dp)
                            .graphicsLayer { alpha = if (now) breath else 0.3f }
                            .background(if (now) primary else MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                    )
                }
                Text(
                    step.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (done || now) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Over a blurred app a light tint is enough; with no blur (before Android 12) the veil frosts it over. */
private fun veilColor(dark: Boolean) = when {
    BlursBehind -> if (dark) Color.Black.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.2f)
    else -> if (dark) Color(0xD9101014) else Color(0xD9F4F3F8)
}

/** The step last shown: read while the veil opens. Not state: it never redraws anything. */
private class LastStep {
    var value: UpdateStep? = null
}
