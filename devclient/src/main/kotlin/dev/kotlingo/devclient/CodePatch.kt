package dev.kotlingo.devclient

import android.content.Context
import android.os.Build
import dalvik.system.BaseDexClassLoader
import java.io.File

/**
 * The app's code as the dev server built it, kept on the phone and loaded ahead of the code installed
 * with the APK. Two copies: the newest build, run while connected, and the version the developer saved,
 * run without the PC. Every class the app loads afterwards comes from it, so Hilt, Firebase and
 * the app's own Application keep working: only classes loaded before it (the Application class
 * itself) stay as installed.
 */
internal class CodePatch(private val context: Context) {

    enum class Copy(val folderName: String) { Newest("code"), Saved("saved") }

    private fun folder(copy: Copy) = File(context.filesDir, "kotlingo-devclient/${copy.folderName}")

    /** [copy] loaded ahead of the installed code; its build id, or null when the installed code runs. */
    fun load(copy: Copy): String? {
        val folder = folder(copy)
        val build = build(copy) ?: return null
        val dexFiles = folder.listFiles { file -> file.extension == "dex" }?.sortedBy { it.name }.orEmpty()
        if (dexFiles.isEmpty()) return null
        prepend(context.classLoader as BaseDexClassLoader, dexFiles)
        return build
    }

    /** [copy]'s build id; null when there is none, or the APK was reinstalled since (its code is newer). */
    fun build(copy: Copy): String? {
        val stamp = File(folder(copy), "build")
        val (build, installedAt) = stamp.takeIf { it.exists() }?.readLines()?.takeIf { it.size == 2 } ?: return null
        if (installedAt.toLongOrNull() != installedAt()) {
            clear(copy)
            return null
        }
        return build
    }

    /** When [copy] was made; null when there is none. */
    fun madeAt(copy: Copy): Long? = File(folder(copy), "build").takeIf { build(copy) != null }?.lastModified()

    /** Keeps [build]'s DEX files as the newest build, for the next start of the app. */
    fun save(build: String, dexFiles: List<File>) = write(Copy.Newest, build, dexFiles)

    /** Keeps the newest build as the saved version too; false when there is none yet. */
    fun keepNewest(): Boolean {
        val build = build(Copy.Newest) ?: return false
        val dexFiles = folder(Copy.Newest).listFiles { file -> file.extension == "dex" }?.sortedBy { it.name }.orEmpty()
        write(Copy.Saved, build, dexFiles)
        return true
    }

    private fun write(copy: Copy, build: String, dexFiles: List<File>) {
        val folder = folder(copy)
        val next = File(folder.parentFile, "${copy.folderName}-next").apply { deleteRecursively(); mkdirs() }
        dexFiles.forEachIndexed { index, file ->
            // Android 14 refuses to load code from files the app can still write.
            file.copyTo(File(next, "classes%03d.dex".format(index))).setReadOnly()
        }
        File(next, "build").writeText("$build\n${installedAt()}")
        folder.deleteRecursively()
        next.renameTo(folder)
    }

    fun clear(copy: Copy) {
        folder(copy).deleteRecursively()
    }

    private fun installedAt(): Long = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime

    /**
     * Puts [dexFiles] first in the class loader's list of code, the way Android Studio's Apply Changes
     * and Tinker do. The list is not public API; development builds are the only place this runs.
     */
    private fun prepend(loader: BaseDexClassLoader, dexFiles: List<File>) {
        val pathList = field(BaseDexClassLoader::class.java, "pathList").get(loader)!!
        val elements = field(pathList.javaClass, "dexElements")
        val before = elements.get(pathList) as Array<*>
        pathList.javaClass.getDeclaredMethod("addDexPath", String::class.java, File::class.java)
            .apply { isAccessible = true }
            .invoke(pathList, dexFiles.joinToString(File.pathSeparator) { it.path }, if (Build.VERSION.SDK_INT < 26) context.codeCacheDir else null)
        val after = elements.get(pathList) as Array<*>
        val added = after.copyOfRange(before.size, after.size)
        val reordered = java.lang.reflect.Array.newInstance(after.javaClass.componentType!!, after.size) as Array<Any?>
        added.copyInto(reordered, 0)
        before.copyInto(reordered, added.size)
        elements.set(pathList, reordered)
    }

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }
}
