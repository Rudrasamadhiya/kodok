package dev.kotlingo.shell.bundle

import dalvik.system.InMemoryDexClassLoader
import dev.kotlingo.api.KotlinGoEntry
import dev.kotlingo.protocol.ENTRY_CLASS
import java.io.File
import java.nio.ByteBuffer

/**
 * Loads a bundle into a class loader of its own, on top of the shell's.
 *
 * The app's code and the libraries the shell does not carry share that one loader, as they share
 * an APK: libraries look the app's classes up by name (Navigation's saved back stack, serializers,
 * Room, WorkManager), which a separate parent loader could never see. A fresh loader per build drops
 * the previous version's classes with it, which is what lets the same class names load again after
 * an edit.
 */
object AppLoader {

    /** [code] and [libraryFiles] are DEX files, in loading order. */
    fun load(code: List<File>, libraryFiles: List<File>): KotlinGoEntry {
        val loader = InMemoryDexClassLoader((code + libraryFiles).buffers(), AppLoader::class.java.classLoader)
        return loader.loadClass(ENTRY_CLASS).getDeclaredConstructor().newInstance() as KotlinGoEntry
    }

    private fun List<File>.buffers(): Array<ByteBuffer> = map { ByteBuffer.wrap(it.readBytes()) }.toTypedArray()
}
