package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.BuildPipeline
import dev.kotlingo.devserver.build.CompilerPlugins
import dev.kotlingo.devserver.build.Dexer
import dev.kotlingo.devserver.build.KotlinCompiler
import dev.kotlingo.devserver.build.ResourceCompiler
import dev.kotlingo.devserver.discovery.AndroidSdk
import dev.kotlingo.devserver.discovery.GradleApp
import dev.kotlingo.devserver.discovery.GradleProject
import dev.kotlingo.devserver.doctor.Doctor
import dev.kotlingo.devserver.mcp.DevServerFinder
import dev.kotlingo.devserver.mcp.McpServer
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.devserver.project.kotlingoFolder
import dev.kotlingo.devserver.release.AppBuild
import dev.kotlingo.devserver.release.BuildProfile
import dev.kotlingo.devserver.release.InstallServer
import dev.kotlingo.devserver.server.BuildTarget
import dev.kotlingo.devserver.server.DevServer
import dev.kotlingo.devserver.server.TerminalQr
import dev.kotlingo.devserver.server.activeFirewall
import dev.kotlingo.devserver.server.lanAddresses
import dev.kotlingo.devserver.setup.SdkSetup
import dev.kotlingo.protocol.DEFAULT_PORT
import dev.kotlingo.protocol.KOTLINGO_SDK
import dev.kotlingo.protocol.PORT_SEARCH
import dev.kotlingo.protocol.URL_SCHEME
import dev.kotlingo.protocol.projectUrl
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
    |Usage: kotlingo start [project folder] [--port <port>] [--dev-client] [--refresh] [--no-qr]
    |       kotlingo build <development|preview|production> [project folder] [--no-share]
    |       kotlingo mcp [--port <port>]
    |       kotlingo setup
    |       kotlingo doctor [project folder]
    |       kotlingo --version
    |
    |  start  Serves an Android Compose app to the Kotlin Go app on your phone, and updates it on every save.
    |         The project is read from its own Gradle build; nothing is installed on the phone.
    |         With --dev-client it serves the app's development build instead (see kotlingo build development).
    |         What Gradle said is reused while no build file changes; --refresh asks Gradle again.
    |         --no-qr leaves the QR code out of the banner.
    |  build  Builds an installable app with the project's own Gradle, into .kotlingo/dist:
    |           development  your app plus Kotlin Go's dev client, for native code, Hilt and Firebase
    |           preview      the release APK, shared on your Wi-Fi with a QR code (unless --no-share)
    |           production   the release App Bundle (AAB) for Google Play
    |  mcp    An MCP server on stdio for AI agents (Claude Code, Cursor, Antigravity): they see and drive
    |         the app running in Kotlin Go. It talks to the `kotlingo start` of the folder it runs in.
    |  doctor Checks the computer and the project without building it: what is in the way of running it in
    |         the Kotlin Go app or as a development build, and how to fix it, like expo doctor.
    |  setup  Installs the Android SDK parts Kotlin Go needs; start and build run it by themselves the first
    |         time. With no SDK on this computer, one is installed into ~/.kotlingo/android-sdk.
