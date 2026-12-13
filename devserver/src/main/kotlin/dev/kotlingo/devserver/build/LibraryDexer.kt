package dev.kotlingo.devserver.build

import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.protocol.Diagnostic
import dev.kotlingo.protocol.PartKind
import dev.kotlingo.protocol.sha256Hex
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes

/**
 * Converts the libraries the shell lacks into DEX files for the phone. They change only when the
 * project's dependencies do, so the result is kept on disk by the jars it came from: converting
 * happens once, and the phone downloads the same parts once.
 */
class LibraryDexer(private val runtime: RuntimeManifest, private val dexer: Dexer, private val cacheDir: Path) {

    sealed interface Result {
        class Success(val parts: List<Part>) : Result
        class Failure(val errors: List<Diagnostic>) : Result
    }

    private var cached: Pair<String, List<Part>>? = null

    /** DEX parts for [jars]; none when there are no jars. The shell's libraries that [replaced] says are left out. */
    @OptIn(ExperimentalPathApi::class)
    fun parts(jars: List<Path>, replaced: (String) -> Boolean): Result {
        if (jars.isEmpty()) return Result.Success(emptyList())
        val key = sha256Hex(jars.joinToString("\n") { "$it ${it.fileSize()}" }.toByteArray()).take(16)
        cached?.let { (cachedKey, parts) -> if (cachedKey == key) return Result.Success(parts) }

        val folder = cacheDir.resolve(key)
        val stored = folder.takeIf { it.exists() }?.listDirectoryEntries("*.dex")?.sortedBy { it.name.removeSuffix(".dex").toInt() }
        val files = if (!stored.isNullOrEmpty()) stored.map { it.readBytes() } else {
            when (val result = dexer.dex(jars, runtime.bootClasspathFiles, runtime.libraryFiles(replaced), runtime.minSdk)) {
                is Dexer.Result.Failure -> return Result.Failure(result.errors)
                is Dexer.Result.Success -> {
                    if (cacheDir.exists()) cacheDir.deleteRecursively() // only the current set is worth keeping
                    folder.createDirectories()
                    result.files.forEachIndexed { index, bytes -> folder.resolve("$index.dex").writeBytes(bytes) }
                    result.files
                }
            }
        }
        val parts = files.map { Part(PartKind.Library, it) }
        cached = key to parts
        return Result.Success(parts)
    }
}
