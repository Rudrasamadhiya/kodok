package dev.kotlingo.devserver.discovery

import dev.kotlingo.protocol.sha256Hex
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeBytes

/**
 * The init scripts Kotlin Go hands to a project's Gradle. They ship inside the dev server and are
 * unpacked once per version to ~/.kotlingo, a path Gradle can be given.
 */
object Toolkit {
    /** Describes the project for `kotlingo start`. */
    fun initScript(): Path = unpack("kotlingo-model.init.gradle")

    /** Builds an installable app for `kotlingo build`. */
    fun buildScript(): Path = unpack("kotlingo-build.init.gradle")

    private fun unpack(name: String): Path {
        val bytes = Toolkit::class.java.getResourceAsStream("/dev/kotlingo/devserver/gradle/$name")?.use { it.readBytes() }
            ?: error("$name is missing from the dev server; rebuild it with gradlew :devserver:installDist")
        val folder = Path(System.getProperty("user.home"), ".kotlingo", "toolkit", sha256Hex(bytes).take(12)).createDirectories()
        val script = folder.resolve(name)
        if (!script.exists()) script.writeBytes(bytes)
        return script
    }
}
