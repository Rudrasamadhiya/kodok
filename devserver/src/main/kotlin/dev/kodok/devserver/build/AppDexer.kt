package dev.kodok.devserver.build

import dev.kodok.protocol.Diagnostic
import dev.kodok.protocol.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readBytes
import kotlin.streams.asSequence

/**
 * Converts the app's own classes to DEX in groups, each kept on disk by what its classes hold: a save converts
 * again only the groups whose classes changed, and the phone downloads only those.
 *
 * A class always lands in the same group, by its name, together with the classes nested in it, whose private
 * members D8 has to see side by side.
 */
internal class AppDexer(private val dexer: Dexer, private val folder: Path) {

    /** [inputs] says everything else the result depends on: the libraries, the Android version. */
    fun dex(classFolders: List<Path>, library: List<Path>, classpath: List<Path>, minApi: Int, inputs: String): Dexer.Result {
        val groups = classFolders.flatMap { folder -> classFiles(folder) }
            // Before Android 7, a class gets copies of its interfaces' default methods, wherever those are: all in one.
            .groupBy { if (minApi < DEFAULT_METHODS_API) 0 else group(it.name) }
            .toSortedMap()
        val files = mutableListOf<ByteArray>()
        for ((group, classes) in groups) {
            val stored = StoredDex(folder.resolve("$group"))
            val stamp = sha256Hex((listOf(inputs) + classes.map { "${it.name}:${sha256Hex(it.file.readBytes())}" }.sorted()).joinToString("\n").toByteArray())
            files += stored.read(stamp) ?: when (val result = dexer.dex(classes.map { it.file }, library, classFolders + classpath, minApi)) {
                is Dexer.Result.Failure -> return result
                is Dexer.Result.Success -> result.files.also { stored.write(it, stamp) }
            }
        }
        return if (files.isEmpty()) Dexer.Result.Failure(listOf(Diagnostic("There were no classes to convert"))) else Dexer.Result.Success(files)
    }

    private class ClassFile(val name: String, val file: Path)

    private fun classFiles(folder: Path): List<ClassFile> = Files.walk(folder).use { paths ->
        paths.asSequence().filter { it.extension == "class" }
            .map { ClassFile(folder.relativize(it).invariantSeparatorsPathString.removeSuffix(".class"), it) }.toList()
    }

    internal companion object {
        private const val GROUPS = 16
        private const val DEFAULT_METHODS_API = 24

        /** The group of the class [name], like `com/example/Home$Row`: that of `com/example/Home`. */
        fun group(name: String): Int {
            val simple = name.substringAfterLast('/')
            val outer = simple.substringBefore('$').ifEmpty { simple }
            return Math.floorMod((name.substringBeforeLast('/', "") + "/" + outer).hashCode(), GROUPS)
        }
    }
}
