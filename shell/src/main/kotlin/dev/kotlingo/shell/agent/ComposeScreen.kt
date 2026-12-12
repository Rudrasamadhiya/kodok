package dev.kotlingo.shell.agent

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import dev.kotlingo.protocol.AgentTarget
import kotlin.math.roundToInt

/**
 * What the activity's windows show, read from Compose's semantics: the same tree TalkBack reads,
 * with each element's text, role, test tag, state and actions.
 */
internal class ComposeScreen private constructor(private val roots: List<Root>) {

    /** One Compose hierarchy in one window; windows later in the list are on top. */
    private class Root(val view: View, val owner: ViewRootForTest) {
        val windowOffset: IntArray = IntArray(2).also { view.rootView.getLocationOnScreen(it) }
        val merged: SemanticsNode get() = owner.semanticsOwner.rootSemanticsNode
        val unmerged: SemanticsNode get() = owner.semanticsOwner.unmergedRootSemanticsNode
    }

    /** An element found on screen, with the window it is in. */
    class Element internal constructor(val node: SemanticsNode, internal val rootView: View, private val offset: IntArray) {
        val ref: String get() = "e${node.id}"
        val label: String get() = node.label()

        /** Center on screen, in pixels. */
        val center: Pair<Int, Int>
            get() = node.boundsInWindow.let { (offset[0] + it.center.x).roundToInt() to (offset[1] + it.center.y).roundToInt() }

        /** Center in its window, for touch events sent to the window. */
        internal val centerInWindow: Pair<Float, Float> get() = node.boundsInWindow.center.let { it.x to it.y }

        /** This element or the nearest one around it that has [has]. */
        fun closest(has: (SemanticsNode) -> Boolean): Element? =
            generateSequence(node) { it.parent }.firstOrNull(has)?.let { Element(it, rootView, offset) }

