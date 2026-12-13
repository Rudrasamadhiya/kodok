package dev.kotlingo.shell.ui

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** Android blurs what is behind a view from 12 on; before that the glass is frosted thicker instead. */
val BlursBehind: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun isDarkShell(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/**
 * Liquid glass, as on AirDrop's cards: a milky fill the blurred screen shows through, under a rim
 * that catches the light at the top left and again at the bottom right.
 */
fun Modifier.liquidGlass(shape: Shape, dark: Boolean): Modifier {
    val fill = when {
        BlursBehind && dark -> listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.07f))
        BlursBehind -> listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.66f))
        dark -> listOf(Color(0xF2232329), Color(0xF01A1A1F))
        else -> listOf(Color(0xFAFFFFFF), Color(0xF5F4F3F8))
    }
    val rim = listOf(
        Color.White.copy(alpha = if (dark) 0.55f else 0.95f),
        Color.White.copy(alpha = 0.06f),
        Color.White.copy(alpha = if (dark) 0.28f else 0.6f),
    )
    return clip(shape)
        .background(Brush.verticalGradient(fill))
        .border(1.dp, Brush.linearGradient(rim), shape)
}

/** Rings that leave [content] and fade, three at a time, as AirDrop looks for nearby devices. */
@Composable
fun Radar(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    val motion = rememberInfiniteTransition(label = "radar")
    val waves = List(RINGS) { index ->
        motion.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(RING_MILLIS, easing = LinearEasing), RepeatMode.Restart, StartOffset(index * RING_MILLIS / RINGS)),
            label = "ring$index",
        )
    }
    val lift by motion.animateFloat(0.97f, 1.03f, infiniteRepeatable(tween(1100), RepeatMode.Reverse), label = "lift")
    Box(
        modifier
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
        Box(Modifier.graphicsLayer { scaleX = lift; scaleY = lift }) { content() }
    }
}

private const val RINGS = 3
private const val RING_MILLIS = 2400
