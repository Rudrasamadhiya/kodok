package dev.kotlingo.shell.bundle

import dalvik.system.InMemoryDexClassLoader
import dev.kotlingo.api.KotlinGoEntry
import dev.kotlingo.protocol.ENTRY_CLASS
import java.nio.ByteBuffer

/**
 * Loads a bundle into a class loader of its own.
 *
 * The shell's class loader is the parent, so loaded code shares the shell's Compose, AndroidX and
 * Kotlin classes. Every bundle gets a fresh loader: the previous version's classes are dropped
 * with it, which is what lets the same class names be loaded again after an edit.
 */
object AppLoader {
    fun load(dex: ByteArray): KotlinGoEntry {
        val loader = InMemoryDexClassLoader(ByteBuffer.wrap(dex), AppLoader::class.java.classLoader)
        return loader.loadClass(ENTRY_CLASS).getDeclaredConstructor().newInstance() as KotlinGoEntry
    }
}
