package dev.kotlingo.devserver.build

import dev.kotlingo.protocol.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.streams.asSequence

/**
 * The app's DEX files on disk, with a stamp of what they were made from, so that starting again with
 * no code changes skips the dexer. The stamp is written last: a half-written folder never matches.
 */
internal class StoredDex(private val folder: Path) {

    private val stamp = folder.resolve("inputs.txt")

    fun read(inputs: String): List<ByteArray>? {
        if (!stamp.exists() || stamp.readText() != inputs) return null
        return folder.listDirectoryEntries("*.dex").sortedBy { it.name.removeSuffix(".dex").toInt() }.map { it.readBytes() }
    }

    @OptIn(ExperimentalPathApi::class)
    fun write(files: List<ByteArray>, inputs: String) {
        folder.deleteRecursively()
        folder.createDirectories()
        files.forEachIndexed { index, bytes -> folder.resolve("$index.dex").writeBytes(bytes) }
        stamp.writeText(inputs)
    }
}

/** A hash of a file, or of every file in a folder with its relative path. */
internal fun contentHash(path: Path): String {
    if (!path.exists()) return ""
    if (path.isRegularFile()) return sha256Hex(path.readBytes())
    return Files.walk(path).use { paths ->
        paths.asSequence().filter { it.isRegularFile() }.sorted()
            .joinToString("") { "${path.relativize(it)}:${sha256Hex(it.readBytes())};" }
    }.let { sha256Hex(it.toByteArray()) }
}
