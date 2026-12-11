package dev.kotlingo.devserver.devclient

import dev.kotlingo.protocol.sha256Hex
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeBytes

/**
 * The files Kotlin Go hands to a project's Gradle: the init script and the client library. They ship
 * inside the dev server and are unpacked once per version to ~/.kotlingo, a path Gradle can be given.
 */
class Toolkit private constructor(val initScript: Path, val clientAar: Path) {

    companion object {
        private const val RESOURCES = "/dev/kotlingo/devserver/gradle/"
        private const val INIT_SCRIPT = "kotlingo-model.init.gradle"
        private const val CLIENT_AAR = "kotlingo-client.aar"

        fun unpack(): Toolkit {
            val files = listOf(INIT_SCRIPT, CLIENT_AAR).associateWith(::resource)
            val version = sha256Hex(files.values.fold(ByteArray(0)) { all, bytes -> all + bytes }).take(12)
            val folder = Path(System.getProperty("user.home"), ".kotlingo", "toolkit", version).createDirectories()
            files.forEach { (name, bytes) ->
                val target = folder.resolve(name)
                if (!target.exists()) target.writeBytes(bytes)
            }
            return Toolkit(folder.resolve(INIT_SCRIPT), folder.resolve(CLIENT_AAR))
        }

        private fun resource(name: String): ByteArray =
            Toolkit::class.java.getResourceAsStream(RESOURCES + name)?.use { it.readBytes() }
                ?: error("$name is missing from the dev server; rebuild it with gradlew :devserver:installDist")
    }
}
