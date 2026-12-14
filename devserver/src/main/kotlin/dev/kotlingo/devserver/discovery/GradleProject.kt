package dev.kotlingo.devserver.discovery

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.installFolder
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.readLines
import kotlin.time.Duration
import kotlin.time.measureTimedValue

/**
 * A Gradle project, described by its own wrapper with Kotlin Go's init script. Gradle is the source
 * of truth: modules, source folders, resources and libraries all come from it.
 */
class GradleProject private constructor(val root: Path, private val sdk: AndroidSdk) {

    sealed interface Result {
        /** [cached]: Gradle was not asked, since no build file changed since it last was. */
        class Success(val modules: List<ModuleModel>, val time: Duration, val cached: Boolean = false) : Result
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
            // Isolated projects needs the configuration cache, so it goes too (only for this run).
            "-Dorg.gradle.isolated-projects=false",
            // Code generators (KSP, kapt) come from Gradle's build cache when their inputs are unchanged.
            "--build-cache",
            "--parallel",
            "-I", Toolkit.initScript().toString(),
            "kotlingoModel",
        ) + javaArguments + if (devClient) listOf("-Pkotlingo.devClient=true") else emptyList()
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
        if (models.none { it.isApplication }) return Result.Failure("No Android app module (com.android.application) in ${root}")
        return Result.Success(models, time).also { cache.write(models) }
    }

    /** What `kotlingo build` got from Gradle: the folder the app's outputs are in, and its application id. */
    class Built(val outputs: Path, val applicationId: String, val notes: List<String>)

    /**
     * Builds the app for [profile] (development, preview or production) with the build init script,
     * showing its steps as it goes. Null when the build failed; Gradle has said why. [started] gets the
     * Gradle process, for whoever may stop it.
     */
    fun build(profile: String, properties: Map<String, String>, started: (Process) -> Unit = {}): Built? {
        val wrapper = root.resolve(if (isWindows) "gradlew.bat" else "gradlew")
        // The build script's task reads the variant at execution time, which the configuration cache forbids.
        val command = listOf(
            wrapper.toString(), "--console=plain", "--no-configuration-cache", "-Dorg.gradle.isolated-projects=false",
            "-I", Toolkit.buildScript().toString(), "-Pkotlingo.profile=$profile",
        ) + javaArguments + properties.map { (key, value) -> "-P$key=$value" } + "kotlingoBuild"
        val process = ProcessBuilder(command)
            .directory(root.toFile())
            .redirectErrorStream(true)
            .apply { environment().putAll(sdk.gradleEnvironment + javaEnvironment) }
            .start()
            .also(started)
        val markers = mutableMapOf<String, String>()
        val notes = mutableListOf<String>()
        // Task names move the steps on; errors and Gradle's "What went wrong" part say why a build failed.
        val steps = GradleSteps()
        var failing = false
        // The app's Kotlin, when it is too old to read the dev client's libraries: said once, not per library.
        var oldKotlin: String? = null
        process.inputStream.bufferedReader().forEachLine { line ->
            when {
                "Module was compiled with an incompatible version of Kotlin" in line ->
                    oldKotlin = line.substringAfter("expected version is ", "").trimEnd('.').ifEmpty { "?" }
                line.startsWith("KOTLINGO_NOTE ") -> notes += line.removePrefix("KOTLINGO_NOTE ")
                line.startsWith("KOTLINGO_") -> markers[line.substringBefore(' ')] = line.substringAfter(' ').trim()
                line.startsWith("* Try:") -> failing = false
                line.startsWith("FAILURE") || line.startsWith("* What went wrong") -> {
                    failing = true
                    Console.raw("    $line")
                }
                line.startsWith("> Task") -> steps.task(line)
                failing || line.startsWith("e: ") -> Console.raw("    $line")
            }
        }
        val succeeded = process.waitFor() == 0
        steps.finish(succeeded)
        if (!succeeded) {
            oldKotlin?.let {
                Console.raw("    The app is on Kotlin $it; a development build needs Kotlin $MIN_KOTLIN_FOR_DEV_BUILDS or newer.")
                Console.raw("    Update the Kotlin Gradle plugin in the app's build (libs.versions.toml or build.gradle.kts).")
            }
            return null
        }
        val outputs = markers["KOTLINGO_OUTPUT"] ?: return null
        return Built(Path(outputs), markers["KOTLINGO_APPLICATION_ID"].orEmpty(), notes)
    }

    companion object {
        private const val MODEL_MARKER = "KOTLINGO_MODEL "

        /** The dev client's libraries carry Kotlin 2.2 metadata (see client/build.gradle.kts). */
        private const val MIN_KOTLIN_FOR_DEV_BUILDS = "2.1"
        private val isWindows = System.getProperty("os.name").startsWith("Windows")

        /**
         * Points the project's Gradle at the JDK installed with kotlingo (runtime/), so nobody needs to
         * install Java to use Kotlin Go. A JAVA_HOME at least as new is kept; an older one is not, since
         * projects expect the Java that Android Studio runs Gradle with, which is as new as the bundled one.
         */
        private val javaEnvironment: Map<String, String> by lazy {
            val bundled = installFolder().resolve("runtime").takeIf { it.resolve("bin").isDirectory() }
                ?: return@lazy emptyMap()
            if (userJava != null && javaVersion(userJava) >= javaVersion(bundled)) emptyMap() else mapOf("JAVA_HOME" to bundled.toString())
        }

        private val userJava: Path? = System.getenv("JAVA_HOME")?.let { Path(it) }?.takeIf { it.isDirectory() }

        /**
         * When Gradle runs on the bundled JDK instead of the user's, the user's stays known to it as a
         * toolchain, for builds that ask for that Java version (jvmToolchain(17)).
         */
        private val javaArguments: List<String> by lazy {
            if (userJava != null && "JAVA_HOME" in javaEnvironment) listOf("-Porg.gradle.java.installations.paths=$userJava") else emptyList()
        }

        /** The feature version (17, 21, ...) in a JDK's release file; 0 when it cannot be read. */
        private fun javaVersion(jdk: Path): Int = runCatching {
            jdk.resolve("release").readLines()
                .first { it.startsWith("JAVA_VERSION=") }
                .substringAfter('"').substringBefore('"').substringBefore('.').toInt()
        }.getOrDefault(0)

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
            // The wrapper could not download Gradle itself: one line says more than its stack trace.
            if ("at org.gradle.wrapper." in output) {
                val reason = Regex("""Downloading from \S+ failed: (.+)""").find(output)?.groupValues?.get(1)
                    ?: Regex("""Exception in thread "main" \S+?: (.+)""").find(output)?.groupValues?.get(1)
                    ?: "no answer"
                return "    Gradle could not download itself ($reason). Check the internet connection and try again."
            }
            val lines = output.lines()
            val start = lines.indexOfFirst { it.startsWith("FAILURE") || it.startsWith("e: ") }.takeIf { it >= 0 }
                ?: (lines.size - 40).coerceAtLeast(0)
            return lines.drop(start).takeWhile { !it.startsWith("* Try:") }.joinToString("\n") { "    $it" }.trimEnd()
        }
    }
}
