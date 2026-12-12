package dev.kotlingo.devserver.discovery

import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.time.Duration
import kotlin.time.measureTimedValue

/**
 * A Gradle project, described by its own wrapper with Kotlin Go's init script. Gradle is the source
 * of truth: modules, source folders, resources and libraries all come from it.
 */
class GradleProject private constructor(val root: Path, private val sdk: AndroidSdk) {

    sealed interface Result {
        class Success(val modules: List<ModuleModel>, val time: Duration) : Result {
            val app: ModuleModel get() = modules.single { it.isApplication }
        }
        class Failure(val message: String) : Result
    }

    /** Runs the project's code generators and describes every Android module. Builds no APK. */
    fun describe(): Result {
        val wrapper = root.resolve(if (isWindows) "gradlew.bat" else "gradlew")
        val command = listOf(
            wrapper.toString(),
            "--quiet",
            "--console=plain",
            // The model task reads the project at execution time, which the configuration cache forbids.
            "--no-configuration-cache",
            "-I", Toolkit.initScript().toString(),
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
        if (exitCode != 0) return Result.Failure("Gradle could not describe the project:\n${gradleProblem(output)}")

        val models = output.lineSequence()
            .filter { it.startsWith(MODEL_MARKER) }
            .map { ModuleModel.load(Path(it.removePrefix(MODEL_MARKER).trim())) }
            .toList()
        val apps = models.filter { it.isApplication }
        return when (apps.size) {
            1 -> Result.Success(models, time)
            0 -> Result.Failure("No Android app module (com.android.application) in ${root}")
            else -> Result.Failure("Several app modules (${apps.joinToString { it.path }}); Kotlin Go runs projects with one")
        }
    }

    companion object {
        private const val MODEL_MARKER = "KOTLINGO_MODEL "
        private val isWindows = System.getProperty("os.name").startsWith("Windows")

        /** The Gradle project that [folder] is in: the nearest folder upwards with a settings file. */
        fun find(folder: Path): GradleProject {
            var current: Path? = folder.absolute().normalize()
            while (current != null) {
                if (listOf("settings.gradle.kts", "settings.gradle").any { current!!.resolve(it).exists() }) {
                    require(current.resolve("gradlew").exists()) {
                        "$current has no Gradle wrapper (gradlew); Kotlin Go asks the project's own Gradle about it"
                    }
                    return GradleProject(current, AndroidSdk.find(current))
                }
                current = current.parent
            }
            throw IllegalArgumentException("$folder is not inside a Gradle project (no settings.gradle.kts above it)")
        }

        /** Gradle's output trimmed to the part worth reading. */
        private fun gradleProblem(output: String): String {
            val lines = output.lines()
            val start = lines.indexOfFirst { it.startsWith("FAILURE") || it.startsWith("e: ") }.takeIf { it >= 0 }
                ?: (lines.size - 40).coerceAtLeast(0)
            return lines.drop(start).takeWhile { !it.startsWith("* Try:") }.joinToString("\n") { "    $it" }.trimEnd()
        }
    }
}
