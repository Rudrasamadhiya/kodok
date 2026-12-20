package host

import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*

/** A screen of nothing but text, drawn by the real Compose runtime. */
class Node {
    var text = ""
    var click: (() -> Unit)? = null
    val children = ArrayList<Node>()
    override fun toString(): String = text + if (children.isEmpty()) "" else children.joinToString(" ", "[", "]")
    fun all(): List<Node> = listOf(this) + children.flatMap { it.all() }
}

class NodeApplier(root: Node) : AbstractApplier<Node>(root) {
    override fun insertTopDown(index: Int, instance: Node) = Unit
    override fun insertBottomUp(index: Int, instance: Node) { current.children.add(index, instance) }
    override fun remove(index: Int, count: Int) = repeat(count) { current.children.removeAt(index) }
    override fun move(from: Int, to: Int, count: Int) {
        val moved = List(count) { current.children.removeAt(from) }
        current.children.addAll(if (to > from) to - count else to, moved)
    }
    override fun onClear() = root.children.clear()
}

@Composable
fun Label(text: String) = ComposeNode<Node, NodeApplier>({ Node() }) { set(text) { this.text = it } }

@Composable
fun Button(text: String, onClick: () -> Unit) = ComposeNode<Node, NodeApplier>({ Node() }) {
    set(text) { this.text = it }
    set(onClick) { this.click = it }
}

@Composable
fun Column(content: @Composable () -> Unit) = ComposeNode<Node, NodeApplier>({ Node() }, { }, content)

class Tree(content: @Composable () -> Unit) {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val recomposer = Recomposer(scope.coroutineContext)
    private val root = Node()
    private var failure: Throwable? = null
    private val composition = Composition(NodeApplier(root), recomposer)

    init {
        scope.launch(CoroutineExceptionHandler { _, e -> failure = e }) { recomposer.runRecomposeAndApplyChanges() }
        composition.setContent(content)
        all += this
    }

    private fun frame() = repeat(3) {
        Snapshot.sendApplyNotifications()
        clock.sendFrame(0)
        failure?.let { throw it }
    }

    fun click(text: String): Tree {
        root.all().first { it.text == text }.click!!()
        frame()
        return this
    }

    /** Every button once, whatever the clicks change. */
    fun clickAll() {
        root.all().mapNotNull { it.click }.forEach { it() }
        frame()
    }

    override fun toString() = root.children.joinToString(" ")

    /**
     * Runs the whole screen again, also what Compose would skip. The public ways to do so forget what is remembered; the
     * flag they use does not, but it is internal.
     */
    private fun refresh() {
        fun Any.call(name: String, vararg args: Any): Any? = generateSequence<Class<*>>(javaClass) { it.superclass }
            .flatMap { it.declaredMethods.asSequence() }.first { it.name.substringBefore('$') == name && it.parameterCount == args.size }
            .apply { isAccessible = true }.invoke(this, *args)
        val composer = composition.call("getComposer")!!
        composer.javaClass.getDeclaredField("forceRecomposeScopes").apply { isAccessible = true }.setBoolean(composer, false) // Never reset by Compose.
        composer.call("forceRecomposeScopes")
        (recomposer as CompositionContext).call("invalidate", composition)
        frame()
    }

    companion object {
        private val all = ArrayList<Tree>()

        /** After an edit: every screen runs again, and keeps what it remembers. */
        @JvmStatic
        fun refreshAll() = all.forEach { it.refresh() }

        @JvmStatic
        fun forgetAll() = all.clear()
    }
}