        override fun toString(): String = "[$ref]${label.takeIf { it.isNotEmpty() }?.let { " \"$it\"" } ?: ""}"
    }

    val isEmpty: Boolean get() = roots.isEmpty()

    /** One line per element worth acting on or reading, indented under the elements that hold it. */
    fun outline(): String = buildString {
        roots.forEachIndexed { index, root ->
            if (index > 0) appendLine(if (root.merged.config.contains(SemanticsProperties.IsDialog)) "— dialog —" else "— window on top —")
            appendNode(root.merged, root, depth = 0)
        }
    }.trimEnd()

    private fun StringBuilder.appendNode(node: SemanticsNode, root: Root, depth: Int) {
        if (!node.isShown(root.view)) return
        val line = node.describe()
        val childDepth = if (line != null) {
            val element = Element(node, root.view, root.windowOffset)
            val (x, y) = element.center
            append("  ".repeat(depth)).append("[${element.ref}] ").append(line).append(" @").append(x).append(',').append(y).append('\n')
            depth + 1
        } else {
            depth
        }
        node.children.forEach { appendNode(it, root, childDepth) }
    }

    /** The element [target] names: refs and labels from the outline, tags from the full tree. */
    fun find(target: AgentTarget): Element? {
        fun all(merged: Boolean) = roots.asReversed().asSequence().flatMap { root ->
            (if (merged) root.merged else root.unmerged).descendants()
                .filter { it.isShown(root.view) }
                .map { Element(it, root.view, root.windowOffset) }
        }
        target.ref?.let { ref -> return all(merged = true).firstOrNull { it.ref == ref } }
        target.tag?.let { tag -> return all(merged = false).firstOrNull { it.node.config.getOrNull(SemanticsProperties.TestTag) == tag } }
        val text = target.text ?: return null
        val matches = all(merged = true).filter { it.label.contains(text, ignoreCase = true) }.toList()
        // An exact label beats a partial one, and something to act on beats plain text.
        return matches.sortedWith(
            compareByDescending<Element> { it.label.equals(text, ignoreCase = true) }
                .thenByDescending { it.node.config.contains(SemanticsActions.OnClick) || it.node.config.contains(SemanticsActions.SetText) },
        ).firstOrNull()
    }

    /** The scrollable element with the largest area, top window first. */
    fun largestScrollable(): Element? = roots.asReversed().firstNotNullOfOrNull { root ->
        root.merged.descendants()
            .filter { it.isShown(root.view) && it.config.contains(SemanticsActions.ScrollBy) }
            .maxByOrNull { it.boundsInWindow.width * it.boundsInWindow.height }
            ?.let { Element(it, root.view, root.windowOffset) }
    }

    companion object {
        /** The Compose content of [activity]'s windows, dialogs and popups included. */
        fun of(activity: Activity): ComposeScreen {
            val token = activity.window.decorView.applicationWindowToken
            val roots = windowRootViews(activity)
                .filter { it.isShown && it.applicationWindowToken == token }
                .flatMap { window -> window.composeViews().map { Root(it as View, it) } }
            return ComposeScreen(roots)
        }

        /**
         * Every window's root view, in stacking order. Android lists them only in a hidden field,
         * which test tools read too; without it, the activity's own window is all there is.
         */
        @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
        private fun windowRootViews(activity: Activity): List<View> = try {
            val global = Class.forName("android.view.WindowManagerGlobal")
            val instance = global.getMethod("getInstance").invoke(null)
            @Suppress("UNCHECKED_CAST")
            (global.getDeclaredField("mViews").apply { isAccessible = true }.get(instance) as List<View>).toList()
        } catch (e: ReflectiveOperationException) {
            listOf(activity.window.decorView)
        }

        private fun View.composeViews(): List<ViewRootForTest> = when {
            this is ViewRootForTest -> listOf(this)
            this is ViewGroup -> (0 until childCount).flatMap { getChildAt(it).composeViews() }
            else -> emptyList()
        }

        private fun SemanticsNode.descendants(): Sequence<SemanticsNode> = sequence {
            yield(this@descendants)
            children.forEach { yieldAll(it.descendants()) }
        }

        private fun SemanticsNode.isShown(window: View): Boolean {
            val bounds = boundsInWindow
            if (bounds.width <= 0f || bounds.height <= 0f) return false
            if (config.contains(SemanticsProperties.HideFromAccessibility)) return false
            val visible = Rect().also { window.rootView.getWindowVisibleDisplayFrame(it) }
            return bounds.right > 0 && bounds.bottom > 0 && bounds.left < window.rootView.width && bounds.top < maxOf(visible.bottom, window.rootView.height)
        }

        private fun SemanticsNode.label(): String {
            val parts = buildList {
                config.getOrNull(SemanticsProperties.ContentDescription)?.let { addAll(it) }
                config.getOrNull(SemanticsProperties.Text)?.let { texts -> addAll(texts.map { it.text }) }
            }
            return parts.filter { it.isNotBlank() }.distinct().joinToString(" · ")
        }

        /** The element's line in the outline, or null for a plain container. */
        private fun SemanticsNode.describe(): String? {
            val config = config
            val editable = config.getOrNull(SemanticsProperties.EditableText)
            val clickable = config.contains(SemanticsActions.OnClick)
            val scrollable = config.contains(SemanticsActions.ScrollBy)
            val role = config.getOrNull(SemanticsProperties.Role)?.toString()?.lowercase()
            val tag = config.getOrNull(SemanticsProperties.TestTag)
            val label = label()
            val kind = when {
                editable != null || config.contains(SemanticsActions.SetText) -> "input"
                role != null -> role
                scrollable -> "list"
                clickable -> "item"
                config.contains(SemanticsProperties.Heading) -> "heading"
                label.isNotEmpty() -> "text"
                tag != null -> "element"
                else -> return null
            }
            val states = buildList {
                when (config.getOrNull(SemanticsProperties.ToggleableState)) {
                    ToggleableState.On -> add("on")
                    ToggleableState.Off -> add("off")
                    ToggleableState.Indeterminate -> add("mixed")
                    null -> Unit
                }
                if (config.getOrNull(SemanticsProperties.Selected) == true) add("selected")
                if (config.getOrNull(SemanticsProperties.Focused) == true) add("focused")
                if (config.contains(SemanticsProperties.Disabled)) add("disabled")
                if (config.contains(SemanticsProperties.Password)) add("password")
                if (kind != "list" && scrollable) add("scrollable")
                if (kind != "item" && kind != "input" && clickable) add("clickable")
            }
            return buildString {
                append(kind)
                val shown = if (editable != null && !config.contains(SemanticsProperties.Password)) editable.text else label
                if (shown.isNotEmpty()) append(" \"").append(shown.replace('\n', ' ').take(MAX_LABEL)).append('"')
                if (editable != null && label.isNotEmpty() && label != shown) append(" (").append(label.take(MAX_LABEL)).append(')')
                if (tag != null) append(" #").append(tag)
                if (states.isNotEmpty()) append(" (").append(states.joinToString()).append(')')
            }
        }

        private const val MAX_LABEL = 160
    }
}
