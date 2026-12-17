package dev.kodok.devserver.build

import dev.kodok.protocol.Diagnostic
import java.io.File
import java.nio.file.Path
import java.util.Locale
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider

/**
 * The app's Java source files, compiled with the javac inside the Java running Kodok.
 *
 * Java's own classes (`java.lang`, `java.util`) come from that Java, held to [RELEASE]'s API, and
 * Android's from `android.jar` on the classpath: the same split the Android Gradle plugin makes. D8
 * then turns the class files into DEX for the phone, lambdas and records included.
 */
class JavaCompiler {

    sealed interface Result {
        data class Success(val warnings: Int) : Result
        data class Failure(val errors: List<Diagnostic>) : Result
    }

    /**
     * Compiles [sources] into [outputDir] against [classpath]: Android's platform jars, the app's
     * libraries and its Kotlin classes, which Java code may use. [displayPath] is how errors name a file.
     */
    fun compile(sources: List<Path>, outputDir: Path, classpath: List<Path>, displayPath: (Path) -> String): Result {
        if (sources.isEmpty()) return Result.Success(0)
        val javac = ToolProvider.getSystemJavaCompiler()
            ?: return Result.Failure(listOf(Diagnostic("Kodok runs on a Java runtime without a compiler, so it can't compile the app's Java files; run it with a JDK")))
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        val options = listOf(
            "--release", RELEASE,
            "-classpath", classpath.joinToString(File.pathSeparator),
            "-d", outputDir.toString(),
            "-encoding", "UTF-8",
            // Annotation processors run in Gradle's build; their output is among the sources already.
            "-proc:none",
            "-parameters",
        )
        val succeeded = javac.getStandardFileManager(diagnostics, Locale.ROOT, Charsets.UTF_8).use { fileManager ->
            val units = fileManager.getJavaFileObjectsFromFiles(sources.map(Path::toFile))
            javac.getTask(null, fileManager, diagnostics, options, null, units).call()
        }
        val errors = diagnostics.diagnostics.filter { it.kind == javax.tools.Diagnostic.Kind.ERROR }.map { found ->
            Diagnostic(
                message = found.getMessage(Locale.ROOT),
                file = found.source?.toUri()?.let { displayPath(Path.of(it)) },
                line = found.lineNumber.takeIf { it > 0 }?.toInt(),
                column = found.columnNumber.takeIf { it > 0 }?.toInt(),
            )
        }
        val warnings = diagnostics.diagnostics.count { it.kind == javax.tools.Diagnostic.Kind.WARNING || it.kind == javax.tools.Diagnostic.Kind.MANDATORY_WARNING }
        return when {
            errors.isNotEmpty() -> Result.Failure(errors)
            !succeeded -> Result.Failure(listOf(Diagnostic("javac failed without saying why")))
            else -> Result.Success(warnings)
        }
    }

    internal companion object {
        /**
         * The Java version the app's Java code is written in: 21 (records, sealed types, pattern-matching
         * switch, text blocks), which D8 turns into DEX for every Android version; 17 when Kodok runs on Java 17.
         */
        val RELEASE: String = minOf(21, Runtime.version().feature()).toString()
    }
}
