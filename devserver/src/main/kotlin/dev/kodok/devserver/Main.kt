package dev.kodok.devserver

import dev.kodok.devserver.build.BuildPipeline
import dev.kodok.devserver.build.CompilerPlugins
import dev.kodok.devserver.build.Dexer
import dev.kodok.devserver.build.KotlinCompiler
import dev.kodok.devserver.build.ResourceCompiler
import dev.kodok.devserver.discovery.AndroidSdk
import dev.kodok.devserver.discovery.GradleApp
import dev.kodok.devserver.discovery.GradleProject
import dev.kodok.devserver.doctor.Doctor
import dev.kodok.devserver.mcp.DevServerFinder
import dev.kodok.devserver.mcp.McpServer
import dev.kodok.devserver.project.Project
import dev.kodok.devserver.project.RuntimeManifest
import dev.kodok.devserver.project.kodokFolder
import dev.kodok.devserver.release.AppBuild
import dev.kodok.devserver.release.BuildProfile
import dev.kodok.devserver.release.InstallServer
import dev.kodok.devserver.server.BuildTarget
import dev.kodok.devserver.server.DevServer
import dev.kodok.devserver.server.TerminalQr
import dev.kodok.devserver.server.activeFirewall
import dev.kodok.devserver.server.lanAddresses
import dev.kodok.devserver.setup.SdkSetup
import dev.kodok.protocol.DEFAULT_PORT
import dev.kodok.protocol.KODOK_SDK
import dev.kodok.protocol.PORT_SEARCH
import dev.kodok.protocol.URL_SCHEME
import dev.kodok.protocol.projectUrl
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.AccessDeniedException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.toPath
import kotlin.system.exitProcess

private val USAGE = """
    |Usage: kodok start [project folder] [--port <port>] [--dev-client] [--refresh] [--full-reload] [--no-qr]
    |       kodok build <development|preview|production> [project folder] [--no-share]
    |       kodok mcp [--port <port>]
    |       kodok setup
    |       kodok doctor [project folder]
    |       kodok --version
    |
    |  start  Serves an Android Compose app to the Kodok app on your phone, and updates it on every save.
    |         The project is read from its own Gradle build; nothing is installed on the phone.
    |         With --dev-client it serves the app's development build instead (see kodok build development).
    |         What Gradle said is reused while no build file changes; --refresh asks Gradle again.
    |         Edits go into the running app; --full-reload starts the app again on every save.
    |         --no-qr leaves the QR code out of the banner.
    |  build  Builds an installable app with the project's own Gradle, into .kodok/dist:
    |           development  your app plus Kodok's dev client, for native code, Hilt and Firebase
    |           preview      the release APK, shared on your Wi-Fi with a QR code (unless --no-share)
    |           production   the release App Bundle (AAB) for Google Play
    |  mcp    An MCP server on stdio for AI agents (Claude Code, Cursor, Antigravity): they see and drive
    |         the app running in Kodok. It talks to the `kodok start` of the folder it runs in.
    |  doctor Checks the computer and the project without building it: what is in the way of running it in
    |         the Kodok app or as a development build, and how to fix it, like expo doctor.
    |  setup  Installs the Android SDK parts Kodok needs; start and build run it by themselves the first
    |         time. With no SDK on this computer, one is installed into ~/.kodok/android-sdk.
""".trimMargin()

fun main(args: Array<String>) {
    Console.useUnicode()
    if (args.isEmpty() || args.first() in setOf("help", "--help", "-h")) {
        println(USAGE)
        return
    }
    if (args.first() in setOf("version", "--version", "-v")) {
        println("kodok ${kodokVersion() ?: "(development build)"}")
        return
    }
    val options = try {
        Options.parse(args)
    } catch (e: IllegalArgumentException) {
        fail(e.message.orEmpty().let { if (HELP_HINT in it) it else "$it\n$HELP_HINT" })
    }
    val folder = Path(options.folder ?: ".").absolute().normalize()
    try {
        if (options.command == Command.Start || options.command == Command.Build) {
            requireProject(folder, options.command.name.lowercase(), here = options.folder == null)
        }
        when (options.command) {
            Command.Mcp -> McpServer(DevServerFinder(Path(".").absolute(), options.port)).run()
            Command.Start -> start(folder, choosePort(options.port), options)
            Command.Build -> build(folder, options.profile!!, options.share, options.port)
            Command.Setup -> setup(folder, explicit = true)
            Command.Doctor -> if (!Doctor(folder, runtimeFile(), kodokVersion()).run()) exitProcess(1)
        }
    } catch (e: IllegalArgumentException) {
        fail(e.message ?: "Invalid project")
    } catch (e: AccessDeniedException) {
        fail(cannotWrite(e.file, folder))
    }
}

