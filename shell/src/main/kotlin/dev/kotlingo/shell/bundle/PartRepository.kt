package dev.kotlingo.shell.bundle

import dev.kotlingo.protocol.BundlePart
import dev.kotlingo.protocol.sha256Hex
import dev.kotlingo.shell.net.ServerAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * Bundle parts on this phone, by hash. A part is downloaded once: a code edit leaves the
 * resources part unchanged, and going back to code that was already built (an undo, a
 * reconnect) needs no network at all.
 */
class PartRepository(private val directory: File, private val client: OkHttpClient) {

    suspend fun get(server: ServerAddress, part: BundlePart): File = withContext(Dispatchers.IO) {
        val file = File(directory, "${part.hash}.${part.kind.name.lowercase()}")
        if (file.exists()) {
            file.setLastModified(System.currentTimeMillis())
            return@withContext file
        }

        val bytes = download(server, part.hash)
        if (sha256Hex(bytes) != part.hash) throw IOException("Part ${part.hash} arrived damaged")
        store(file, bytes)
        file
    }

    private fun download(server: ServerAddress, hash: String): ByteArray {
        // OkHttp asks for gzip and unpacks it: code shrinks to about a third on the wire.
        val request = Request.Builder().url(server.partUrl(hash)).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Dev server answered ${response.code} for part $hash")
            return response.body!!.bytes()
        }
    }

    private fun store(target: File, bytes: ByteArray) {
        directory.mkdirs()
        // Two open apps can fetch the same part at once: each writes its own file, either rename wins.
        val partial = File.createTempFile(target.name, ".partial", directory)
        partial.writeBytes(bytes)
        if (!partial.renameTo(target) && !target.exists()) throw IOException("Could not save part to $target")
        partial.delete()
        directory.listFiles { file -> !file.name.endsWith(".partial") }
            ?.sortedByDescending(File::lastModified)
            ?.drop(KEEP)
            ?.forEach(File::delete)
    }

    private companion object {
        // Enough for a few projects' code, resources and library parts.
        const val KEEP = 40
    }
}
