package dev.kotlingo.shell.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The screen as liquid: whenever [drop] changes to something new, a drop lands at the front camera and
 * a wave runs out from it across [content], bending what is under it and leaving a band of colour, like
 * NameDrop and AirDrop on the iPhone. [onSettled] hears when the screen is still again. The wave is the ripple from Apple's "Create custom visual effects
 * with SwiftUI" (WWDC24). Android runs it as a shader from 13 on; before that the screen is drawn
 * through a mesh that the same wave moves.
 */
@Composable
fun <T : Any> LiquidRipple(
    drop: T?,
    modifier: Modifier = Modifier,
    onSettled: (T) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val wave = remember(density) { Wave(density.density) }
    val clock = remember { Animatable(0f) }
    var running by remember { mutableStateOf(false) }
    // Before Android 13: what the wave moves, a picture of the content taken as the drop lands.
    val layer = rememberGraphicsLayer()
    var still by remember { mutableStateOf<ImageBitmap?>(null) }
    var size by remember { mutableStateOf(Size.Zero) }

    LaunchedEffect(drop) {
        if (drop == null) return@LaunchedEffect
        // Two frames, so the content the drop brought (a new build, a new project) is drawn first.
        repeat(2) { withFrameNanos { } }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) still = layer.toImageBitmap()
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        running = true
        clock.snapTo(0f)
        val seconds = wave.seconds(size.width, size.height)
        clock.animateTo(seconds, tween((seconds * 1000).toInt(), easing = LinearEasing))
        running = false
        still = null
        onSettled(drop)
    }

    Box(
        modifier
            .graphicsLayer {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    renderEffect = if (running) Shader.effect(wave, wave.origin(size.width), clock.value) else null
                }
            }
            .drawWithContent {
                size = this.size
                val picture = still
                if (running && picture != null) {
                    drawMesh(picture, wave, clock.value)
                } else {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
                if (running) drawColourBand(wave, clock.value)
            },
    ) { content() }
}

/**
 * How the wave moves, in pixels and seconds. Apple's ripple runs for a fraction of a second; this one is
 * slower, taller and rings longer, so the whole screen is seen to turn liquid.
 */
private class Wave(val density: Float) {
    val amplitude = 30f * density
    val frequency = 22f
    val decay = 2.6f
    val speed = 650f * density

    /** Near the drop the wave eases in, so the middle does not tear. */
    val calm = 140f * density

    /** The front camera: the middle of the top edge, just under it. */
    fun origin(width: Float) = Offset(width / 2, 18f * density)

    /** Long enough for the wave to cross to the far corners and settle. */
    fun seconds(width: Float, height: Float) = hypot(width / 2, height) / speed + 1.2f

    /** How far a point [distance] from the drop is pushed at [time], as a share of [amplitude] (-1 to 1). */
    fun swell(distance: Float, time: Float): Float {
        val since = (time - distance / speed).coerceAtLeast(0f)
        if (since == 0f) return 0f
        val ease = (distance / calm).coerceIn(0f, 1f)
        return sin(frequency * since) * exp(-decay * since) * ease * ease * (3 - 2 * ease)
    }

    fun push(distance: Float, time: Float) = amplitude * swell(distance, time)
}

/** The screen drawn through a grid whose points the wave pushes away from the drop and back. */
private fun DrawScope.drawMesh(picture: ImageBitmap, wave: Wave, time: Float) {
    val bitmap = picture.asAndroidBitmap()
    val origin = wave.origin(size.width)
    val points = FloatArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1) * 2)
    var i = 0
    for (row in 0..MESH_ROWS) {
        val y = size.height * row / MESH_ROWS
        for (column in 0..MESH_COLUMNS) {
            val x = size.width * column / MESH_COLUMNS
            val dx = x - origin.x
            val dy = y - origin.y
            val distance = hypot(dx, dy)
            val push = if (distance > 0f) wave.push(distance, time) / distance else 0f
            // The rim stays put, so the screen never pulls away from its edges.
            points[i++] = if (column == 0 || column == MESH_COLUMNS) x else x - dx * push
            points[i++] = if (row == 0 || row == MESH_ROWS) y else y - dy * push
        }
    }
    drawIntoCanvas { canvas ->
        canvas.nativeCanvas.save()
        canvas.nativeCanvas.scale(size.width / bitmap.width, size.height / bitmap.height)
        val sx = bitmap.width / size.width
        val sy = bitmap.height / size.height
        for (k in points.indices step 2) {
            points[k] *= sx
            points[k + 1] *= sy
        }
        canvas.nativeCanvas.drawBitmapMesh(bitmap, MESH_COLUMNS, MESH_ROWS, points, 0, null, 0, null)
        canvas.nativeCanvas.restore()
    }
}

/**
 * The colour the water carries: every crest tints the screen, from sky blue near the drop through violet
 * and pink to amber at the far corners, and fades as the water settles.
 */
private fun DrawScope.drawColourBand(wave: Wave, time: Float) {
    val origin = wave.origin(size.width)
    val far = hypot(size.width / 2, size.height)
    val stops = Array(COLOUR_STOPS + 1) { step ->
        val at = step.toFloat() / COLOUR_STOPS
        val swell = wave.swell(at * far, time)
        val hue = lerp(CREST_COLOURS, at)
        at to hue.copy(alpha = (0.42f * abs(swell)).coerceAtMost(0.42f))
    }
    drawCircle(Brush.radialGradient(*stops, center = origin, radius = far), radius = far, center = origin)
}

private val CREST_COLOURS = listOf(Color(0xFF38BDF8), Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFFF59E0B))

/** The colour [at] (0 to 1) of the way along [colours]. */
private fun lerp(colours: List<Color>, at: Float): Color {
    val position = at.coerceIn(0f, 1f) * (colours.size - 1)
    val index = position.toInt().coerceAtMost(colours.size - 2)
    return androidx.compose.ui.graphics.lerp(colours[index], colours[index + 1], position - index)
}

/** The ripple as Android 13's shader: the same wave, and the crests catch the light. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private object Shader {
    private val shader by lazy { RuntimeShader(SOURCE) }

    fun effect(wave: Wave, origin: Offset, time: Float): ComposeRenderEffect {
        shader.setFloatUniform("origin", origin.x, origin.y)
        shader.setFloatUniform("time", time)
        shader.setFloatUniform("amplitude", wave.amplitude)
        shader.setFloatUniform("frequency", wave.frequency)
        shader.setFloatUniform("decay", wave.decay)
        shader.setFloatUniform("speed", wave.speed)
        shader.setFloatUniform("calm", wave.calm)
        return RenderEffect.createRuntimeShaderEffect(shader, "image").asComposeRenderEffect()
    }

    private const val SOURCE = """
        uniform shader image;
        uniform float2 origin;
        uniform float time;
        uniform float amplitude;
        uniform float frequency;
        uniform float decay;
        uniform float speed;
        uniform float calm;

        half4 main(float2 position) {
            float2 away = position - origin;
            float distance = length(away);
            float since = max(0.0, time - distance / speed);
            float ease = smoothstep(0.0, 1.0, clamp(distance / calm, 0.0, 1.0));
            float push = since > 0.0 ? amplitude * sin(frequency * since) * exp(-decay * since) * ease : 0.0;
            float2 direction = distance > 0.0 ? away / distance : float2(0.0);
            half4 colour = image.eval(position - push * direction);
            colour.rgb += 0.3 * (push / amplitude) * colour.a;
            return colour;
        }
    """
}

private const val MESH_COLUMNS = 24
private const val MESH_ROWS = 48
private const val COLOUR_STOPS = 96
