package dev.kotlingo.devserver.doctor

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.discovery.AndroidSdk
import dev.kotlingo.devserver.discovery.BuildConfigSource
import dev.kotlingo.devserver.discovery.GradleApp
import dev.kotlingo.devserver.discovery.GradleProject
import dev.kotlingo.devserver.discovery.ModuleModel
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.devserver.server.activeFirewall
import dev.kotlingo.devserver.server.lanAddresses
import dev.kotlingo.protocol.DEFAULT_PORT
import dev.kotlingo.protocol.PORT_SEARCH
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.streams.asSequence

/**
 * `kotlingo doctor`: checks a project the way `expo doctor` does, without building it, and says what
 * stands in the way of running it: in the Kotlin Go app, or as a development build.
 */
class Doctor(private val folder: Path, private val runtimeFile: Path, private val version: String?) {

    /** Note is worth knowing but rarely in the way, so it is not counted. */
    private enum class Verdict(val mark: String, val asciiMark: String) { Ok("✓", "ok"), Note("·", "-"), Warning("!", "!!"), Problem("✗", "XX") }

    private class Finding(val section: String, val verdict: Verdict, val text: String, val fix: String? = null)

    private var section = "This computer"

    private val findings = mutableListOf<Finding>()

    /** Checks everything, prints the findings, and returns whether nothing is in the way. */
    fun run(): Boolean {
        Console.raw("\n  Kotlin Go doctor · $folder")
        checkVersion()
        checkJava()
        val sdk = checkSdk()
        checkPhones(sdk)
        checkNetwork()
        val app = if (folder.resolve(Project.FILE_NAME).exists()) null else checkProject(sdk)
        findings.groupBy { it.section }.forEach { (title, items) ->
            Console.raw("\n  $title")
            items.forEach(::print)
        }
        val problems = findings.count { it.verdict == Verdict.Problem }
        val warnings = findings.count { it.verdict == Verdict.Warning }
        Console.raw("\n  " + listOfNotNull(
            if (problems == 0 && warnings == 0) "No problems found." else null,
            plural(problems, "problem").takeIf { problems > 0 },
            plural(warnings, "warning").takeIf { warnings > 0 },
        ).joinToString(", "))
        app?.let { Console.raw("  ${it.howToRun}\n") }
        return problems == 0
    }

    /** The newest release, read from GitHub; an older kotlingo is the most common reason a build fails. */
    private fun checkVersion() {
        val installed = version ?: return add(Verdict.Ok, "kotlingo (development build from source)")
        val latest = runCatching {
            val response = HttpClient.newBuilder().connectTimeout(TIMEOUT).build().send(
                HttpRequest.newBuilder(URI(LATEST_RELEASE)).timeout(TIMEOUT).header("Accept", "application/vnd.github+json").build(),
                HttpResponse.BodyHandlers.ofString(),
            )
            Json.parseToJsonElement(response.body()).jsonObject["tag_name"]!!.jsonPrimitive.content.removePrefix("v")
        }.getOrNull()
        when {
            latest == null -> add(Verdict.Ok, "kotlingo $installed (could not ask GitHub for a newer one)")
            newer(latest, installed) -> add(
                Verdict.Problem,
                "kotlingo $installed is installed; $latest is out, with fixes for apps that fail on older ones",
                "Update: " + if (WINDOWS) "irm $DOWNLOADS/install.ps1 | iex" else "curl -fsSL $DOWNLOADS/install.sh | sh",
            )
            else -> add(Verdict.Ok, "kotlingo $installed, the newest")
        }
    }

    /** The Java kotlingo runs on, which also compiles the app. */
    private fun checkJava() {
        add(Verdict.Ok, "Java ${Runtime.version().feature()} in ${System.getProperty("java.home")}")
    }

    /** Phones adb sees over USB. None is fine: the phone can connect over Wi-Fi instead. */
    private fun checkPhones(sdk: Path?) {
        val adb = sdk?.resolve("platform-tools")?.resolve(if (WINDOWS) "adb.exe" else "adb")?.takeIf { it.exists() }
            ?: return add(Verdict.Note, "No adb, so no phone over USB; Wi-Fi works without it", "Run kotlingo setup to install it")
        val output = runCatching {
            val process = ProcessBuilder(adb.toString(), "devices", "-l").redirectErrorStream(true).start()
            if (!process.waitFor(TIMEOUT.seconds * 3, TimeUnit.SECONDS)) {
                process.destroy()
                null
            } else {
                process.inputStream.bufferedReader().readText()
            }
        }.getOrNull() ?: return add(Verdict.Note, "adb did not answer, so phones over USB were not checked")
        val lines = output.lines().drop(1).filter { it.isNotBlank() && !it.startsWith("*") }
        val ready = lines.filter { it.split(Regex("\\s+")).getOrNull(1) == "device" }
        val waiting = lines.size - ready.size
        when {
            ready.isNotEmpty() -> add(Verdict.Ok, "Over USB: " + ready.joinToString { line ->
                Regex("model:(\\S+)").find(line)?.groupValues?.get(1)?.replace('_', ' ') ?: line.substringBefore(' ')
            })
            waiting > 0 -> add(Verdict.Warning, "A phone is plugged in but not ready for adb", "Unlock it and allow USB debugging on its screen")
            else -> add(Verdict.Note, "No phone over USB; the phone can connect over Wi-Fi instead")
        }
    }