""".trimMargin()

fun main(args: Array<String>) {
    Console.useUnicode()
    if (args.isEmpty() || args.first() in setOf("help", "--help", "-h")) {
        println(USAGE)
        return
    }
    if (args.first() in setOf("version", "--version", "-v")) {
        println("kotlingo ${kotlingoVersion() ?: "(development build)"}")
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
            Command.Doctor -> if (!Doctor(folder, runtimeFile(), kotlingoVersion()).run()) exitProcess(1)
        }
    } catch (e: IllegalArgumentException) {
        fail(e.message ?: "Invalid project")
    } catch (e: AccessDeniedException) {
        fail(cannotWrite(e.file, folder))
    }
}

/**
 * Most often a project an AI agent or a `sudo` command ran in: what they made belongs to root, and the
 * user's own kotlingo and Gradle cannot write there.
 */
private fun cannotWrite(file: String, folder: Path): String =
    if (System.getProperty("os.name").startsWith("Windows")) "Cannot write $file: another program may have it open, or it is read-only."
    else "Cannot write $file: it belongs to another user, most often because kotlingo, Gradle or an AI agent ran with sudo.\n" +
        "Make the project yours again, then run this again:\n  sudo chown -R ${System.getProperty("user.name")} \"$folder\""

/**
 * Checked before the SDK: in a folder with no project, the SDK is not what is wrong, and installing
 * one would not help.
 */
private fun requireProject(folder: Path, command: String, here: Boolean) {
    if (folder.resolve(Project.FILE_NAME).exists()) return
    generateSequence(folder) { it.parent }.firstOrNull { dir -> GRADLE_SETTINGS.any { dir.resolve(it).exists() } }
        ?: fail("No Android project ${if (here) "here" else "in $folder"}. Run kotlingo $command in the folder with settings.gradle.kts, or pass the folder.")
}

private val GRADLE_SETTINGS = listOf("settings.gradle.kts", "settings.gradle")

private const val HELP_HINT = "Run kotlingo --help for all commands."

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
            "\n  Install it on the phone, then run kotlingo start --dev-client in the project.\n" +
                "  The app opens on Kotlin Go's dev launcher: pick the dev server there.",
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
            require(!devClient) { "--dev-client needs a Gradle project; ${Project.FILE_NAME} projects run in the Kotlin Go app" }
            Project.load(folder)
        }
        BuildTarget(project, pipeline(project, runtime))
    } catch (e: IllegalArgumentException) {
        fail(e.message.orEmpty())
    }

    printBanner(primary.project, port, options.qr)
    // A Gradle project in the Kotlin Go app can also feed its development build: made from the phone,
    // and served by this same dev server the first time it connects, with no restart.
    val devBuilds = installFolder().resolve("devclient").takeIf { gradleProject && !devClient }
    val forDevelopmentBuild = devBuilds?.let {
        {
            val project = discover(folder, runtime, devClient = true, refresh = false)
            BuildTarget(project, pipeline(project, runtime))
        }
    }
    DevServer(primary, runtime, port, devBuilds, forDevelopmentBuild).run()
}

/** How [project] is built; throws IllegalArgumentException when it needs what Kotlin Go lacks. */
private fun pipeline(project: Project, runtime: RuntimeManifest): BuildPipeline {
    val plugins = CompilerPlugins.locate()
    val pluginJars = project.kotlinPlugins.map { name ->
        requireNotNull(plugins.forName(name)) { "The project uses the Kotlin $name compiler plugin, which Kotlin Go does not have" }
    }
    return BuildPipeline(project, runtime, pluginJars, ResourceCompiler(runtime, project.workDir.resolve("res")), KotlinCompiler(), Dexer())
}

/** The manifest of what the Kotlin Go app carries: Gradle's run task names one, an installed dev server has its own. */
private fun runtimeFile(): Path {
    val file = System.getProperty("kotlingo.runtimeManifest")?.let(::Path) ?: installFolder().resolve("runtime.json")
    if (!file.exists()) fail("No runtime manifest at $file. Install the dev server with gradlew :devserver:installDist")
    return file
}

/**
 * Makes sure the Android SDK has what Kotlin Go builds with, and returns its folder. Installs what is
 * missing, all of it when the computer has no SDK. [explicit] is `kotlingo setup` itself, which says
 * so when there is nothing to do; start and build install only in a terminal, where the user can
 * answer sdkmanager's licence questions.
 */
private fun setup(folder: Path, explicit: Boolean): Path {
    val sdk = AndroidSdk.findOrNull(folder)?.root
    val manifest = RuntimeManifest.load(runtimeFile(), sdk ?: AndroidSdk.kotlingoSdk)
    val missing = if (sdk == null) manifest.sdkPackages else manifest.missingSdkPackages()
    if (missing.isEmpty()) {
        if (explicit) Console.success("The Android SDK in $sdk has everything Kotlin Go needs")
        return sdk!!
    }
    if (!explicit && System.console() == null) {
        fail("The Android SDK lacks ${missing.joinToString()}. Run kotlingo setup in a terminal to install it")
    }
    if (sdk == null) Console.info("No Android SDK on this computer: installing the parts Kotlin Go needs (once)")
    val target = sdk ?: AndroidSdk.kotlingoSdk
    if (!SdkSetup(target, missing).run()) exitProcess(1)
    return target
}

/** Asks the project's Gradle what it is made of, and says what Kotlin Go will do with its libraries. */
/** The project as Gradle describes it; throws IllegalArgumentException when Kotlin Go can't run it. */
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
    Console.success("Read ${description.modules.size} modules ($how)$which · first screen from ${app.launcher.source.fileName}")
    if (devClient) Console.raw("  For the app's development build: its own libraries and resources are in the installed APK")
    else Console.raw("  ${app.libraries.summary()}")
    return app.project
}

/** Dev servers take these ports, and `kotlingo mcp` and the phones look for them there. */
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
) {
    companion object {
        fun parse(args: Array<String>): Options {
            val word = args.first()
            val command = Command.entries.firstOrNull { it.name.equals(word, ignoreCase = true) }
                ?: throw IllegalArgumentException(unknownCommand(word))
            var rest = args.drop(1)
            val profile = if (command == Command.Build) {
                BuildProfile.of(rest.firstOrNull().orEmpty())
                    ?: throw IllegalArgumentException("kotlingo build needs a profile: development, preview or production")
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
            val iterator = rest.iterator()
            while (iterator.hasNext()) {
                when (val arg = iterator.next()) {
                    "--port" -> port = iterator.takeIf { it.hasNext() }?.next()?.toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: throw IllegalArgumentException("--port needs a number between 1 and 65535")
                    "--dev-client" -> {
                        require(command == Command.Start) { "--dev-client goes with kotlingo start" }
                        devClient = true
                    }
                    "--refresh" -> {
                        require(command == Command.Start) { "--refresh goes with kotlingo start" }
                        refresh = true
                    }
                    "--no-qr" -> {
                        require(command == Command.Start) { "--no-qr goes with kotlingo start" }
                        qr = false
                    }
                    "--no-share" -> {
                        require(command == Command.Build) { "--no-share goes with kotlingo build" }
                        share = false
                    }
                    else -> {
                        require(command != Command.Mcp && command != Command.Setup && folder == null && !arg.startsWith("--")) { "Unexpected argument: $arg" }
                        folder = arg
                    }
                }
            }
            return Options(command, folder, port, devClient, profile, share, refresh, qr)
        }
    }
}

private fun printBanner(project: Project, port: Int, qr: Boolean) {
    val addresses = lanAddresses()
    Console.raw(
        buildString {
            appendLine()
            appendLine("  Kotlin Go · ${project.name} · SDK $KOTLINGO_SDK")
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
                    appendLine("  Kotlin Go runs it too, from the links below. Type s and Enter to save the version")
                    appendLine("  the development build runs, for when the PC is off.")
                } else {
                    appendLine("  Scan the code with the Kotlin Go app (or the phone's camera), or pick ${project.name}")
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

/** Whether a development build of [project] was made, by `kotlingo build development` or from the phone. */
private fun hasDevelopmentBuild(project: Project): Boolean =
    kotlingoFolder(project.root).resolve("dist").toFile()
        .listFiles { file -> file.name.endsWith("-${BuildProfile.Development.id}.apk") }?.isNotEmpty() == true

/** The released version, like 0.2.1; null when run from source. */
private fun kotlingoVersion(): String? = Options::class.java.`package`?.implementationVersion

/** The installed dev server's folder: `bin`, `lib`, `plugins` and runtime.json are in it. */
internal fun installFolder(): Path =
    Console::class.java.protectionDomain.codeSource.location.toURI().toPath().parent.parent

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(2)
}
