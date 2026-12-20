package dev.kodok.devserver.build

import dev.kodok.protocol.Diagnostic
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.parseCommandLineArguments
import org.jetbrains.kotlin.config.LanguageVersion
import org.jetbrains.kotlin.cli.common.environment.setIdeaIoUseFallback
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services
import java.io.File
import java.nio.file.Path
import kotlin.io.path.Path

/**
 * Kotlin compiler running inside the dev server process.
 *
 * Staying in one long-lived JVM is what makes rebuilds fast: after the first build the
 * compiler's classes are loaded and JIT-compiled, and its environment is kept alive.
 */
class KotlinCompiler {

    /**
     * What a compilation sees and how it is set up. [classpath] is the whole world: Android's
     * platform jars included, no host JDK, no bundled standard library.
     */
    data class Options(
        val classpath: List<Path>,
        val moduleName: String,
        val jvmTarget: String,
        val plugins: List<Path>,
        /** Compiled classes whose `internal` declarations the sources may use: the rest of their own module. */
        val friendPaths: List<Path> = emptyList(),
        val optIn: List<String> = emptyList(),
        /** Further command-line flags, as the project's Gradle build passes them. */
        val extraArguments: List<String> = emptyList(),
        /** The Kotlin version the code is written for, `2.1.10`: its language rules apply. */
        val kotlinVersion: String? = null,
        /**
         * For Kotlin Multiplatform code, the Kotlin sources in layers: an `expect` declaration is in an
         * earlier layer than its `actual`. Empty for any other code.
         */
        val layers: List<List<Path>> = emptyList(),
        /** For [LiveCode]: Compose keeps a group around each remembered value, so edited code finds its values again. */
        val liveEdits: Boolean = false,
    )

    init {
        setIdeaIoUseFallback()
        // Reuse the compiler's application environment between builds instead of rebuilding it each time.
        System.setProperty("kotlin.environment.keepalive", "true")
    }

    /**
     * `2.1` for `2.1.10`: the rules of the version the code was written for, or the oldest this compiler
     * still has when that one is older. Null when it is this compiler's own, or unknown.
     */
    private fun supportedLanguage(version: String): String? {
        val wanted = LanguageVersion.fromVersionString(version.split('.').take(2).joinToString(".")) ?: return null
        val oldest = LanguageVersion.entries.first { !it.isUnsupported }
        return maxOf(wanted, oldest).takeIf { it < LanguageVersion.LATEST_STABLE }?.versionString
    }

    sealed interface Result {
        data class Success(val warnings: Int) : Result
        data class Failure(val errors: List<Diagnostic>) : Result
    }

    /**
     * Compiles [sources] into class files under [outputDir]. [displayPath] turns a source path into
     * what the developer should see in errors.
     */
    fun compile(sources: List<Path>, outputDir: Path, options: Options, displayPath: (Path) -> String): Result {
        val arguments = K2JVMCompilerArguments()
        if (options.extraArguments.isNotEmpty()) {
            parseCommandLineArguments(options.extraArguments, arguments)
            arguments.errors?.let { problems ->
                val unknown = problems.unknownArgs
                if (unknown.isNotEmpty()) return Result.Failure(listOf(Diagnostic("Unsupported compiler flags: ${unknown.joinToString()}")))
            }
        }
        arguments.apply {
            freeArgs = sources.map { it.toString() }
            destination = outputDir.toString()
            classpath = options.classpath.joinToString(File.pathSeparator)
            noJdk = true
            noStdlib = true
            noReflect = true
            jvmTarget = options.jvmTarget
            moduleName = options.moduleName
            pluginClasspaths = options.plugins.map { it.toString() }.toTypedArray()
            if (options.liveEdits && options.plugins.any { "compose" in it.fileName.toString() }) {
                pluginOptions = arrayOf(*pluginOptions.orEmpty(), "plugin:androidx.compose.compiler.plugins.kotlin:featureFlag=-OptimizeNonSkippingGroups")
            }
            if (options.friendPaths.isNotEmpty()) friendPaths = options.friendPaths.map { it.toString() }.toTypedArray()
            if (options.optIn.isNotEmpty()) optIn = (optIn.orEmpty().toList() + options.optIn).toTypedArray()
            if (options.layers.isNotEmpty()) {
                val names = options.layers.indices.map { "layer$it" }
                multiPlatform = true
                fragments = names.toTypedArray()
                fragmentSources = options.layers.flatMapIndexed { i, files -> files.map { "${names[i]}:$it" } }.toTypedArray()
                fragmentRefines = names.zipWithNext { earlier, later -> "$later:$earlier" }.toTypedArray()
            }
            // Kotlin turns warnings into errors from one version to the next: code compiles by the rules of
            // the version it was written for, as long as this compiler still has them.
            if (languageVersion == null) languageVersion = options.kotlinVersion?.let(::supportedLanguage)
        }
        val collector = Collector(displayPath)
        K2JVMCompiler().exec(collector, Services.EMPTY, arguments)
        return if (collector.errors.isEmpty()) Result.Success(collector.warnings) else Result.Failure(collector.errors)
    }

    private class Collector(private val displayPath: (Path) -> String) : MessageCollector {
        val errors = mutableListOf<Diagnostic>()
        var warnings = 0
            private set

        override fun report(severity: CompilerMessageSeverity, message: String, location: CompilerMessageSourceLocation?) {
            when {
                severity.isError -> errors += Diagnostic(
                    message = message,
                    file = location?.path?.let { displayPath(Path(it)) },
                    line = location?.line?.takeIf { it > 0 },
                    column = location?.column?.takeIf { it > 0 },
                )
                severity.isWarning -> warnings++
            }
        }

        override fun hasErrors(): Boolean = errors.isNotEmpty()

        override fun clear() {
            errors.clear()
            warnings = 0
        }
    }
}