    /** The address the phone reaches this computer on, and the port kotlingo start takes first. */
    private fun checkNetwork() {
        val address = lanAddresses().firstOrNull()
        if (address == null) {
            add(Verdict.Warning, "No Wi-Fi or Ethernet address: the phone can only connect over USB", "Join the phone's Wi-Fi network, or plug the phone in")
        } else {
            add(Verdict.Ok, "The phone reaches this computer at ${address.ip} (${address.adapter}), on the same Wi-Fi")
            activeFirewall(DEFAULT_PORT until DEFAULT_PORT + PORT_SEARCH)?.let {
                add(Verdict.Warning, "${it.name} is on: it turns the phone away over Wi-Fi (USB still works)", it.allow)
            }
        }
        val free = runCatching { ServerSocket(DEFAULT_PORT).close() }.isSuccess
        if (free) add(Verdict.Ok, "Port $DEFAULT_PORT is free for kotlingo start")
        else add(Verdict.Note, "Port $DEFAULT_PORT is taken; kotlingo start takes the next free one, up to ${DEFAULT_PORT + PORT_SEARCH - 1}")
    }

    private fun checkSdk(): Path? {
        val sdk = AndroidSdk.findOrNull(folder)?.root
            ?: return null.also { add(Verdict.Problem, "No Android SDK on this computer", "Run kotlingo setup: it installs the parts Kotlin Go needs") }
        val missing = RuntimeManifest.load(runtimeFile, sdk).missingSdkPackages()
        if (missing.isEmpty()) add(Verdict.Ok, "Android SDK in $sdk")
        else add(Verdict.Problem, "The Android SDK lacks ${missing.joinToString()}", "Run kotlingo setup")
        return sdk
    }

    /** What the Kotlin Go app and a development build each need from the project. */
    private fun checkProject(sdk: Path?): Outcome? {
        section = "Project"
        val gradle = runCatching { GradleProject.find(folder) }.getOrElse {
            add(Verdict.Problem, it.message.orEmpty())
            return null
        }
        if (sdk == null) return null
        Console.progress("Reading the project with Gradle…")
        val description = gradle.describe()
        Console.progress(null)
        if (description is GradleProject.Result.Failure) {
            add(Verdict.Problem, "Gradle could not read the project", description.message.trim())
            return null
        }
        val modules = (description as GradleProject.Result.Success).modules
        val runtime = RuntimeManifest.load(runtimeFile, sdk)
        val gradleApp = runCatching { GradleApp.of(gradle.root, folder, modules, runtime) }.getOrElse {
            add(Verdict.Problem, it.message.orEmpty())
            return null
        }
        val app = modules.first { it.path == gradleApp.module }
        section = "${app.projectName} (${app.path})"
        add(Verdict.Ok, "Kotlin ${app.kotlinVersion ?: "?"} · compileSdk ${app.compileSdk ?: "?"} · minSdk ${app.minSdk}")

        section = "In the Kotlin Go app"
        val blockers = mutableListOf<String>()
        val libraries = gradleApp.libraries
        libraries.limits.forEach { (what, why) ->
            blockers += what
            add(Verdict.Problem, "$what $why", "Run it as a development build (below)")
        }
        val javaFiles = javaSources(modules)
        val generated = javaFiles.count { file -> modules.any { file.startsWith(it.buildPath) } }
        if (javaFiles.isNotEmpty()) {
            blockers += if (generated == javaFiles.size) "generated Java" else "Java code"
            val what = when {
                generated == javaFiles.size -> "$generated generated Java files (BuildConfig, annotation processors)"
                generated > 0 -> "${javaFiles.size - generated} Java files and $generated generated ones (BuildConfig, annotation processors)"
                else -> "${javaFiles.size} Java files"
            }
            add(Verdict.Problem, "$what: the Kotlin Go app compiles Kotlin only", "Run it as a development build (below)")
        }
        if (libraries.withComponents.isNotEmpty()) {
            add(Verdict.Note, "${plural(libraries.withComponents.size, "library", "libraries")} declare services or receivers only a development build starts")
        }
        if (libraries.olderInShell.isNotEmpty()) {
            val names = libraries.olderInShell.keys.take(3).joinToString { it.substringAfter(':') }
            add(Verdict.Note, "${plural(libraries.olderInShell.size, "library", "libraries")} newer than Kotlin Go's, which the app runs with: $names")
        }
        if (blockers.isEmpty()) add(Verdict.Ok, "Runs in the Kotlin Go app: ${libraries.builtIn.size} libraries built in, ${libraries.sent.size} sent to the phone")

        section = "As a development build"
        val kotlinOk = app.kotlinVersion?.let { !newer(MIN_KOTLIN, it) }
        val sdkOk = app.compileSdk?.let { it >= MIN_COMPILE_SDK }
        when {
            kotlinOk == false -> add(Verdict.Problem, "A development build needs Kotlin $MIN_KOTLIN or newer; the app is on ${app.kotlinVersion}", "Update the Kotlin Gradle plugin in libs.versions.toml or build.gradle.kts")
            sdkOk == false -> add(Verdict.Problem, "A development build needs compileSdk $MIN_COMPILE_SDK or newer; the app has ${app.compileSdk}", "Raise compileSdk in the app's build.gradle.kts")
            else -> add(Verdict.Ok, "Can be a development build (Kotlin $MIN_KOTLIN+, compileSdk $MIN_COMPILE_SDK+)")
        }
        return Outcome(blockers, devBuildOk = kotlinOk != false && sdkOk != false)
    }

