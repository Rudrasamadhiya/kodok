package dev.kotlingo.devserver.build

import java.io.File
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import dev.kotlingo.devserver.installFolder

/**
 * The Kotlin compiler plugins the dev server carries, matched to the embedded compiler's version:
 * a project's Gradle build names the plugins it uses, Kotlin Go supplies its own copy.
 */
class CompilerPlugins(private val jars: List<Path>) {

    fun forName(name: String): Path? = PATTERNS[name]?.let { pattern -> jars.firstOrNull { pattern in it.name } }

    companion object {
        private val PATTERNS = mapOf(
            "compose" to "compose-compiler-plugin",
            "serialization" to "serialization-compiler-plugin",
            "parcelize" to "parcelize-compiler",
        )

        /**
         * From -Dkotlingo.compilerPlugins when run through Gradle, otherwise from the `plugins` folder
         * next to `lib` in an installed dev server.
         */
        fun locate(): CompilerPlugins {
            System.getProperty("kotlingo.compilerPlugins")?.let { list ->
                return CompilerPlugins(list.split(File.pathSeparator).filter { it.isNotBlank() }.map(::Path))
            }
            val folder = installFolder().resolve("plugins")
            require(folder.isDirectory()) { "No compiler plugins at $folder; install the dev server with gradlew :devserver:installDist" }
            return CompilerPlugins(folder.listDirectoryEntries("*.jar"))
        }
    }
}
