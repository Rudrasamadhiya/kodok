package dev.kotlingo.devserver.discovery

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.installFolder
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.time.Duration
import kotlin.time.measureTimedValue

/**
 * A Gradle project, described by its own wrapper with Kotlin Go's init script. Gradle is the source
 * of truth: modules, source folders, resources and libraries all come from it.
 */
class GradleProject private constructor(val root: Path, private val sdk: AndroidSdk) {

    sealed interface Result {
        /** [cached]: Gradle was not asked, since no build file changed since it last was. */
        class Success(val modules: List<ModuleModel>, val time: Duration, val cached: Boolean = false) : Result {
            val app: ModuleModel get() = modules.single { it.isApplication }
        }
        class Failure(val message: String) : Result
    }

    /**
     * Runs the project's code generators and describes every Android module. Builds no APK. With
     * [devClient], also compiles the app's resources, whose R class a development build's code needs.
     * Reuses the last answer while the build files are unchanged, unless [refresh].
     */
    fun describe(devClient: Boolean = false, refresh: Boolean = false): Result {
        val cache = GradleModelCache(root, Toolkit.initScript(), devClient)
        if (!refresh) {
            val (cached, time) = measureTimedValue { cache.read() }
            if (cached != null) return Result.Success(cached, time, cached = true)
        }
        val wrapper = root.resolve(if (isWindows) "gradlew.bat" else "gradlew")
        val command = listOf(
            wrapper.toString(),
            "--quiet",
            "--console=plain",
            // The model task reads the project at execution time, which the configuration cache forbids.
            "--no-configuration-cache",
            // Code generators (KSP, kapt) come from Gradle's build cache when their inputs are unchanged.
            "--build-cache",
            "--parallel",
            "-I", Toolkit.initScript().toString(),
            "kotlingoModel",
        ) + if (devClient) listOf("-Pkotlingo.devClient=true") else emptyList()
        val (result, time) = measureTimedValue {
            val process = ProcessBuilder(command)
                .directory(root.toFile())
                .redirectErrorStream(true)
                .apply { environment().putAll(sdk.gradleEnvironment + javaEnvironment) }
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
            1 -> Result.Success(models, time).also { cache.write(models) }
            0 -> Result.Failure("No Android app module (com.android.application) in ${root}")
            else -> Result.Failure("Several app modules (${apps.joinToString { it.path }}); Kotlin Go runs projects with one")
        }
    }

    /** What `kotlingo build` got from Gradle: the folder the app's outputs are in, and its application id. */
    class Built(val outputs: Path, val applicationId: String, val notes: List<String>)

    /**
     * Builds the app for [profile] (development, preview or production) with the build init script,
     * showing Gradle's progress as it goes. Null when the build failed; Gradle has said why.
     */
    fun build(profile: String, properties: Map<String, String>): Built? {
        val wrapper = root.resolve(if (isWindows) "gradlew.bat" else "gradlew")
        val command = listOf(wrapper.toString(), "--console=plain", "-I", Toolkit.buildScript().toString(), "-Pkotlingo.profile=$profile") +
            properties.map { (key, value) -> "-P$key=$value" } + "kotlingoBuild"
        val process = ProcessBuilder(command)
            .directory(root.toFile())
            .redirectErrorStream(true)
            .apply { environment().putAll(sdk.gradleEnvironment + javaEnvironment) }
            .start()
        val markers = mutableMapOf<String, String>()
        val notes = mutableListOf<String>()
        // Task names show progress; errors and Gradle's "What went wrong" part say why a build failed.
        var failing = false
        process.inputStream.bufferedReader().forEachLine { line ->
            when {
                line.startsWith("KOTLINGO_NOTE ") -> notes += line.removePrefix("KOTLINGO_NOTE ")
                line.startsWith("KOTLINGO_") -> markers[line.substringBefore(' ')] = line.substringAfter(' ').trim()
                line.startsWith("* Try:") -> failing = false
                line.startsWith("FAILURE") || line.startsWith("* What went wrong") -> {
                    failing = true
                    Console.raw("    $line")
                }
                failing || line.startsWith("> Task") || line.startsWith("e: ") || line.startsWith("BUILD") -> Console.raw("    $line")
            }
        }
        if (process.waitFor() != 0) return null
        val outputs = markers["KOTLINGO_OUTPUT"] ?: return null
        return Built(Path(outputs), markers["KOTLINGO_APPLICATION_ID"].orEmpty(), notes)
    }

    companion object {
        private const val MODEL_MARKER = "KOTLINGO_MODEL "
        private val isWindows = System.getProperty("os.name").startsWith("Windows")

        /**
         * Points the project's Gradle at the JDK installed with kotlingo (runtime/), unless the user
         * chose one with JAVA_HOME. Then nobody needs to install Java to use Kotlin Go.
         */
        private val javaEnvironment: Map<String, String> by lazy {
            val bundled = installFolder().resolve("runtime").takeIf { it.resolve("bin").isDirectory() }
            if (System.getenv("JAVA_HOME") != null || bundled == null) emptyMap() else mapOf("JAVA_HOME" to bundled.toString())
        }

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