/**
 * Most often a project an AI agent or a `sudo` command ran in: what they made belongs to root, and the
 * user's own kodok and Gradle cannot write there.
 */
private fun cannotWrite(file: String, folder: Path): String =
    if (System.getProperty("os.name").startsWith("Windows")) "Cannot write $file: another program may have it open, or it is read-only."
    else "Cannot write $file: it belongs to another user, most often because kodok, Gradle or an AI agent ran with sudo.\n" +
        "Make the project yours again, then run this again:\n  sudo chown -R ${System.getProperty("user.name")} \"$folder\""

/**
 * Checked before the SDK: in a folder with no project, the SDK is not what is wrong, and installing
 * one would not help.
 */
private fun requireProject(folder: Path, command: String, here: Boolean) {
    if (folder.resolve(Project.FILE_NAME).exists()) return
    generateSequence(folder) { it.parent }.firstOrNull { dir -> GRADLE_SETTINGS.any { dir.resolve(it).exists() } }
        ?: fail("No Android project ${if (here) "here" else "in $folder"}. Run kodok $command in the folder with settings.gradle.kts, or pass the folder.")
}

private val GRADLE_SETTINGS = listOf("settings.gradle.kts", "settings.gradle")

private const val HELP_HINT = "Run kodok --help for all commands."

/** What a mistyped [word] was meant to be, as in "strat" for start, or null when nothing is close. */
internal fun unknownCommand(word: String): String {
    val known = Command.entries.map { it.name.lowercase() } + listOf("help", "version")
    val meant = known.map { it to distance(word.lowercase(), it) }.filter { it.second <= 2 }.minByOrNull { it.second }?.first
    return "Unknown command \"$word\"." + (meant?.let { " Did you mean $it?" } ?: "") + " $HELP_HINT"
}

