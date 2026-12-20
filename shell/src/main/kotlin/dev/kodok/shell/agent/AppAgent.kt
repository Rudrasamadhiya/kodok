package dev.kodok.shell.agent

import android.app.Activity
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.graphics.scale
import dev.kodok.protocol.AgentCommand
import dev.kodok.protocol.AgentResult
import dev.kodok.protocol.AgentTarget
import dev.kodok.protocol.ScrollDirection
import dev.kodok.shell.session.Link
import dev.kodok.shell.session.Problem
import dev.kodok.shell.session.Session
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * Carries out an AI agent's commands on the app one session shows. Taps and typing go through the
 * elements' own semantics actions, so the app's handlers run just as they do for a finger.
 */
class AppAgent(
    /** The activity showing the session, while there is one. */
    private val activity: () -> ComponentActivity?,
    private val session: () -> Session,
    private val reload: () -> Unit,
) {
    suspend fun run(command: AgentCommand): AgentResult = withContext(Dispatchers.Main.immediate) {
        when (command) {
            AgentCommand.Status -> AgentResult(status())
            AgentCommand.Snapshot -> onScreen { AgentResult(snapshot(it)) }
            is AgentCommand.Tap -> onScreen { activity -> tap(activity, command) }
            is AgentCommand.Type -> onScreen { activity -> type(activity, command) }
            is AgentCommand.Scroll -> onScreen { activity -> scroll(activity, command) }
            is AgentCommand.Screenshot -> onScreen { activity -> screenshot(activity, command.maxSide) }
            is AgentCommand.Logs -> withContext(Dispatchers.IO) { AppLogs.read(command) }
            AgentCommand.Back -> onScreen { activity ->
                activity.onBackPressedDispatcher.onBackPressed()
                afterAction(activity, "Pressed back")
            }
            AgentCommand.Reload -> {
                reload()
                delay(RELOAD_SETTLE)
                // The PC may have to make the whole app first.
                withTimeoutOrNull(RELOAD_BUILD) { while (session().building) delay(100) }?.let { delay(RELOAD_SETTLE) }
                activity()?.let { afterAction(it, "Reloaded") } ?: AgentResult("Reloaded")
            }
        }
    }

    private suspend fun onScreen(act: suspend (ComponentActivity) -> AgentResult): AgentResult {
        val activity = activity() ?: return AgentResult("The app is not on screen; open it in Kodok.", failed = true)
        return act(activity)
    }

    private fun status(): String = buildString {
        val session = session()
        appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        activity()?.window?.decorView?.let { appendLine("Screen: ${it.width}x${it.height} px, on screen") } ?: appendLine("Screen: the app is in the background")
        appendLine("Link: ${session.link.describe()}")
        appendLine("App: ${session.app?.let { "${session.title}, build ${it.bundleId.take(8)}" } ?: "not loaded yet"}${if (session.building) " (building)" else ""}")
        session.problem?.let { append("Problem: ").appendLine(it.describe()) }
    }.trimEnd()

    private fun snapshot(activity: Activity): String {
        val screen = ComposeScreen.of(activity)
        val session = session()
        val header = "${session.title} · build ${session.app?.bundleId?.take(8) ?: "none"}"
        val problem = session.problem?.let { "\nProblem: ${it.describe()}" }.orEmpty()
        return if (screen.isEmpty) "$header$problem\n(no Compose content on screen)" else "$header$problem\n${screen.outline()}"
    }

    private suspend fun tap(activity: ComponentActivity, command: AgentCommand.Tap): AgentResult {
        val target = ComposeScreen.of(activity).find(command.target)
            ?: return notFound(activity, command.target.toString())
        val action = if (command.long) SemanticsActions.OnLongClick else SemanticsActions.OnClick
        val element = target.closest { it.config.getOrNull(action)?.action != null }
        val done = when {
            element != null -> element.node.config[action].action?.invoke() == true
            else -> touch(target, long = command.long) // no handler in semantics: a finger at its center
        }
        if (!done) return AgentResult("$target did not react to a ${if (command.long) "long press" else "tap"}", failed = true)
        return afterAction(activity, "${if (command.long) "Long-pressed" else "Tapped"} ${element ?: target}")
    }

    private suspend fun type(activity: ComponentActivity, command: AgentCommand.Type): AgentResult {
        val target = ComposeScreen.of(activity).find(command.target) ?: return notFound(activity, command.target.toString())
        val input = target.closest { it.config.contains(SemanticsActions.SetText) }
            ?: return AgentResult("$target is not a text input", failed = true)
        val current = input.node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
        val text = if (command.append) current + command.text else command.text
        input.node.config.getOrNull(SemanticsActions.RequestFocus)?.action?.invoke()
        if (input.node.config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text)) != true) {
            return AgentResult("$input did not accept the text", failed = true)
        }
        if (command.submit) {
            delay(FRAME)
            val ime = ComposeScreen.of(activity).find(AgentTarget(ref = input.ref))
                ?.node?.config?.getOrNull(SemanticsActions.OnImeAction)?.action
                ?: return afterAction(activity, "Typed into $input; it has no IME action to submit with")
            ime.invoke()
        }
        return afterAction(activity, "Typed \"${command.text}\" into $input${if (command.submit) " and submitted" else ""}")
    }

    private suspend fun scroll(activity: ComponentActivity, command: AgentCommand.Scroll): AgentResult {
        val screen = ComposeScreen.of(activity)
        val area = (command.target?.let { target -> screen.find(target) ?: return notFound(activity, target.toString()) }
            ?.closest { it.config.contains(SemanticsActions.ScrollBy) }
            ?: screen.largestScrollable())
            ?: return AgentResult("Nothing on screen scrolls", failed = true)
        val scrollBy = area.node.config[SemanticsActions.ScrollBy].action ?: return AgentResult("$area cannot scroll", failed = true)
        val bounds = area.node.boundsInWindow
        val (x, y) = when (command.direction) {
            ScrollDirection.Down -> 0f to bounds.height * PAGE
            ScrollDirection.Up -> 0f to -bounds.height * PAGE
            ScrollDirection.Right -> bounds.width * PAGE to 0f
            ScrollDirection.Left -> -bounds.width * PAGE to 0f
            ScrollDirection.Top -> 0f to -Float.MAX_VALUE
            ScrollDirection.Bottom -> 0f to Float.MAX_VALUE
        }
        if (command.direction == ScrollDirection.Top || command.direction == ScrollDirection.Bottom) {
            // Lazy lists only know the size of what they have composed: page until the end stops moving.
            val step = if (y < 0) -bounds.height else bounds.height
            repeat(MAX_PAGES) { if (scrollBy(0f, step) != true) return@repeat; delay(FRAME) }
        } else if (scrollBy(x, y) != true) {
            return afterAction(activity, "$area is already at the ${command.direction.name.lowercase()} end")
        }
        return afterAction(activity, "Scrolled $area ${command.direction.name.lowercase()}")
    }

    /** A finger down and up at [target]'s center, for elements that take touches without semantics actions. */
    private suspend fun touch(target: ComposeScreen.Element, long: Boolean): Boolean {
        val (x, y) = target.centerInWindow
        val window: View = target.rootView.rootView
        val down = SystemClock.uptimeMillis()
        fun event(action: Int, time: Long) = MotionEvent.obtain(down, time, action, x, y, 0).also {
            window.dispatchTouchEvent(it)
            it.recycle()
        }
        event(MotionEvent.ACTION_DOWN, down)
        delay(if (long) LONG_PRESS else FRAME)
        event(MotionEvent.ACTION_UP, SystemClock.uptimeMillis())
        return true
    }

    private suspend fun screenshot(activity: Activity, maxSide: Int): AgentResult {
        val view = activity.window.decorView
        if (view.width == 0 || view.height == 0) return AgentResult("The app has not been laid out yet", failed = true)
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val copied = suspendCancellableCoroutine { continuation ->
            PixelCopy.request(activity.window, bitmap, { continuation.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
        }
        if (!copied) return AgentResult("Android could not copy the screen", failed = true)
        val scale = minOf(1f, maxSide.toFloat() / max(bitmap.width, bitmap.height))
        val scaled = if (scale < 1f) bitmap.scale((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt()) else bitmap
        val jpeg = withContext(Dispatchers.Default) {
            ByteArrayOutputStream().use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out); out.toByteArray() }
        }
        return AgentResult("Screenshot ${scaled.width}x${scaled.height} (screen ${view.width}x${view.height})", Base64.encodeToString(jpeg, Base64.NO_WRAP))
    }

    private fun notFound(activity: Activity, what: String) =
        AgentResult("Nothing on screen matches $what\n\n${snapshot(activity)}", failed = true)

    /** What was done, then the screen once the app has reacted to it. */
    private suspend fun afterAction(activity: Activity, done: String): AgentResult {
        delay(SETTLE)
        return AgentResult("$done\n\n${snapshot(activity)}")
    }

    private fun Link.describe(): String = when (this) {
        Link.Connecting -> "connecting"
        is Link.Connected -> "connected"
        is Link.Reconnecting -> "reconnecting ($reason)"
        is Link.Rejected -> "refused by the dev server: $reason"
    }

    private fun Problem.describe(): String = when (this) {
        is Problem.BuildFailed -> "build failed\n" + diagnostics.joinToString("\n") { "  $it" }
        is Problem.LoadFailed -> "the build could not be loaded\n$details"
        is Problem.Crashed -> "the app crashed\n$stackTrace"
    }

    private companion object {
        const val FRAME = 32L
        const val SETTLE = 450L
        const val RELOAD_SETTLE = 1500L
        const val RELOAD_BUILD = 60_000L
        const val LONG_PRESS = 700L
        const val PAGE = 0.8f
        const val MAX_PAGES = 40
        const val JPEG_QUALITY = 80
    }
}
