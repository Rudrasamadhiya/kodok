package dev.kotlingo.shell.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import dev.kotlingo.client.ServerAddress
import dev.kotlingo.shell.R

/** Kotlin Go's mark, the same as the launcher icon: the Launch rocket, always on its light tile. */
@Composable
fun LogoMark(size: Dp, modifier: Modifier = Modifier) {
    RocketTile(size, modifier, alwaysLight = true) {
        Image(painterResource(R.drawable.kg_rocket), contentDescription = null, Modifier.fillMaxSize())
    }
}

/**
 * A project's launcher icon from its dev server, or a rocket of the Launch series when it has none.
 * While its dev server is [building], Kotlin Go's blue rocket flies in its place; the project's icon
 * comes back, fetched again, once the build is done.
 */
@Composable
fun ProjectAvatar(server: ServerAddress, name: String, hasIcon: Boolean, size: Dp = 48.dp, building: Boolean = false) {
    // After a build the icon may be a new one: it is asked for again rather than read from the cache.
    var built by remember(server) { mutableStateOf(false) }
    if (building) built = true
    Crossfade(building, label = "building") { flying ->
        if (flying) FlyingRocket(size) else StillIcon(server, name, hasIcon, size, fresh = built)
    }
}

@Composable
private fun StillIcon(server: ServerAddress, name: String, hasIcon: Boolean, size: Dp, fresh: Boolean) {
    var failed by remember(server) { mutableStateOf(false) }
    if (hasIcon && !failed) {
        val context = LocalContext.current
        val request = remember(server, fresh) {
            ImageRequest.Builder(context).data(server.iconUrl.toString())
                .apply { if (fresh) memoryCachePolicy(CachePolicy.WRITE_ONLY).diskCachePolicy(CachePolicy.WRITE_ONLY) }
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = Modifier.size(size).clip(tileShape(size)),
        )
    } else {
        RocketTile(size) {
            Image(painterResource(fallbackRocket(name)), contentDescription = null, Modifier.fillMaxSize())
        }
    }
}

/** What the phone is waiting for, each with its own rocket of the Launch series. */
enum class Waiting { Connecting, Building, Unreachable }

/**
 * Shown while a project loads. Connecting: the Preview rocket, the one with the Wi-Fi ripples, sending
 * out rings toward the PC. Building: Kotlin Go's blue rocket in flight, as in the project lists.
 * Unreachable: that rocket on the ground, its flame out, still pinging slowly while it retries.
 */
@Composable
fun ProjectLoader(waiting: Waiting, size: Dp = 112.dp) {
    Box(Modifier.size(size * 2), contentAlignment = Alignment.Center) {
        Crossfade(waiting, label = "waiting") { stage ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (stage) {
                    Waiting.Connecting -> {
                        Pings(size, SIGNAL, periodMillis = 1600)
                        RocketTile(size) {
                            Image(painterResource(R.drawable.kg_rocket_preview), contentDescription = "Connecting", Modifier.fillMaxSize())
                        }
                    }
                    Waiting.Building -> FlyingRocket(size)
                    Waiting.Unreachable -> {
                        Pings(size, MaterialTheme.colorScheme.outline, periodMillis = 3200)
                        RocketTile(size) {
                            Image(
                                painterResource(R.drawable.kg_rocket_default_body),
                                contentDescription = "Can't reach the dev server",
                                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }),
                                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.6f },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Rings leaving the tile one after another and fading as they widen, like a signal sent out. */
@Composable
private fun Pings(size: Dp, color: Color, periodMillis: Int) {
    val motion = rememberInfiniteTransition(label = "pings")
    val phase by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(periodMillis, easing = LinearEasing)), label = "phase")
    Canvas(Modifier.size(size * 2)) {
        val tile = size.toPx() / 2
        val reach = this.size.minDimension / 2 - tile
        repeat(PINGS) { i ->
            val t = (phase + i.toFloat() / PINGS) % 1f
            drawCircle(
                color = color.copy(alpha = (1f - t) * 0.55f),
                radius = tile * 0.9f + reach * FastOutSlowInEasing.transform(t),
                style = Stroke(width = (1f - t) * 3.dp.toPx() + 1.dp.toPx()),
            )
        }
    }
}

private const val PINGS = 3

/** The Preview rocket's ripple green (make_icons.py), the colour of the signal. */
private val SIGNAL = Color(0xFF34D399)

/** Kotlin Go's blue rocket in flight, hovering with its flame flickering: something is being made. */
@Composable
private fun FlyingRocket(size: Dp) {
    val motion = rememberInfiniteTransition(label = "flight")
    val hover by motion.animateFloat(-1f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "hover")
    val burn by motion.animateFloat(0.7f, 1.15f, infiniteRepeatable(tween(140, easing = LinearEasing), RepeatMode.Reverse), label = "burn")
    RocketTile(size) {
        val lift = Modifier.fillMaxSize().graphicsLayer { translationY = hover * this.size.height * 0.04f }
        Image(
            painterResource(R.drawable.kg_rocket_default_flame),
            contentDescription = null,
            // The flame flickers from where it leaves the rocket.
            modifier = lift.graphicsLayer {
                scaleY = burn
                alpha = 0.75f + 0.25f * burn
                transformOrigin = TransformOrigin(0.5f, FLAME_TOP)
            },
        )
        Image(painterResource(R.drawable.kg_rocket_default_body), contentDescription = "Building", modifier = lift)
    }
}

@Composable
private fun RocketTile(size: Dp, modifier: Modifier = Modifier, alwaysLight: Boolean = false, content: @Composable () -> Unit) {
    val dark = !alwaysLight && MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(
        modifier
            .size(size)
            .clip(tileShape(size))
            .background(if (dark) Brand.TileDark else Brand.Tile)
            // On a dark page a faint rim lifts the dark tile off it.
            .then(if (dark) Modifier.border(1.dp, Color.White.copy(alpha = 0.09f), tileShape(size)) else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

private fun tileShape(size: Dp) = RoundedCornerShape(size * 0.28f)

/** Projects without an icon each keep one rocket of the series, picked by name. */
private fun fallbackRocket(name: String): Int = FALLBACK_ROCKETS[Math.floorMod(name.hashCode(), FALLBACK_ROCKETS.size)]

private val FALLBACK_ROCKETS = listOf(
    R.drawable.kg_rocket_default,
    R.drawable.kg_rocket_playground,
    R.drawable.kg_rocket_canary,
    R.drawable.kg_rocket_multiplatform,
    R.drawable.kg_rocket_preview,
)

/** Where the flame meets the rocket, as a fraction of the icon's height (FLAME_TOP in make_icons.py). */
private const val FLAME_TOP = 69.52f / 108f

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = modifier,
    )
}
