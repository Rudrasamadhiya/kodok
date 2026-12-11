package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.BuildPipeline
import dev.kotlingo.devserver.build.CompilerPlugins
import dev.kotlingo.devserver.build.Dexer
import dev.kotlingo.devserver.build.KotlinCompiler
import dev.kotlingo.devserver.build.ResourceCompiler
import dev.kotlingo.devserver.devclient.StartCommand
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.devserver.server.DevServer
import dev.kotlingo.devserver.server.lanAddresses
import dev.kotlingo.protocol.DEFAULT_PORT
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.system.exitProcess

private val USAGE = """
    |Usage:
    |  kotlingo start [project folder] [--port <port>]
    |      Build your Android app with its own Gradle, install it on the connected phone and
    |      update it on every save. Run it in the project's folder.
    |  kotlingo serve <folder with kotlingo.json> [--port <port>]
    |      Serve a single-module Compose project to the Kotlin Go app, with nothing to install.
""".trimMargin()

fun main(args: Array<String>) {
    val options = try {
        Options.parse(args)
    } catch (e: IllegalArgumentException) {
        fail("${e.message}\n\n$USAGE")
    }
    val plugins = try {
        CompilerPlugins.locate()
    } catch (e: IllegalArgumentException) {
        fail(e.message ?: "No compiler plugins")
    }
    try {
        when (options.command) {
            "start" -> StartCommand(Path(options.folder ?: "."), options.port, plugins).run()
            "serve" -> serve(Path(options.folder ?: fail("Missing the project folder\n\n$USAGE")), options.port, plugins)
        }
    } catch (e: IllegalArgumentException) {
        fail(e.message ?: "Invalid project")
    }
}

private fun serve(folder: java.nio.file.Path, port: Int, plugins: CompilerPlugins) {
    val runtimeFile = Path(System.getProperty("kotlingo.runtimeManifest") ?: fail("Missing -Dkotlingo.runtimeManifest. Run through Gradle: gradlew :devserver:run --args=\"serve <project>\""))
    if (!runtimeFile.exists()) fail("No runtime manifest at $runtimeFile. Run through Gradle: gradlew :devserver:run")
    val runtime = RuntimeManifest.load(runtimeFile)
    val project = Project.load(folder)

    printBanner(project, port)
    val pipeline = BuildPipeline(
        project,
        runtime,
        plugins.shell,
        ResourceCompiler(runtime, project.workDir.resolve("res")),
        KotlinCompiler(),
        Dexer(),
    )
    DevServer(project, runtime, pipeline, port).run()
}

private data class Options(val command: String, val folder: String?, val port: Int) {
    companion object {
        fun parse(args: Array<String>): Options {
            val command = args.firstOrNull()?.takeIf { it in COMMANDS } ?: throw IllegalArgumentException("Expected a command")
            var folder: String? = null
            var port = DEFAULT_PORT
            val rest = args.drop(1).iterator()
            while (rest.hasNext()) {
                when (val arg = rest.next()) {
                    "--port" -> port = rest.takeIf { it.hasNext() }?.next()?.toIntOrNull()?.takeIf { it in 1..65535 }
                        ?: throw IllegalArgumentException("--port needs a number between 1 and 65535")
                    else -> {
                        require(folder == null && !arg.startsWith("--")) { "Unexpected argument: $arg" }
                        folder = arg
                    }
                }
            }
            return Options(command, folder, port)
        }

        private val COMMANDS = setOf("start", "serve")
    }
}

private fun printBanner(project: Project, port: Int) {
    val addresses = lanAddresses()
    Console.raw(
        buildString {
            appendLine()
            appendLine("  Kotlin Go · ${project.name}")
            appendLine("  ${project.root}")
            appendLine()
            appendLine("  In the Kotlin Go app, enter one of:")
            if (addresses.isEmpty()) appendLine("    (no local network found: connect the PC to Wi-Fi or use USB below)")
            addresses.forEach { appendLine("    ${it.ip}:$port    ${it.adapter}") }
            appendLine("    localhost:$port    over USB, after: adb reverse tcp:$port tcp:$port")
        },
    )
}

private fun fail(message: String): Nothing {
    System.err.println(message)
    exitProcess(2)
}
