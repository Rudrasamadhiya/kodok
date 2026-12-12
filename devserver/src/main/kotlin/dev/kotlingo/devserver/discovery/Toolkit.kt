package dev.kotlingo.devserver.discovery

import dev.kotlingo.protocol.sha256Hex
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeBytes

/**
 * The init script Kotlin Go hands to a project's Gradle. It ships inside the dev server and is
 * unpacked once per version to ~/.kotlingo, a path Gradle can be given.
 */
object Toolkit {
    private const val INIT_SCRIPT = "kotlingo-model.init.gradle"

    fun initScript(): Path {
        val bytes = Toolkit::class.java.getResourceAsStream("/dev/kotlingo/devserver/gradle/$INIT_SCRIPT")?.use { it.readBytes() }
            ?: error("$INIT_SCRIPT is missing from the dev server; rebuild it with gradlew :devserver:installDist")
        val folder = Path(System.getProperty("user.home"), ".kotlingo", "toolkit", sha256Hex(bytes).take(12)).createDirectories()
        val script = folder.resolve(INIT_SCRIPT)
        if (!script.exists()) script.writeBytes(bytes)
        return script
    }
}
