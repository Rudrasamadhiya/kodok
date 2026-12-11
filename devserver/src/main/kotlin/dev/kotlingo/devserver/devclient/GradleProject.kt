package dev.kotlingo.devserver.devclient

import dev.kotlingo.devserver.Console
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.time.Duration
import kotlin.time.measureTimedValue

/**
 * A Gradle project, built with its own wrapper and Kotlin Go's init script. Gradle is the source of
 * truth: modules, source folders, classpaths and the app's id all come from it.
 */
class GradleProject private constructor(val root: Path, private val toolkit: Toolkit, val sdk: AndroidSdk) {

    sealed interface Result {
        class Success(val modules: List<ModuleModel>, val time: Duration) : Result {
            val app: ModuleModel get() = modules.single { it.isApplication }
        }
        class Failure(val output: String) : Result
    }

    /** Builds the dev client APK listening on [port] and describes every Android module. */
    fun buildDevClient(port: Int): Result {
        val wrapper = root.resolve(if (isWindows) "gradlew.bat" else "gradlew")
        val command = listOf(
            wrapper.toString(),
            "--quiet",
            "--console=plain",
            "-I", toolkit.initScript.toString(),
            "-Pkotlingo.client=${toolkit.clientAar}",
            "-Pkotlingo.port=$port",
            "kotlingoDevClient",
            "kotlingoModel",
        )
        val (result, time) = measureTimedValue {
            val process = ProcessBuilder(command)
                .directory(root.toFile())
                .redirectErrorStream(true)
                .apply { environment().putAll(sdk.gradleEnvironment) }
                .start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor() to output
        }
        val (exitCode, output) = result
        if (exitCode != 0) return Result.Failure(output.trim())

        val models = output.lineSequence()
            .filter { it.startsWith(MODEL_MARKER) }
            .map { ModuleModel.load(Path(it.removePrefix(MODEL_MARKER).trim())) }
            .toList()
        val apps = models.count { it.isApplication }
        if (apps != 1) {
            return Result.Failure(
                if (apps == 0) "No Android app module (com.android.application) in this project"
                else "Several app modules: ${models.filter { it.isApplication }.joinToString { it.path }}. Run kotlingo start inside the one to use",
            )
        }
        return Result.Success(models, time)
    }

    companion object {
        private const val MODEL_MARKER = "KOTLINGO_MODEL "
        private val isWindows = System.getProperty("os.name").startsWith("Windows")

        /** The Gradle project that [folder] is in: the nearest folder upwards with a settings file and a wrapper. */
        fun find(folder: Path, toolkit: Toolkit, sdkFor: (Path) -> AndroidSdk): GradleProject {
            var current: Path? = folder.absolute().normalize()
            while (current != null) {
                val hasSettings = listOf("settings.gradle.kts", "settings.gradle").any { current!!.resolve(it).exists() }
                if (hasSettings) {
                    require(current.resolve("gradlew").exists()) { "$current has no Gradle wrapper (gradlew); Kotlin Go builds with the project's own Gradle" }
                    return GradleProject(current, toolkit, sdkFor(current))
                }
                current = current.parent
            }
            throw IllegalArgumentException("$folder is not inside a Gradle project (no settings.gradle.kts above it)")
        }
    }
}

/** Prints Gradle's output when a build failed, trimmed to the part worth reading. */
fun reportGradleFailure(output: String) {
    val lines = output.lines()
    val start = lines.indexOfFirst { it.startsWith("FAILURE") || it.startsWith("e: ") }.takeIf { it >= 0 } ?: (lines.size - 40).coerceAtLeast(0)
    Console.raw(lines.drop(start).takeWhile { !it.startsWith("* Try:") }.joinToString("\n") { "    $it" })
}
