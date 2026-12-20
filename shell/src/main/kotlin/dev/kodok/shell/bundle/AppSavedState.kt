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

    /**
     * The state for the next build, whose classes [loader] loads. Both builds have classes by the same names that
     * are not the same classes, so everything is written out and read back as the new build's, as Android
     * does for an app it restarts. What the new code can't read (a class it changed) is left out.
     */
    fun carryOver(loader: ClassLoader): AppSavedState {
        save()
        return AppSavedState(saved.mapNotNull { (key, values) -> copy(values, loader)?.let { key to it } }.toMap())
    }

    private fun copy(values: List<Any?>, loader: ClassLoader): List<Any?>? {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeList(values)
            parcel.setDataPosition(0)
            ArrayList<Any?>().also {
                @Suppress("DEPRECATION") // The typed replacement needs Android 13.
                parcel.readList(it, loader)
            }
        } catch (_: RuntimeException) {
            null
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