    private class Outcome(val blockers: List<String>, val devBuildOk: Boolean) {
        val howToRun: String
            get() = when {
                blockers.isEmpty() -> "Run it: kotlingo start"
                devBuildOk -> "Because of ${blockers.joinToString(" and ")}, run it as a development build:\n" +
                    "    kotlingo build development   (once; install the APK on the phone)\n" +
                    "    kotlingo start --dev-client"
                else -> "Fix the problems above, then run kotlingo doctor again."
            }
    }

    /** Java files the app's modules would compile: written ones and generated ones (BuildConfig, kapt). */
    private fun javaSources(modules: List<ModuleModel>): List<Path> = modules.flatMap { it.sourcePaths }.distinct()
        .filter { Files.isDirectory(it) }
        .flatMap { root -> Files.walk(root).use { paths -> paths.asSequence().filter { it.extension == "java" }.toList() } }
        .filterNot { it.name == "R.java" }
        // Kotlin Go writes BuildConfig again in Kotlin.
        .filterNot { it in BuildConfigSource.find(listOf(it.parent)) }

    private fun add(verdict: Verdict, text: String, fix: String? = null) {
        findings += Finding(section, verdict, text, fix)
    }

    private fun print(finding: Finding) {
        val mark = if (Console.unicode) finding.verdict.mark else finding.verdict.asciiMark
        Console.raw("    $mark ${finding.text}")
        finding.fix?.lines()?.forEach { Console.raw("        → $it") }
    }

    private fun plural(count: Int, one: String, many: String = one + "s") = "$count " + if (count == 1) one else many

    companion object {
        private const val LATEST_RELEASE = "https://api.github.com/repos/Rudrasamadhiya/kotlin-go/releases/latest"
        private const val DOWNLOADS = "https://github.com/Rudrasamadhiya/kotlin-go/releases/latest/download"
        private val WINDOWS = System.getProperty("os.name").startsWith("Windows")
        private val TIMEOUT: Duration = Duration.ofSeconds(3)

        /** The dev client's libraries carry Kotlin 2.2 metadata, which Kotlin 2.1 reads (see client/build.gradle.kts). */
        private const val MIN_KOTLIN = "2.1"
        private const val MIN_COMPILE_SDK = 34

        /** Why an app on Kotlin [kotlinVersion] can't be a development build; null when it can, or the version is unknown. */
        internal fun devBuildBlocker(kotlinVersion: String?): String? =
            kotlinVersion?.takeIf { newer(MIN_KOTLIN, it) }
                ?.let { "A development build needs Kotlin $MIN_KOTLIN or newer; this app is on $it. Update the Kotlin Gradle plugin first." }

        /** Whether version [a] is newer than [b], comparing their numbers: 0.2.10 is newer than 0.2.9. */
        internal fun newer(a: String, b: String): Boolean {
            val left = a.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val right = b.split('.', '-').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(left.size, right.size)) {
                val difference = left.getOrElse(i) { 0 } - right.getOrElse(i) { 0 }
                if (difference != 0) return difference > 0
            }
            return false
        }
    }
}
