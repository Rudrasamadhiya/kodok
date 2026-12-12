package dev.kotlingo.devserver

import dev.kotlingo.devserver.build.BuildPipeline
import dev.kotlingo.devserver.build.CompilerPlugins
import dev.kotlingo.devserver.build.Dexer
import dev.kotlingo.devserver.build.KotlinCompiler
import dev.kotlingo.devserver.build.ResourceCompiler
import dev.kotlingo.devserver.discovery.GradleApp
import dev.kotlingo.devserver.discovery.GradleProject
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.devserver.server.DevServer
import dev.kotlingo.devserver.server.lanAddresses
import dev.kotlingo.protocol.DEFAULT_PORT
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.toPath
import kotlin.system.exitProcess

private val USAGE = """
    |Usage: kotlingo start [project folder] [--port <port>]
    |
    |  Serves an Android Compose app to the Kotlin Go app on your phone, and updates it on every save.
    |  The project is read from its own Gradle build; nothing is installed on the phone.
    |  A folder with a kotlingo.json is served as described there instead.
""".trimMargin()

fun main(args: Array<String>) {
    val options = try {
        Options.parse(args)
    } catch (e: IllegalArgumentException) {
        fail("${e.message}\n\n$USAGE")
    }
    try {
        start(Path(options.folder ?: ".").absolute().normalize(), options.port)
    } catch (e: IllegalArgumentException) {
        fail(e.message ?: "Invalid project")
    }
}

private fun start(folder: Path, port: Int) {
    // Gradle's run task names the shell's manifest; an installed dev server carries its own copy.
    val runtimeFile = System.getProperty("kotlingo.runtimeManifest")?.let(::Path) ?: installFolder().resolve("runtime.json")
    if (!runtimeFile.exists()) fail("No runtime manifest at $runtimeFile. Install the dev server with gradlew :devserver:installDist")
    val runtime = RuntimeManifest.load(runtimeFile)

    val project = if (folder.resolve(Project.FILE_NAME).exists()) Project.load(folder) else discover(folder, runtime)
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
private fun discover(folder: Path, runtime: RuntimeManifest): Project {
    val gradle = GradleProject.find(folder)
    Console.info("Reading the project with Gradle (${gradle.root})…")
    val description = when (val result = gradle.describe()) {
        is GradleProject.Result.Failure -> fail(result.message)
        is GradleProject.Result.Success -> result
    }
    val app = GradleApp.of(gradle.root, description.modules, runtime)
    Console.success(
        "Read ${description.modules.size} modules in ${description.time.inWholeSeconds} s · " +
            "first screen from ${app.launcher.source.fileName}",
    )
    Console.raw("  ${app.libraries.summary()}")
    return app.project
}

private data class Options(val folder: String?, val port: Int) {
    companion object {
        fun parse(args: Array<String>): Options {
            require(args.firstOrNull() == "start") { "Expected a command" }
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
            return Options(folder, port)
        }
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
            appendLine("  In the Kotlin Go app, with the phone on the same Wi-Fi, enter one of:")
            if (addresses.isEmpty()) appendLine("    (no local network found: connect the PC to Wi-Fi, or use USB below)")
            addresses.forEach { appendLine("    ${it.ip}:$port    ${it.adapter}") }
            appendLine("    localhost:$port    over USB, after: adb reverse tcp:$port tcp:$port")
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
