package dev.kotlingo.devserver.build

import dev.kotlingo.devserver.project.ProjectResources
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.protocol.APP_RESOURCE_PACKAGE_ID
import dev.kotlingo.protocol.Diagnostic
import dev.kotlingo.protocol.sha256Hex
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import javax.tools.DiagnosticCollector
import javax.tools.JavaFileObject
import javax.tools.ToolProvider
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.streams.asSequence

/**
 * Builds a project's `res/` folders into what the phone loads next to the code:
 * a resource table in its own package ([APP_RESOURCE_PACKAGE_ID]) and the matching R classes.
 *
 * Resources change far less often than code, so the last result is kept and reused
 * until a resource file is added, removed or edited.
 */
class ResourceCompiler(private val runtime: RuntimeManifest, private val workDir: Path) {

    sealed interface Result {
        /**
         * [table] is APK-format: resources.arsc plus the files it points to. [rClasses] holds the compiled
         * R classes; [rSignature] changes whenever a resource id does, which code that inlined ids must follow.
         */
        class Success(val table: ByteArray, val rClasses: Path, val rSignature: String) : Result
        data class Failure(val errors: List<Diagnostic>) : Result
    }

    private var cached: Pair<String, Result.Success>? = null

    fun build(resources: ProjectResources, displayPath: (Path) -> String): Result {
        val fingerprint = fingerprint(resources)
        cached?.let { (lastFingerprint, result) -> if (lastFingerprint == fingerprint) return result }
        return compile(resources, displayPath).also { result ->
            cached = (result as? Result.Success)?.let { fingerprint to it }
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun compile(resources: ProjectResources, displayPath: (Path) -> String): Result {
        val output = workDir.resolve("link")
        if (output.exists()) output.deleteRecursively()
        val rJava = output.resolve("r-java").createDirectories()
        val rClasses = output.resolve("r-classes").createDirectories()

        // Each folder compiles on its own, and again only when its files change: libraries' folders never do.
        // The first is the base, the rest overlay it in order.
        val compiled = resources.roots.map { root ->
            compileFolder(root) ?: return failure(aapt2Output, displayPath)
        }

        val manifest = output.resolve("AndroidManifest.xml")
        manifest.writeText(
            """<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="${resources.namespace}" />""",
        )
        val table = output.resolve("resources.apk")
        val link = buildList {
            addAll(listOf("link", "-o", table.toString(), "-I", runtime.androidJar.toString()))
            addAll(listOf("--manifest", manifest.toString(), "--java", rJava.toString()))
            addAll(listOf("--package-id", "0x%x".format(APP_RESOURCE_PACKAGE_ID)))
            addAll(listOf("--min-sdk-version", runtime.minSdk.toString()))
            // Fonts and raw files are opened in place, which needs them stored uncompressed.
            // The download is gzipped anyway, so nothing is lost on the wire.
            add("--no-compress")
            add("--auto-add-overlay")
            if (resources.extraPackages.isNotEmpty()) addAll(listOf("--extra-packages", resources.extraPackages.joinToString(":")))
            add(compiled.first().toString())
            compiled.drop(1).forEach { addAll(listOf("-R", it.toString())) }
            // A later assets folder's file replaces an earlier one's, so the app's own go last.
            resources.assets.forEach { addAll(listOf("-A", it.toString())) }
        }
        if (!aapt2(*link.toTypedArray())) return failure(aapt2Output, displayPath)

        compileR(rJava, rClasses)?.let { return Result.Failure(it) }
        val rSignature = sha256Hex(
            Files.walk(rJava).use { paths -> paths.asSequence().filter { it.extension == "java" }.sorted().map { it.readBytes() }.toList() }
                .fold(ByteArray(0)) { all, bytes -> all + bytes },
        )
        return Result.Success(table.readBytes(), rClasses, rSignature)
    }

    /** aapt2's output from the last failed run. */
    private var aapt2Output = ""

    /** [root] compiled into a zip, reused while its files stay the same; null when aapt2 failed. */
    private fun compileFolder(root: Path): Path? {
        val name = sha256Hex(root.toString().toByteArray()).take(16)
        val zip = workDir.resolve("compiled").createDirectories().resolve("$name.zip")
        val stamp = workDir.resolve("compiled").resolve("$name.stamp")
        val fingerprint = folderFingerprint(root)
        if (zip.exists() && stamp.exists() && stamp.readText() == fingerprint) return zip
        if (!aapt2("compile", "--dir", root.toString(), "-o", zip.toString())) return null
        stamp.writeText(fingerprint)
        return zip
    }

    /** Runs aapt2; false when it fails, with its output in [aapt2Output]. */
    private fun aapt2(vararg arguments: String): Boolean {
        val process = ProcessBuilder(listOf(runtime.aapt2File.toString()) + arguments)
            .redirectErrorStream(true)
            .start()
        aapt2Output = process.inputStream.bufferedReader().readText()
        return process.waitFor() == 0
    }

    private fun compileR(sources: Path, output: Path): List<Diagnostic>? {
        val javac = ToolProvider.getSystemJavaCompiler()
            ?: return listOf(Diagnostic("The dev server runs on a Java runtime without a compiler; start it with a JDK"))
        val files = Files.walk(sources).use { paths -> paths.asSequence().filter { it.extension == "java" }.map(Path::toFile).toList() }
        val diagnostics = DiagnosticCollector<JavaFileObject>()
        javac.getStandardFileManager(diagnostics, Locale.ROOT, Charsets.UTF_8).use { fileManager ->
            val units = fileManager.getJavaFileObjectsFromFiles(files)
            // R classes are plain int constants: no platform API needed, any Java target works.
            val options = listOf("--release", "8", "-d", output.toString(), "-nowarn")
            if (javac.getTask(null, fileManager, diagnostics, options, null, units).call()) return null
        }
        return diagnostics.diagnostics.map { Diagnostic("R class: ${it.getMessage(Locale.ROOT)}") }
    }

    private fun failure(output: String, displayPath: (Path) -> String) = Result.Failure(parseAapt2Errors(output, displayPath))

    /** Every file in the resource folders, with its size and age: any change means linking again. */
    private fun fingerprint(resources: ProjectResources): String =
        (listOf(resources.namespace, resources.extraPackages.joinToString(":")) + (resources.roots + resources.assets).map { "$it\n${folderFingerprint(it)}" })
            .joinToString("\n")

    private fun folderFingerprint(root: Path): String = buildString {
        Files.walk(root).use { paths ->
            paths.asSequence().filter { it.isRegularFile() }.sorted().forEach { file ->
                append(root.relativize(file)).append(' ').append(file.fileSize())
                    .append(' ').append(file.getLastModifiedTime().toMillis()).append('\n')
            }
        }
    }
}

private val AAPT2_ERROR = Regex("""^(.+?)(?::(\d+))?: error: (.+)$""")

/** aapt2 reports `path:line: error: message`; anything it says otherwise is kept as one diagnostic. */
internal fun parseAapt2Errors(output: String, displayPath: (Path) -> String): List<Diagnostic> {
    val errors = output.lineSequence().mapNotNull { line ->
        AAPT2_ERROR.find(line.trim())?.let { match ->
            val (file, lineNumber, message) = match.destructured
            Diagnostic(message, displayPath(Path(file)), lineNumber.toIntOrNull())
        }
    }.toList()
    return errors.ifEmpty { listOf(Diagnostic("aapt2 failed: ${output.trim().ifEmpty { "no output" }}")) }
}
