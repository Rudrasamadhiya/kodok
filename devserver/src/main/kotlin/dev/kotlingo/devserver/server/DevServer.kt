package dev.kotlingo.devserver.server

import dev.kotlingo.devserver.Console
import dev.kotlingo.devserver.build.BuildOutcome
import dev.kotlingo.devserver.build.BuildPipeline
import dev.kotlingo.devserver.build.Bundle
import dev.kotlingo.devserver.build.ErrorReport
import dev.kotlingo.devserver.project.Project
import dev.kotlingo.devserver.project.RuntimeManifest
import dev.kotlingo.devserver.doctor.Doctor
import dev.kotlingo.devserver.release.DevelopmentBuild
import dev.kotlingo.devserver.shortTime
import dev.kotlingo.devserver.watch.SourceWatcher
import dev.kotlingo.protocol.AGENT_PATH
import dev.kotlingo.protocol.AgentCommand
import dev.kotlingo.protocol.AgentResult
import dev.kotlingo.protocol.BundlePart
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.DEV_BUILD_APK_PATH
import dev.kotlingo.protocol.DEV_BUILD_PATH
import dev.kotlingo.protocol.DEV_CLIENT_RUNTIME_PREFIX
import dev.kotlingo.protocol.DevBuildStatus
import dev.kotlingo.protocol.Diagnostic
import dev.kotlingo.protocol.ICON_PATH
import dev.kotlingo.protocol.INFO_PATH
import dev.kotlingo.protocol.KOTLINGO_SDK
import dev.kotlingo.protocol.PROTOCOL_VERSION
import dev.kotlingo.protocol.ProjectInfo
import dev.kotlingo.protocol.ProtocolJson
import dev.kotlingo.protocol.SOCKET_PATH
import dev.kotlingo.protocol.ServerMessage
import dev.kotlingo.protocol.partPath
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException

/**
 * Watches the project, rebuilds on every save and serves the result:
 * build events over a WebSocket, bundles over HTTP, and an AI agent's commands to the phone.
 */
