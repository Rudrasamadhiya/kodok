package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.BuildPipeline
import dev.kotlingo.devserver.build.CompilerPlugins
import dev.kotlingo.devserver.build.Dexer
import dev.kotlingo.devserver.build.KotlinCompiler
import dev.kotlingo.devserver.build.ResourceCompiler
import dev.kotlingo.devserver.discovery.GradleApp
import dev.kotlingo.devserver.discovery.GradleProject
import dev.kotlingo.devserver.mcp.DevServerFinder
import dev.kotlingo.devserver.release.AppBuild
import dev.kotlingo.devserver.release.BuildProfile
import dev.kotlingo.devserver.release.InstallServer
import dev.kotlingo.devserver.mcp.McpServer
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.devserver.server.DevServer
import dev.kotlingo.devserver.server.TerminalQr
import dev.kotlingo.devserver.server.lanAddresses
import dev.kotlingo.protocol.DEFAULT_PORT
import dev.kotlingo.protocol.KOTLINGO_SDK
import dev.kotlingo.protocol.projectUrl
import dev.kotlingo.protocol.PORT_SEARCH
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.toPath
import kotlin.system.exitProcess

private val USAGE = """
    |Usage: kotlingo start [project folder] [--port <port>] [--dev-client]
    |       kotlingo build <development|preview|production> [project folder] [--no-share]
    |       kotlingo mcp [--port <port>]
    |
    |  start  Serves an Android Compose app to the Kotlin Go app on your phone, and updates it on every save.
    |         The project is read from its own Gradle build; nothing is installed on the phone.
    |         With --dev-client it serves the app's development build instead (see kotlingo build development).
    |  build  Builds an installable app with the project's own Gradle, into .kotlingo/dist:
    |           development  your app plus Kotlin Go's dev client, for native code, Hilt and Firebase
    |           preview      the release APK, shared on your Wi-Fi with a QR code (unless --no-share)
    |           production   the release App Bundle (AAB) for Google Play
    |  mcp    An MCP server on stdio for AI agents (Claude Code, Cursor, Antigravity): they see and drive
    |         the app running in Kotlin Go. It talks to the `kotlingo start` of the folder it runs in.
""".trimMargin()

fun main(args: Array<String>) {
    Console.useUnicode()
    val options = try {
        Options.parse(args)
    } catch (e: IllegalArgumentException) {
        fail("${e.message}\n\n$USAGE")
    }
    val folder = Path(options.folder ?: ".").absolute().normalize()
    try {
        when (options.command) {
            Command.Mcp -> McpServer(DevServerFinder(Path(".").absolute(), options.port)).run()
            Command.Start -> start(folder, choosePort(options.port), options.devClient)
            Command.Build -> build(folder, options.profile!!, options.share, options.port)
        }
    } catch (e: IllegalArgumentException) {
        fail(e.message ?: "Invalid project")
    }
}

private fun build(folder: Path, profile: BuildProfile, share: Boolean, port: Int?) {
    val gradle = GradleProject.find(folder)
    val built = AppBuild(gradle, installFolder().resolve("devclient")).run(profile) ?: exitProcess(1)
    when {
        profile == BuildProfile.Development -> Console.raw(
            "\n  Install it on the phone, then run kotlingo start --dev-client in the project.\n" +
                "  The app opens on Kotlin Go's dev launcher: pick the dev server there.",
        )
        profile == BuildProfile.Production -> Console.raw("\n  Upload ${built.fileName} in Google Play Console, under Test and release.")
    }
    if (built.toString().endsWith(".apk") && share) InstallServer(built, gradle.root.fileName.toString(), choosePort(port)).run()
}

private fun start(folder: Path, port: Int, devClient: Boolean) {
    // Gradle's run task names the shell's manifest; an installed dev server carries its own copy.
    val runtimeFile = System.getProperty("kotlingo.runtimeManifest")?.let(::Path) ?: installFolder().resolve("runtime.json")
    if (!runtimeFile.exists()) fail("No runtime manifest at $runtimeFile. Install the dev server with gradlew :devserver:installDist")
    val runtime = RuntimeManifest.load(runtimeFile)

    val project = when {
        folder.resolve(Project.FILE_NAME).exists() -> {
            require(!devClient) { "--dev-client needs a Gradle project; ${Project.FILE_NAME} projects run in the Kotlin Go app" }
            Project.load(folder)
        }
        else -> discover(folder, runtime, devClient)
    }
    val plugins = CompilerPlugins.locate()
    val pluginJars = project.kotlinPlugins.map { name ->
        plugins.forName(name) ?: fail("The project uses the Kotlin $name compiler plugin, which Kotlin Go does not have")
    }

    printBanner(project, port)
    val pipeline = BuildPipeline(
        project,
        runtime,
        pluginJars,
        ResourceCompiler(runtime, project.workDir.resolve("res")),
        KotlinCompiler(),
        Dexer(),
    )
    DevServer(project, runtime, pipeline, port).run()
}

