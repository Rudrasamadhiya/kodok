package dev.kodok.devserver.discovery

import dev.kodok.protocol.sha256Hex
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeBytes

/**
 * The init scripts Kodok hands to a project's Gradle. They ship inside the dev server and are
 * unpacked once per version to ~/.kodok, a path Gradle can be given.
 */
object Toolkit {
    /** Describes the project for `kodok start`. */
    fun initScript(): Path = unpack("kodok-model.init.gradle")

    /** Builds an installable app for `kodok build`. */
    fun buildScript(): Path = unpack("kodok-build.init.gradle")

    private fun unpack(name: String): Path {
        val bytes = Toolkit::class.java.getResourceAsStream("/dev/kodok/devserver/gradle/$name")?.use { it.readBytes() }
            ?: error("$name is missing from the dev server; rebuild it with gradlew :devserver:installDist")
        val folder = Path(System.getProperty("user.home"), ".kodok", "toolkit", sha256Hex(bytes).take(12)).createDirectories()
        val script = folder.resolve(name)
        if (!script.exists()) script.writeBytes(bytes)
        return script
    }
}
