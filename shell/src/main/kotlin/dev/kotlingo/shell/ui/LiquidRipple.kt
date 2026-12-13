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
import androidx.compose.ui.graphics.TransformOrigin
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The screen as liquid: whenever [drop] changes to something new, a drop lands at the front camera and
 * a wave runs out from it across [content], bending what is under it and leaving a band of colour, like
 * NameDrop and AirDrop on the iPhone: the screen dips under the drop, a ring of light runs out
 * with the swell, and the screen springs back as it settles. [onSettled] hears when the screen is
 * still again. Android runs the wave as a shader from 13 on; before that the screen is drawn through
 * a mesh that the same wave moves.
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
        // Nothing drawn yet (the screen not laid out, or leaving): no wave, as there is nothing to move.
        if (layer.size.width <= 0 || layer.size.height <= 0) return@LaunchedEffect onSettled(drop)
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
                // The screen gives under the drop and springs back.
                val dip = if (running) wave.dip(clock.value) else 0f
                scaleX = 1f - DIP_DEPTH * dip
                scaleY = 1f - DIP_DEPTH * dip
                transformOrigin = TransformOrigin(0.5f, 0f)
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
                if (running) drawLight(wave, clock.value)
            },
    ) { content() }
}

/**
 * How the wave moves, in pixels and seconds: one broad swell that runs from the camera to the far
 * corners and rings out behind itself, as on the iPhone, rather than many small ripples.
 */
private class Wave(val density: Float) {
    val amplitude = 26f * density
    val frequency = 11f
    val decay = 3.4f
    val speed = 1000f * density

    /** Near the drop the wave eases in, so the middle does not tear. */
    val calm = 120f * density

    /** The front camera: the middle of the top edge, just under it. */
    fun origin(width: Float) = Offset(width / 2, 18f * density)

    /** Long enough for the wave to cross to the far corners and settle. */
    fun seconds(width: Float, height: Float) = hypot(width / 2, height) / speed + 0.9f

    /** How far behind the front the first crest rides, where the light is. */
    val crestLag = speed * PI.toFloat() / (2 * frequency)

    /** How far a point [distance] from the drop is pushed at [time], as a share of [amplitude] (-1 to 1). */
    fun swell(distance: Float, time: Float): Float {
        val since = (time - distance / speed).coerceAtLeast(0f)
        if (since == 0f) return 0f
        val ease = (distance / calm).coerceIn(0f, 1f)
        return sin(frequency * since) * exp(-decay * since) * ease * ease * (3 - 2 * ease)
    }

    fun push(distance: Float, time: Float) = amplitude * swell(distance, time)

    /** How far the screen has given under the drop (0 to 1): in at once, back with a little overshoot. */
    fun dip(time: Float): Float = when {
        time < DIP_IN -> sin(time / DIP_IN * PI.toFloat() / 2)
        else -> exp(-5f * (time - DIP_IN)) * cos(7f * (time - DIP_IN))
    }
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
 * The light the water carries: a flash where the drop lands, then a ring of white light on the first
 * crest with colour at its edges, cyan inside and pink outside, as light splits in a drop of water.
 * Behind it, every later crest leaves a faint tint that fades as the water settles.
 */
private fun DrawScope.drawLight(wave: Wave, time: Float) {
    val origin = wave.origin(size.width)
    val far = hypot(size.width / 2, size.height)
    val total = wave.seconds(size.width, size.height)
    val fade = (1f - time / total).coerceIn(0f, 1f)

    // The drop landing.
    val flash = (1f - time / FLASH_SECONDS).coerceIn(0f, 1f)
    if (flash > 0f) {
        val radius = (40f + 80f * (1f - flash)) * wave.density
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f * flash), Color.White.copy(alpha = 0f)), origin, radius),
            radius,
            origin,
        )
    }

    // The ring of light on the first crest.
    val crest = wave.speed * time - wave.crestLag
    val band = 70f * wave.density
    if (crest > 0f && crest - band < far) {
        val outer = crest + band
        fun at(radius: Float) = (radius / outer).coerceIn(0f, 1f)
        val glow = fade * fade
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                at(crest - band) to Color.Transparent,
                at(crest - band * 0.5f) to Color(0xFF22D3EE).copy(alpha = 0.35f * glow),
                at(crest - band * 0.12f) to Color.White.copy(alpha = 0.7f * glow),
                at(crest + band * 0.15f) to Color.White.copy(alpha = 0.55f * glow),
                at(crest + band * 0.5f) to Color(0xFFF472B6).copy(alpha = 0.35f * glow),
                1f to Color.Transparent,
                center = origin,
                radius = outer,
            ),
            outer,
            origin,
        )
    }

    // The faint tint of the crests behind it.
    val stops = Array(COLOUR_STOPS + 1) { step ->
        val at = step.toFloat() / COLOUR_STOPS
        val swell = wave.swell(at * far, time)
        at to lerp(CREST_COLOURS, at).copy(alpha = 0.2f * abs(swell))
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

private const val MESH_COLUMNS = 32
private const val MESH_ROWS = 64

/** How much the screen gives under the drop, and how fast. */
private const val DIP_DEPTH = 0.035f
private const val DIP_IN = 0.12f

private const val FLASH_SECONDS = 0.45f
private const val COLOUR_STOPS = 96