/** Asks the project's Gradle what it is made of, and says what Kotlin Go will do with its libraries. */
private fun discover(folder: Path, runtime: RuntimeManifest, devClient: Boolean): Project {
    val gradle = GradleProject.find(folder)
    Console.info("Reading the project with Gradle (${gradle.root})…")
    val description = when (val result = gradle.describe(devClient)) {
        is GradleProject.Result.Failure -> fail(result.message)
        is GradleProject.Result.Success -> result
    }
    val app = GradleApp.of(gradle.root, description.modules, runtime, devClient)
    Console.success(
        "Read ${description.modules.size} modules in ${description.time.inWholeSeconds} s · " +
            "first screen from ${app.launcher.source.fileName}",
    )
    if (devClient) Console.raw("  For the app's development build: its own libraries and resources are in the installed APK")
    else Console.raw("  ${app.libraries.summary()}")
    return app.project
}

/**
 * Checks the port before the slow Gradle read. A port named with --port must be free; otherwise, like
 * `expo start`, the first free port from the default up is used, since another dev server often holds it.
 */
private fun choosePort(requested: Int?): Int {
    if (requested != null) {
        if (!isFree(requested)) fail("Port $requested is in use by another program. Choose another with --port")
        return requested
    }
    val port = (DEFAULT_PORT until DEFAULT_PORT + PORT_SEARCH).firstOrNull(::isFree)
        ?: fail("Ports $DEFAULT_PORT to ${DEFAULT_PORT + PORT_SEARCH - 1} are all in use. Choose one with --port")
    if (port != DEFAULT_PORT) Console.info("Port $DEFAULT_PORT is in use, so this project is served on $port")
    return port
}

private fun isFree(port: Int): Boolean =
    try {
        ServerSocket().use { it.bind(InetSocketAddress("0.0.0.0", port)); true }
    } catch (e: IOException) {
        false
    }

private enum class Command { Start, Build, Mcp }

private data class Options(
    val command: Command,
    val folder: String?,
    val port: Int?,
    val devClient: Boolean = false,
    val profile: BuildProfile? = null,
    val share: Boolean = true,
) {
    companion object {
        fun parse(args: Array<String>): Options {
            val command = Command.entries.firstOrNull { it.name.equals(args.firstOrNull(), ignoreCase = true) }
                ?: throw IllegalArgumentException("Expected a command")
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
            val iterator = rest.iterator()
            while (iterator.hasNext()) {
                when (val arg = iterator.next()) {
                    "--port" -> port = iterator.takeIf { it.hasNext() }?.next()?.toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: throw IllegalArgumentException("--port needs a number between 1 and 65535")
                    "--dev-client" -> {
                        require(command == Command.Start) { "--dev-client goes with kotlingo start" }
                        devClient = true
                    }
                    "--no-share" -> {
                        require(command == Command.Build) { "--no-share goes with kotlingo build" }
                        share = false
                    }
                    else -> {
                        require(command != Command.Mcp && folder == null && !arg.startsWith("--")) { "Unexpected argument: $arg" }
                        folder = arg
                    }
                }
            }
            return Options(command, folder, port, devClient, profile, share)
        }
    }
}

private fun printBanner(project: Project, port: Int) {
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
            } else {
                append(TerminalQr.render(projectUrl(main.ip, port)))
                appendLine()
                appendLine("  Scan the code with the Kotlin Go app (or the phone's camera), or pick ${project.name}")
                appendLine("  under \"On this network\" in the app. The phone must be on the same Wi-Fi.")
                appendLine()
            }
            addresses.forEach { appendLine("    ${projectUrl(it.ip, port)}    ${it.adapter}") }
            appendLine("    ${projectUrl("localhost", port)}    over USB, after: adb reverse tcp:$port tcp:$port")
        },
    )
}

/** The installed dev server's folder: `bin`, `lib`, `plugins` and runtime.json are in it. */
internal fun installFolder(): Path =
    Console::class.java.protectionDomain.codeSource.location.toURI().toPath().parent.parent

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(2)
}
