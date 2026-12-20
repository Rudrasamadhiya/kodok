package dev.kodok.shell.bundle

import androidx.compose.runtime.Recomposer
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

/**
 * Puts edits into the running app. Its objects stay; each patch brings the new code of their methods,
 * loaded on top of everything before it, and the screens run again with it.
 */
class AppPatcher(private var loader: ClassLoader) {

    /** [entry]'s `apply()` loads all of the new code before it switches anything over. On the main thread, between frames. */
    fun apply(entry: String, dex: List<ByteArray>) {
        val next = InMemoryDexClassLoader(dex.map { ByteBuffer.wrap(it) }.toTypedArray(), loader)
        next.loadClass(entry).getMethod("apply").invoke(null)
        loader = next
        runScreensAgain()
    }

    /**
     * Has every composable run again, with what it remembers. Compose has no public way to ask for that, so this
     * reaches its internals by name. If a new Compose changes them, this throws, and the whole app is loaded again.
     */
    private fun runScreensAgain() {
        for (info in Recomposer.runningRecomposers.value) {
            val recomposer = info.field("this$0").get(info)!!
            for (composition in recomposer.call("knownCompositions") as List<*>) {
                if (composition?.javaClass?.simpleName != "CompositionImpl") continue
                val composer = composition.call("getComposer")!!
                composer.field("forceRecomposeScopes").setBoolean(composer, false)
                composer.call("forceRecomposeScopes")
                recomposer.call("invalidate", composition)
            }
        }
    }

    private fun Any.field(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }

    /** Internal functions carry their module's name after a `$`. */
    private fun Any.call(name: String, vararg arguments: Any): Any? = generateSequence<Class<*>>(javaClass) { it.superclass }
        .flatMap { it.declaredMethods.asSequence() }
        .first { it.name.substringBefore('$') == name && it.parameterCount == arguments.size }
        .apply { isAccessible = true }
        .invoke(this, *arguments)
}