/** Edits (insert, delete, replace, swap two neighbours) that turn [a] into [b]. */
private fun distance(a: String, b: String): Int {
    val d = Array(a.length + 1) { i -> IntArray(b.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
    for (i in 1..a.length) for (j in 1..b.length) {
        val cost = if (a[i - 1] == b[j - 1]) 0 else 1
        d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
        if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
    }
    return d[a.length][b.length]
}

private fun build(folder: Path, profile: BuildProfile, share: Boolean, port: Int?) {
    setup(folder, explicit = false)
    val gradle = GradleProject.find(folder)
    val built = AppBuild(gradle, installFolder().resolve("devclient")).run(profile) ?: exitProcess(1)
    when {
        profile == BuildProfile.Development -> Console.raw(
            "\n  Install it on the phone, then run kodok start --dev-client in the project.\n" +
                "  The app opens on Kodok's dev launcher: pick the dev server there.",
        )
        profile == BuildProfile.Production -> Console.raw("\n  Upload ${built.fileName} in Google Play Console, under Test and release.")
    }
    if (built.toString().endsWith(".apk") && share) InstallServer(built, gradle.root.fileName.toString(), choosePort(port, SHARE_PORTS)).run()
}

private fun start(folder: Path, port: Int, options: Options) {
    val devClient = options.devClient
    val runtime = RuntimeManifest.load(runtimeFile(), setup(folder, explicit = false))

    val gradleProject = !folder.resolve(Project.FILE_NAME).exists()
    val primary = try {
        val project = if (gradleProject) discover(folder, runtime, devClient, options.refresh) else {
            require(!devClient) { "--dev-client needs a Gradle project; ${Project.FILE_NAME} projects run in the Kodok app" }
            Project.load(folder)
        }
        BuildTarget(project, pipeline(project, runtime, liveEdits = !options.fullReload && project.devClient == null))
    } catch (e: IllegalArgumentException) {
        fail(e.message.orEmpty())
    }

    printBanner(primary.project, port, options.qr)
    // A Gradle project in the Kodok app can also feed its development build: made from the phone,
    // and served by this same dev server the first time it connects, with no restart.
    val devBuilds = installFolder().resolve("devclient").takeIf { gradleProject && !devClient }
    val forDevelopmentBuild = devBuilds?.let {
        {
            val project = discover(folder, runtime, devClient = true, refresh = false)
            BuildTarget(project, pipeline(project, runtime, liveEdits = false))
        }
    }
    DevServer(primary, runtime, port, devBuilds, forDevelopmentBuild).run()
}

/** How [project] is built; throws IllegalArgumentException when it needs what Kodok lacks. */
private fun pipeline(project: Project, runtime: RuntimeManifest, liveEdits: Boolean): BuildPipeline {
    val plugins = CompilerPlugins.locate()
    val pluginJars = project.kotlinPlugins.map { name ->
        requireNotNull(plugins.forName(name)) { "The project uses the Kotlin $name compiler plugin, which Kodok does not have" }
    }
    return BuildPipeline(project, runtime, pluginJars, ResourceCompiler(runtime, project.workDir.resolve("res")), KotlinCompiler(), Dexer(), liveEdits = liveEdits)
}

/** The manifest of what the Kodok app carries: Gradle's run task names one, an installed dev server has its own. */
private fun runtimeFile(): Path {
    val file = System.getProperty("kodok.runtimeManifest")?.let(::Path) ?: installFolder().resolve("runtime.json")
    if (!file.exists()) fail("No runtime manifest at $file. Install the dev server with gradlew :devserver:installDist")
    return file
}

/**
 * Makes sure the Android SDK has what Kodok builds with, and returns its folder. Installs what is
 * missing, all of it when the computer has no SDK. [explicit] is `kodok setup` itself, which says
 * so when there is nothing to do; start and build install only in a terminal, where the user can
 * answer sdkmanager's licence questions.
 */
private fun setup(folder: Path, explicit: Boolean): Path {
    val sdk = AndroidSdk.findOrNull(folder)?.root
    val manifest = RuntimeManifest.load(runtimeFile(), sdk ?: AndroidSdk.kodokSdk)
    val missing = if (sdk == null) manifest.sdkPackages else manifest.missingSdkPackages()
    if (missing.isEmpty()) {
        if (explicit) Console.success("The Android SDK in $sdk has everything Kodok needs")
        return sdk!!
    }
    if (!explicit && System.console() == null) {
        fail("The Android SDK lacks ${missing.joinToString()}. Run kodok setup in a terminal to install it")
    }
    if (sdk == null) Console.info("No Android SDK on this computer: installing the parts Kodok needs (once)")
    val target = sdk ?: AndroidSdk.kodokSdk
    if (!SdkSetup(target, missing).run()) exitProcess(1)
    return target
}

/** Asks the project's Gradle what it is made of, and says what Kodok will do with its libraries. */
/** The project as Gradle describes it; throws IllegalArgumentException when Kodok can't run it. */
private fun discover(folder: Path, runtime: RuntimeManifest, devClient: Boolean, refresh: Boolean): Project {
    val gradle = GradleProject.find(folder)
    Console.progress("Reading the project with Gradle (${gradle.root})…")
    val description = when (val result = gradle.describe(devClient, refresh)) {
        is GradleProject.Result.Failure -> {
            Console.progress(null)
            throw IllegalArgumentException(result.message)
        }
        is GradleProject.Result.Success -> result
    }
    Console.progress(null)
    val app = GradleApp.of(gradle.root, folder, description.modules, runtime, devClient)
    val how = if (description.cached) "build files unchanged, Gradle not needed" else "with Gradle in ${shortTime(description.time)}"
    val others = description.modules.filter { it.isApplication && it.path != app.module }.map { it.path }
    val which = if (others.isEmpty()) "" else " · runs ${app.module}, not ${others.joinToString()}"
    Console.success("Read ${description.modules.size} modules ($how)$which · first screen from ${app.launcher?.source?.fileName ?: "the app's own activities"}")
    if (devClient) Console.raw("  For the app's development build: its own libraries and resources are in the installed APK")
    else Console.raw("  ${app.libraries.summary()}")
    return app.project
}

/** Dev servers take these ports, and `kodok mcp` and the phones look for them there. */
private val DEV_PORTS = DEFAULT_PORT until DEFAULT_PORT + PORT_SEARCH

/** A shared APK is served past them: a phone looking for a dev server must never reach it instead. */
private val SHARE_PORTS = DEV_PORTS.last + 1..DEV_PORTS.last + PORT_SEARCH

/**
 * Checks the port before the slow Gradle read. A port named with --port must be free; otherwise, like
 * `expo start`, the first free port of [ports] is used, since another dev server often holds the first.
 */
private fun choosePort(requested: Int?, ports: IntRange = DEV_PORTS): Int {
    if (requested != null) {
        if (!isFree(requested)) fail("Port $requested is in use by another program. Choose another with --port")
        return requested
    }
    val port = ports.firstOrNull(::isFree)
        ?: fail("Ports ${ports.first} to ${ports.last} are all in use. Choose one with --port")
    if (port != ports.first) Console.info("Port ${ports.first} is in use, so this is served on $port")
    return port
}

private fun isFree(port: Int): Boolean =
    try {
        ServerSocket().use { it.bind(InetSocketAddress("0.0.0.0", port)); true }
    } catch (e: IOException) {
        false
    }

private enum class Command { Start, Build, Mcp, Setup, Doctor }

private data class Options(
    val command: Command,
    val folder: String?,
    val port: Int?,
    val devClient: Boolean = false,
    val profile: BuildProfile? = null,
    val share: Boolean = true,
    val refresh: Boolean = false,
    val qr: Boolean = true,
    val fullReload: Boolean = false,
) {
    companion object {
        fun parse(args: Array<String>): Options {
            val word = args.first()
            val command = Command.entries.firstOrNull { it.name.equals(word, ignoreCase = true) }
                ?: throw IllegalArgumentException(unknownCommand(word))
            var rest = args.drop(1)
            val profile = if (command == Command.Build) {
                BuildProfile.of(rest.firstOrNull().orEmpty())
                    ?: throw IllegalArgumentException("kodok build needs a profile: development, preview or production")
            } else {
                null
            }
            if (profile != null) rest = rest.drop(1)
            var folder: String? = null
            var port: Int? = null
            var devClient = false
            var share = true
            var refresh = false
            var qr = true
            var fullReload = false
            val iterator = rest.iterator()
            while (iterator.hasNext()) {
                when (val arg = iterator.next()) {
                    "--port" -> port = iterator.takeIf { it.hasNext() }?.next()?.toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: throw IllegalArgumentException("--port needs a number between 1 and 65535")
                    "--dev-client" -> {
                        require(command == Command.Start) { "--dev-client goes with kodok start" }
                        devClient = true
                    }
                    "--refresh" -> {
                        require(command == Command.Start) { "--refresh goes with kodok start" }
                        refresh = true
                    }
                    "--full-reload" -> {
                        require(command == Command.Start) { "--full-reload goes with kodok start" }
                        fullReload = true
                    }
                    "--no-qr" -> {
                        require(command == Command.Start) { "--no-qr goes with kodok start" }
                        qr = false
                    }
                    "--no-share" -> {
                        require(command == Command.Build) { "--no-share goes with kodok build" }
                        share = false
                    }
                    else -> {
                        require(command != Command.Mcp && command != Command.Setup && folder == null && !arg.startsWith("--")) { "Unexpected argument: $arg" }
                        folder = arg
                    }
                }
            }
            return Options(command, folder, port, devClient, profile, share, refresh, qr, fullReload)
        }
    }
}

private fun printBanner(project: Project, port: Int, qr: Boolean) {
    val addresses = lanAddresses()
    Console.raw(
        buildString {
            appendLine()
            appendLine("  Kodok · ${project.name} · SDK $KODOK_SDK")
            appendLine("  ${project.root}")
            appendLine()
            val main = addresses.firstOrNull()
            if (main == null) {
                appendLine("  No local network found: connect this PC to the phone's Wi-Fi or hotspot.")
            } else if (qr) {
                // Like expo start: once the app has a development build, the code opens that.
                val developmentLink = project.applicationId?.takeIf { hasDevelopmentBuild(project) }
                    ?.let { "$URL_SCHEME+$it://${main.ip}:$port" }
                append(TerminalQr.render(developmentLink ?: projectUrl(main.ip, port), Console.unicode))
                appendLine()
                if (developmentLink != null) {
                    appendLine("  Scan the code with the phone's camera: it opens ${project.name}'s development build.")
                    appendLine("  Kodok runs it too, from the links below. Type s and Enter to save the version")
                    appendLine("  the development build runs, for when the PC is off.")
                } else {
                    appendLine("  Scan the code with the Kodok app (or the phone's camera), or pick ${project.name}")
                    appendLine("  under \"On this network\" in the app. The phone must be on the same Wi-Fi.")
                }
                appendLine()
            }
            // Addresses in one column, so the notes after them line up.
            val rows = addresses.map { projectUrl(it.ip, port) to it.adapter } +
                (projectUrl("localhost", port) to "over USB, after: adb reverse tcp:$port tcp:$port")
            val width = rows.maxOf { it.first.length }
            rows.forEach { (url, note) -> appendLine("    ${url.padEnd(width)}   $note") }
            if (main != null) activeFirewall(DEV_PORTS)?.let {
                appendLine()
                appendLine("  ${it.name} is on and turns the phone away over Wi-Fi (USB still works). To let it in:")
                appendLine("    ${it.allow}")
            }
        },
    )
}

/** Whether a development build of [project] was made, by `kodok build development` or from the phone. */
private fun hasDevelopmentBuild(project: Project): Boolean =
    kodokFolder(project.root).resolve("dist").toFile()
        .listFiles { file -> file.name.endsWith("-${BuildProfile.Development.id}.apk") }?.isNotEmpty() == true

/** The released version, like 1.0.0; null when run from source. */
private fun kodokVersion(): String? = Options::class.java.`package`?.implementationVersion

/** The installed dev server's folder: `bin`, `lib`, `plugins` and runtime.json are in it. */
internal fun installFolder(): Path =
    Console::class.java.protectionDomain.codeSource.location.toURI().toPath().parent.parent

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(2)
}