class DevServer(
    private val project: Project,
    private val runtime: RuntimeManifest,
    private val pipeline: BuildPipeline,
    private val port: Int,
    /** Where Kotlin Go's dev client is, for development builds the phone asks for; null when it can't have one. */
    devClientFolder: Path?,
) {
    private sealed interface BuildState {
        val message: ServerMessage

        data object Building : BuildState {
            override val message = ServerMessage.Building
        }

        class Ready(val bundle: Bundle, buildTime: Duration, ownPackages: List<String>) : BuildState {
            override val message = ServerMessage.BundleReady(
                id = bundle.id,
                parts = bundle.parts.map { BundlePart(it.kind, it.hash, it.bytes.size) },
                buildMillis = buildTime.inWholeMilliseconds,
                ownPackages = ownPackages,
            )
        }

        class Failed(errors: List<Diagnostic>) : BuildState {
            override val message = ServerMessage.BuildFailed(errors)
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bundles = BundleStore()
    private val state = MutableStateFlow<BuildState>(BuildState.Building)
    private val buildRequests = Channel<Unit>(Channel.CONFLATED)
    private val agent = AgentRelay()
    private val icon by lazy { ProjectIcon.find(project) }
    private val developmentBuild = devClientFolder?.let { DevelopmentBuild(project.root, it, scope, Doctor.devBuildBlocker(project.kotlinVersion)) }

    fun run() {
        holdProjectLock()
        scope.launch(Dispatchers.IO) { buildLoop() }
        scope.launch {
            SourceWatcher(project.watchedRoots, project::isBuildInput).changes().collect { buildRequests.send(Unit) }
        }
        buildRequests.trySend(Unit)
        val announcer = LanAnnouncer(project.name, port).apply { start(lanAddresses()) }
        Runtime.getRuntime().addShutdownHook(Thread(announcer::close))

        embeddedServer(CIO, port = port, host = "0.0.0.0") {
            install(WebSockets) {
                pingPeriodMillis = 15_000
                timeoutMillis = 30_000
            }
            install(Compression) { gzip() }
            routing {
                get(partPath("{hash}")) {
                    val part = call.parameters["hash"]?.let(bundles::part)
                    if (part == null) call.respond(HttpStatusCode.NotFound)
                    else call.respondBytes(part.bytes, ContentType.Application.OctetStream)
                }
                webSocket(SOCKET_PATH) { serve() }
                get(INFO_PATH) { call.respondText(ProtocolJson.encodeToString(ProjectInfo.serializer(), info()), ContentType.Application.Json) }
                get(ICON_PATH) {
                    val image = icon ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respondBytes(image.bytes, image.type)
                }
                get(DEV_BUILD_PATH) {
                    val status = developmentBuild?.status()
                        ?: DevBuildStatus(DevBuildStatus.State.Unavailable, message = "Development builds need a Gradle project")
                    call.respondText(ProtocolJson.encodeToString(DevBuildStatus.serializer(), status), ContentType.Application.Json)
                }
                post(DEV_BUILD_PATH) {
                    val builds = developmentBuild ?: return@post call.respond(HttpStatusCode.NotFound)
                    builds.start()
                    call.respondText(ProtocolJson.encodeToString(DevBuildStatus.serializer(), builds.status()), ContentType.Application.Json)
                }
                get(DEV_BUILD_APK_PATH) {
                    val apk = developmentBuild?.apk() ?: return@get call.respond(HttpStatusCode.NotFound)
                    Console.info("The phone is downloading ${apk.fileName}")
                    call.respondFile(apk.toFile())
                }
                get(AGENT_PATH) { call.respondText(ProtocolJson.encodeToString(AgentServerStatus.serializer(), status()), ContentType.Application.Json) }
                post(AGENT_PATH) {
                    val command = try {
                        ProtocolJson.decodeFromString(AgentCommand.serializer(), call.receiveText())
                    } catch (e: SerializationException) {
                        return@post call.respond(HttpStatusCode.BadRequest, e.message.orEmpty())
                    }
                    val result = agent.request(command)
                    call.respondText(ProtocolJson.encodeToString(AgentResult.serializer(), result), ContentType.Application.Json)
                }
            }
        }.start(wait = true)
    }

    /**
     * One dev server per project: two would share `.kotlingo` and delete each other's generated files.
     * The lock goes when this process ends, however it ends.
     */
    private fun holdProjectLock() {
        val channel = FileChannel.open(project.workDir.resolve("start.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val lock = try {
            channel.tryLock()
        } catch (e: OverlappingFileLockException) {
            null
        }
        if (lock == null) {
            Console.error("kotlingo start is already running for ${project.name}, in another terminal. Use that one, or stop it first.")
            exitProcess(1)
        }
        projectLock = lock
    }

    /** Held, never read: kept so the lock is not collected and released. */
    private var projectLock: FileLock? = null

    /** Whether a build has worked since the server started: after that, a failed one is the developer's to fix. */
    private var built = false

    /**
     * Ends `kotlingo start` when its first build fails in an app whose Gradle plugins write code (Hilt):
     * saving cannot fix that, so waiting for saves would only look like it might.
     */
    private fun stopForDevelopmentBuild(): Nothing {
        val plugins = project.buildTimePlugins.joinToString(" and ")
        Console.error("${project.name} cannot run in the Kotlin Go app: $plugins writes part of its code while Gradle builds it.")
        Console.raw(
            "\n  Run it as a development build instead: your app with Kotlin Go inside, still live on every save.\n" +
                "    kotlingo build development     once; install the APK on the phone\n" +
                "    kotlingo start --dev-client    then this, every time\n\n" +
                "  kotlingo doctor lists everything else in the way.",
        )
        exitProcess(1)
    }

    /** One build at a time; saves that land during a build are merged into the next one. */
    private suspend fun buildLoop() {
        while (true) {
            buildRequests.receive()
            delay(SAVE_SETTLE) // an editor's save is often several file events
            buildRequests.tryReceive()

            state.value = BuildState.Building
            Console.progress("Building…")
            val outcome = try {
                pipeline.build()
            } catch (e: IOException) {
                // A file gone mid-build (deleted, or another program's): this build fails, the next save builds again.
                BuildOutcome.Failure(listOf(Diagnostic("Could not read ${e.message}: ${e.javaClass.simpleName}")), Duration.ZERO)
            }
            Console.progress(null)
            state.value = when (outcome) {
                is BuildOutcome.Success -> {
                    built = true
                    bundles.put(outcome.bundle)
                    // A slow build names its slowest step, so it is clear what to look at.
                    val slowest = listOf("resources" to outcome.resources, "compile" to outcome.compile, "dex" to outcome.dex)
                        .maxBy { it.second }.takeIf { outcome.total >= SLOW_BUILD }
                    Console.success(
                        "Built in ${shortTime(outcome.total)}" +
                            (slowest?.let { (step, time) -> " ($step ${shortTime(time)})" } ?: "") +
                            " · ${outcome.compiled}" +
                            if (outcome.warnings > 0) " · ${outcome.warnings} warnings" else "",
                    )
                    BuildState.Ready(outcome.bundle, outcome.total, project.libraries.ownPackages)
                }
                is BuildOutcome.Failure -> {
                    val report = ErrorReport(outcome.errors)
                    val log = project.workDir.resolve("last-build.log")
                    runCatching { log.writeText(report.full()) }
                    Console.error("Build failed · ${report.summary()} · full log in ${project.root.relativize(log)}")
                    // The errors of code Hilt would have written say nothing worth reading.
                    if (!built && project.buildTimePlugins.isNotEmpty()) stopForDevelopmentBuild()
                    Console.raw(report.details())
                    BuildState.Failed(outcome.errors)
                }
            }
        }
    }

    private suspend fun DefaultWebSocketServerSession.serve() {
        val hello = withTimeoutOrNull(HELLO_TIMEOUT) { receiveMessage() } as? ClientMessage.Hello
            ?: return close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "Expected hello"))

        rejection(hello)?.let { reason ->
            Console.error("Refused ${hello.device}: $reason")
            send(ServerMessage.Rejected(reason))
            return close(CloseReason(CloseReason.Codes.NORMAL, reason))
        }

        Console.success("${hello.device} connected")
        send(ServerMessage.Welcome(project.name))
        val pushes = launch { state.collect { send(it.message) } }
        val phone = AgentRelay.Phone(hello.device) { send(it) }.also(agent::connected)
        try {
            while (true) {
                when (val message = receiveMessage() ?: break) {
                    is ClientMessage.Crash -> {
                        Console.error("${hello.device}: the app crashed")
                        Console.raw(message.stackTrace.prependIndent("    "))
                    }
                    is ClientMessage.AgentReply -> agent.replied(message)
                    is ClientMessage.Hello -> Unit // only meaningful as the first message
                }
            }
        } finally {
            agent.disconnected(phone)
            pushes.cancel()
            Console.info("${hello.device} disconnected")
        }
    }

    private fun info() = ProjectInfo(
        name = project.name,
        sdk = KOTLINGO_SDK,
        hasIcon = icon != null,
        build = when (state.value) {
            BuildState.Building -> "building"
            is BuildState.Ready -> "ready"
            is BuildState.Failed -> "failed"
        },
    )

    private fun status() = AgentServerStatus(
        project = project.name,
        root = project.root.toString(),
        devices = agent.devices,
        build = when (val current = state.value) {
            BuildState.Building -> "building"
            is BuildState.Ready -> "ready"
            is BuildState.Failed -> "failed:\n" + current.message.diagnostics.joinToString("\n")
        },
    )

    private fun rejection(hello: ClientMessage.Hello): String? = when {
        hello.protocolVersion != PROTOCOL_VERSION ->
            "This Kotlin Go app speaks protocol ${hello.protocolVersion}, the dev server speaks $PROTOCOL_VERSION. Install the matching shell app."
        project.devClient != null -> if (hello.runtimeId.startsWith(DEV_CLIENT_RUNTIME_PREFIX)) null
            else "This dev server runs for the app's development build. Open the project in that build, or restart kotlingo start without --dev-client."
        hello.runtimeId.startsWith(DEV_CLIENT_RUNTIME_PREFIX) ->
            "This is a development build. Restart the dev server with kotlingo start --dev-client to serve it."
        hello.runtimeId != runtime.id ->
            "This Kotlin Go app was built with different libraries than the dev server compiles against. Rebuild and reinstall the shell app."
        else -> null
    }

    /** The next client message, or null once the phone has gone. Frames that are not messages are skipped. */
    private suspend fun DefaultWebSocketServerSession.receiveMessage(): ClientMessage? {
        for (frame in incoming) {
            if (frame !is Frame.Text) continue
            try {
                return ProtocolJson.decodeFromString(ClientMessage.serializer(), frame.readText())
            } catch (e: SerializationException) {
                Console.error("Ignored a message from the phone: ${e.message}")
            }
        }
        return null
    }

    private suspend fun DefaultWebSocketServerSession.send(message: ServerMessage) =
        outgoing.send(Frame.Text(ProtocolJson.encodeToString(ServerMessage.serializer(), message)))

    private companion object {
        val SAVE_SETTLE = 60.milliseconds

        /** Builds at least this long name their slowest step. */
        val SLOW_BUILD = 2.seconds
        val HELLO_TIMEOUT = 10.seconds
    }
}
