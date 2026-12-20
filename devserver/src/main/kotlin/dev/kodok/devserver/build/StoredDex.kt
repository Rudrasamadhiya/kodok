package dev.kodok.devserver.build

import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/**
 * DEX files on disk, with a stamp of what they were made from, so that the same classes are not
 * converted again, also after a restart. The stamp is written last: a half-written folder never matches.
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
