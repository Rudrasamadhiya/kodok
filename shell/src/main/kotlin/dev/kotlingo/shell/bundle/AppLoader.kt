package dev.kotlingo.shell.bundle

import dalvik.system.InMemoryDexClassLoader
import dev.kotlingo.api.KotlinGoEntry
import dev.kotlingo.protocol.ENTRY_CLASS
import java.io.File
import java.net.URL
import java.lang.reflect.Modifier
import java.nio.ByteBuffer
import java.util.Enumeration

/**
 * Loads a bundle into a class loader of its own, on top of the shell's.
 *
 * The app's code and the libraries the shell does not carry share that one loader, as they share
 * an APK: libraries look the app's classes up by name (Navigation's saved back stack, serializers,
 * Room, WorkManager), which a separate parent loader could never see. A fresh loader per build drops
 * the previous version's classes with it, which is what lets the same class names load again after
 * an edit.
 *
 * Classes load from the shell first, so the app shares its Compose, lifecycle and the rest. Only in the
 * packages of libraries the app brings its own version of (Material 3 at another version) its copy wins.
 */
object AppLoader {

    /** [code] and [libraryFiles] are DEX files, in loading order; in [ownPackages] the app's classes win. */
    fun load(code: List<File>, libraryFiles: List<File>, ownPackages: List<String>): KotlinGoEntry {
        forgetOpenDataStores()
        val shell = AppLoader::class.java.classLoader!!
        val parent = if (ownPackages.isEmpty()) shell else ShellClasses(shell, ownPackages)
        val loader = InMemoryDexClassLoader((code + libraryFiles).buffers(), parent)
        return loader.loadClass(ENTRY_CLASS).getDeclaredConstructor().newInstance() as KotlinGoEntry
    }

    /**
     * DataStore is built into Kotlin Go, so the files the previous load opened stay registered, and the
     * new load's `preferencesDataStore` fails with "multiple DataStores active for the same file".
     * Android starts an app in a fresh process, with that list empty: it is emptied here the same way.
     */
    private fun forgetOpenDataStores() {
        DATA_STORE_REGISTRIES.forEach { className ->
            val owner = runCatching { Class.forName(className) }.getOrNull() ?: return@forEach
            owner.declaredFields.filter { it.name.startsWith("activeFiles") && Modifier.isStatic(it.modifiers) && MutableCollection::class.java.isAssignableFrom(it.type) }
                .forEach { field ->
                    field.isAccessible = true
                    @Suppress("UNCHECKED_CAST")
                    (field.get(null) as? MutableCollection<Any?>)?.let { files -> synchronized(files) { files.clear() } }
                }
        }
    }

    /** Where DataStore keeps its open files: a static set on each kind of storage. */
    private val DATA_STORE_REGISTRIES = listOf("androidx.datastore.core.FileStorage", "androidx.datastore.core.okio.OkioStorage")

    private fun List<File>.buffers(): Array<ByteBuffer> = map { ByteBuffer.wrap(it.readBytes()) }.toTypedArray()
}

/**
 * The shell's classes, except those in [ownPackages]: for them the app's loader, asking here first as
 * loaders do, finds none and uses its own copy.
 */
private class ShellClasses(private val shell: ClassLoader, private val ownPackages: List<String>) : ClassLoader(null) {
    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        if (ownPackages.any(name::startsWith)) throw ClassNotFoundException(name)
        return shell.loadClass(name)
    }

    // Java resources (META-INF/services, which ServiceLoader reads) are the shell's, as without this loader.
    override fun findResource(name: String): URL? = shell.getResource(name)

    override fun findResources(name: String): Enumeration<URL> = shell.getResources(name)
}
