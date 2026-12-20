package dev.kodok.shell.bundle

import android.os.Binder
import android.os.Parcel
import android.os.Parcelable
import android.util.Size
import android.util.SizeF
import android.util.SparseArray
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.snapshots.SnapshotMutableState
import androidx.compose.runtime.structuralEqualityPolicy
import java.io.Serializable

/**
 * What a loaded app keeps with `rememberSaveable`: scroll positions, Navigation's open screen, form text.
 *
 * It outlives the composition, so a rotation keeps it, and [carryOver] hands it from one build to the next,
 * so a save does too.
 */
class AppSavedState private constructor(private var saved: Map<String, List<Any?>>) {

    constructor() : this(emptyMap())

    private var registry: SaveableStateRegistry? = null

    val isEmpty: Boolean get() = saved.isEmpty()

    /** For a new composition of the app: starts from what the last one kept. */
    fun newRegistry(): SaveableStateRegistry =
        SaveableStateRegistry(saved, ::canBeSaved).also { registry = it }

    /** Reads the state off the screen. The app's own Savers run here: one that throws leaves the last state. */
    fun save() {
        saved = runCatching { registry?.performSave() }.getOrNull() ?: return
    }

    /** Keeps what is on the screen now, for an app that crashed: its screens go, and would take their values along. */
    fun detach() {
        save()
        registry = null
    }

    /**
     * The state for the next build, whose classes [loader] loads. Both builds have classes by the same names that
     * are not the same classes, so everything is written out and read back as the new build's, as Android
     * does for an app it restarts. What the new code can't read (a class it changed) is left out.
     */
    fun carryOver(loader: ClassLoader): AppSavedState {
        save()
        return AppSavedState(copyRegistry(saved, loader))
    }

    /**
     * Value by value, so that one the new code can't read takes no other with it. Compose hands a function's values
     * out in order: null holds the place of one that is left out, and its `rememberSaveable` starts it afresh.
     */
    private fun copyRegistry(registry: Map<String, List<Any?>>, loader: ClassLoader): Map<String, List<Any?>> =
        registry.mapValues { (_, values) -> values.mapTo(ArrayList()) { value -> runCatching { copy(value, loader) }.getOrNull() } }

    private fun copy(value: Any?, loader: ClassLoader): Any? {
        val screens = value.asScreens() ?: return copyOne(value, loader)
        return HashMap(screens.entries.associate { (screen, state) -> copyOne(screen, loader) to copyRegistry(state, loader) })
    }

    /**
     * What a SaveableStateHolder keeps, as Navigation and pagers do: each screen's own registry, by the screen's key.
     * Null for any other value.
     */
    @Suppress("UNCHECKED_CAST")
    private fun Any?.asScreens(): Map<Any, Map<String, List<Any?>>>? = (this as? Map<*, *>)?.takeIf { screens ->
        screens.isNotEmpty() && screens.values.all { state -> state is Map<*, *> && state.all { (key, values) -> key is String && values is List<*> } }
    } as Map<Any, Map<String, List<Any?>>>?

    private fun copyOne(value: Any?, loader: ClassLoader): Any? {
        val parcel = Parcel.obtain()
        try {
            parcel.writeValue(value)
            val end = parcel.dataPosition()
            // Something to read after it: a class that now reads more than it wrote runs into this, not into nothing.
            parcel.writeLong(0)
            parcel.setDataPosition(0)
            val copy = parcel.readValue(loader)
            check(parcel.dataPosition() == end) { "The value's class has changed" }
            return copy
        } finally {
            parcel.recycle()
        }
    }

    private companion object {
        /** The types a Bundle takes, as Compose decides it for an activity's own state. */
        fun canBeSaved(value: Any): Boolean = when {
            value is SnapshotMutableState<*> ->
                (value.policy === neverEqualPolicy<Any?>() || value.policy === structuralEqualityPolicy<Any?>() || value.policy === referentialEqualityPolicy<Any?>()) &&
                    value.value.let { it == null || canBeSaved(it) }
            // Kotlin's lambdas are Serializable, but not what they hold on to.
            value is Function<*> && value is Serializable -> false
            else -> TYPES.any { it.isInstance(value) }
        }

        val TYPES = arrayOf(
            Serializable::class.java, Parcelable::class.java, String::class.java, SparseArray::class.java,
            Binder::class.java, Size::class.java, SizeF::class.java,
        )
    }
}
