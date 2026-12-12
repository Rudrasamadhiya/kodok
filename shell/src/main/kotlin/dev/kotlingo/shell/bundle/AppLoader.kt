package dev.kotlingo.shell.bundle

import dalvik.system.InMemoryDexClassLoader
import dev.kotlingo.api.KotlinGoEntry
import dev.kotlingo.protocol.ENTRY_CLASS
import java.io.File
import java.nio.ByteBuffer

/**
 * Loads a bundle into class loaders of its own.
 *
 * Libraries the shell does not carry get a loader whose parent is the shell's, kept while the
 * same libraries are in use: they change only when the project's dependencies do. The app's own
 * code gets a fresh loader on top for every build, so the previous version's classes are dropped
 * with it, which is what lets the same class names be loaded again after an edit.
 */
object AppLoader {

    private var libraries: Pair<List<String>, ClassLoader>? = null

    /** [code] and [libraryFiles] are DEX files, in loading order. */
    fun load(code: List<File>, libraryFiles: List<File>): KotlinGoEntry {
        val loader = InMemoryDexClassLoader(code.buffers(), librariesLoader(libraryFiles))
        return loader.loadClass(ENTRY_CLASS).getDeclaredConstructor().newInstance() as KotlinGoEntry
    }

    @Synchronized
    private fun librariesLoader(files: List<File>): ClassLoader {
        val shell = AppLoader::class.java.classLoader!!
        if (files.isEmpty()) return shell
        val key = files.map { it.name }
        libraries?.let { (loadedKey, loader) -> if (loadedKey == key) return loader }
        return InMemoryDexClassLoader(files.buffers(), shell).also { libraries = key to it }
    }

    private fun List<File>.buffers(): Array<ByteBuffer> = map { ByteBuffer.wrap(it.readBytes()) }.toTypedArray()
}
