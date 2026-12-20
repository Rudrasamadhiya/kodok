package dev.kodok.devserver.server

import dev.kodok.devserver.Console
import dev.kodok.devserver.build.BuildOutcome
import dev.kodok.devserver.build.ErrorReport
import dev.kodok.devserver.doctor.Doctor
import dev.kodok.devserver.project.RuntimeManifest
import dev.kodok.devserver.project.kodokFolder
import dev.kodok.devserver.release.BuildProfile
import dev.kodok.devserver.release.PhoneBuildJob
import dev.kodok.devserver.shortTime
import dev.kodok.devserver.watch.SourceWatcher
import dev.kodok.protocol.AGENT_PATH
import dev.kodok.protocol.AgentCommand
import dev.kodok.protocol.AgentResult
import dev.kodok.protocol.ClientMessage
import dev.kodok.protocol.PhoneBuild
import dev.kodok.protocol.DEV_CLIENT_RUNTIME_PREFIX
import dev.kodok.protocol.DevBuildStatus
import dev.kodok.protocol.Diagnostic
import dev.kodok.protocol.ICON_PATH
import dev.kodok.protocol.INFO_PATH
import dev.kodok.protocol.KODOK_SDK
import dev.kodok.protocol.PROTOCOL_VERSION
import dev.kodok.protocol.ProjectInfo
import dev.kodok.protocol.ProtocolJson
import dev.kodok.protocol.SOCKET_PATH
import dev.kodok.protocol.ServerMessage
import dev.kodok.protocol.partPath
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.request.host
import io.ktor.server.request.port
import io.ktor.server.request.receiveText
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.delete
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException

/**
 * Watches the project, rebuilds on every save and serves the result:
 * build events over a WebSocket, bundles over HTTP, and an AI agent's commands to the phone.
 */
class DevServer(
    private val primary: BuildTarget,
    private val runtime: RuntimeManifest,
    private val port: Int,
    /** Where Kodok's dev client is, for development builds the phone asks for; null when it can't have one. */
    devClientFolder: Path?,
    /** Sets up building for the app's development build, when one connects; null when this server can't. */
    private val forDevelopmentBuild: (() -> BuildTarget)?,
) {
    private val project = primary.project
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val bundles = BundleStore()
    private val buildRequests = Channel<Unit>(Channel.CONFLATED)
    /** What this server builds for: the phones it started for, and the development build once one connects. */
    private val targets = CopyOnWriteArrayList(listOf(primary))
    /** The targets the next build round builds. */
    private val dirty = ConcurrentHashMap.newKeySet<BuildTarget>()
    /** The targets whose next build has to be the whole app: a phone has nothing to put a patch onto. */
    private val needWhole = ConcurrentHashMap.newKeySet<BuildTarget>()
    /** Whether a phone that takes patches has connected, and how many are connected that don't. */
    @Volatile
    private var patching = false
    private val withoutPatches = AtomicInteger()
    private var developmentTarget: Deferred<BuildTarget?>? = null
    /** Development builds connected now: `s` in the terminal saves the running version on them. */
    private val developmentBuilds = AtomicInteger()
    private val saveRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val agent = AgentRelay()
    private val icon by lazy { ProjectIcon.find(project) }
    /** The builds the phone can ask for, when this is a Gradle project: development and preview. */
    private val phoneBuilds: Map<PhoneBuild, PhoneBuildJob> = devClientFolder?.let { folder ->
        mapOf(
            PhoneBuild.Development to PhoneBuildJob(project.root, folder, scope, BuildProfile.Development, Doctor.devBuildBlocker(project.kotlinVersion)),
            PhoneBuild.Preview to PhoneBuildJob(project.root, folder, scope, BuildProfile.Preview, blocker = null),
        )
    }.orEmpty()

    fun run() {
        holdProjectLock()
        scope.launch(Dispatchers.IO) { buildLoop() }
        scope.launch {
            SourceWatcher(project.watchedRoots, project::isBuildInput).changes().collect {
                dirty.addAll(targets)
                buildRequests.send(Unit)
            }
        }
        dirty.add(primary)
        buildRequests.trySend(Unit)
        scope.launch(Dispatchers.IO) { readKeys() }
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
                if (phoneBuilds.isEmpty()) for (kind in PhoneBuild.entries) get(kind.path) {
                    val status = DevBuildStatus(DevBuildStatus.State.Unavailable, message = "Only Gradle projects can be built into an APK")
                    call.respondText(ProtocolJson.encodeToString(DevBuildStatus.serializer(), status), ContentType.Application.Json)
                }
                for ((kind, job) in phoneBuilds) {
                    get(kind.path) { call.respondText(ProtocolJson.encodeToString(DevBuildStatus.serializer(), job.status()), ContentType.Application.Json) }
                    post(kind.path) {
                        // The address the phone reached this server at: a development build connects back to it.
                        job.start("kodok://${call.request.host()}:${call.request.port()}")
                        call.respondText(ProtocolJson.encodeToString(DevBuildStatus.serializer(), job.status()), ContentType.Application.Json)
                    }
                    delete(kind.path) {
                        job.stop()
                        call.respondText(ProtocolJson.encodeToString(DevBuildStatus.serializer(), job.status()), ContentType.Application.Json)
                    }
                    get(kind.apkPath) {
                        val apk = job.apk() ?: return@get call.respond(HttpStatusCode.NotFound)
                        Console.info("The phone is downloading ${apk.fileName}")
                        // Saved under the app's name when the browser downloads it (the Download button).
                        call.response.header(HttpHeaders.ContentDisposition, ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, apk.fileName.toString()).toString())
                        call.respondFile(apk.toFile())
                    }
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
     * One dev server per project: two would share `.kodok` and delete each other's generated files.
     * The lock goes when this process ends, however it ends.
     */
    private fun holdProjectLock() {
        val channel = FileChannel.open(kodokFolder(project.root).resolve("start.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val lock = try {
            channel.tryLock()
        } catch (e: OverlappingFileLockException) {
            null
        }
        if (lock == null) {
            Console.error("kodok start is already running for ${project.name}: in another terminal, or one an AI agent started. Use that one, or stop it first.")
            exitProcess(1)
        }
        projectLock = lock
    }

    /** Held, never read: kept so the lock is not collected and released. */
    private var projectLock: FileLock? = null

    /**
     * Ends `kodok start` when its first build fails in an app whose Gradle plugins write code (Hilt):
     * saving cannot fix that, so waiting for saves would only look like it might.
     */
    private fun stopForDevelopmentBuild(): Nothing {
        val plugins = project.buildTimePlugins.joinToString(" and ")
        Console.error("${project.name} cannot run in the Kodok app: $plugins writes part of its code while Gradle builds it.")
        Console.raw(
            "\n  Run it as a development build instead: your app with Kodok inside, still live on every save.\n" +
                "    kodok build development     once; install the APK on the phone\n" +
                "    kodok start --dev-client    then this, every time\n\n" +
                "  kodok doctor lists everything else in the way.",
        )
        exitProcess(1)
    }

    /** One build at a time; saves that land during a build are merged into the next one. */
    private suspend fun buildLoop() {
        while (true) {
            buildRequests.receive()
            delay(SAVE_SETTLE) // an editor's save is often several file events
            buildRequests.tryReceive()

            for (target in targets.filter(dirty::remove)) build(target)
        }
    }

    private fun build(target: BuildTarget) {
        target.state.value = BuildState.Building
        Console.progress(if (target == primary) "Building…" else "Building for the development build…")
        val outcome = try {
            target.pipeline.build(whole = needWhole.remove(target) || !patching || withoutPatches.get() > 0)
        } catch (e: IOException) {
            // A file gone mid-build (deleted, or another program's): this build fails, the next save builds again.
            BuildOutcome.Failure(listOf(Diagnostic("Could not read ${e.message}: ${e.javaClass.simpleName}")), Duration.ZERO)
        }
        Console.progress(null)
        target.state.value = when (outcome) {
            is BuildOutcome.Success -> {
                target.built = true
                bundles.put(outcome.bundle)
                // A slow build names its slowest step, so it is clear what to look at.
                val slowest = listOf("resources" to outcome.resources, "compile" to outcome.compile, "dex" to outcome.dex)
                    .maxBy { it.second }.takeIf { outcome.total >= SLOW_BUILD }
                Console.success(
                    (if (target == primary) "" else "Development build: ") + "Built in ${shortTime(outcome.total)}" +
                        (slowest?.let { (step, time) -> " ($step ${shortTime(time)})" } ?: "") +
                        " · ${outcome.compiled}" +
                        (if (outcome.bundle.patch != null) " · into the running app" else "") +
                        if (outcome.warnings > 0) " · ${outcome.warnings} warning${if (outcome.warnings == 1) "" else "s"}" else "",
                )
                outcome.restarts?.let { Console.info("The app starts again: $it") }
                outcome.notes.forEach(Console::info)
                BuildState.Ready(outcome.bundle, outcome.total, target.project.libraries.ownPackages)
            }
            is BuildOutcome.Failure -> {
                val report = ErrorReport(outcome.errors)
                val log = target.project.workDir.resolve("last-build.log")
                runCatching { log.writeText(report.full()) }
                Console.error("Build failed · ${report.summary()} · full log in ${project.root.relativize(log)}")
                // The errors of code Hilt would have written say nothing worth reading.
                if (target == primary && !target.built && project.buildTimePlugins.isNotEmpty()) stopForDevelopmentBuild()
                Console.raw(report.details())
                BuildState.Failed(outcome.errors)
            }
        }
    }

    private fun buildWhole(target: BuildTarget) {
        needWhole.add(target)
        dirty.add(target)
        buildRequests.trySend(Unit)
    }

    private suspend fun DefaultWebSocketServerSession.serve() {
        val hello = withTimeoutOrNull(HELLO_TIMEOUT) { receiveMessage() } as? ClientMessage.Hello
            ?: return close(CloseReason(CloseReason.Codes.PROTOCOL_ERROR, "Expected hello"))

        rejection(hello)?.let { reason ->
            Console.error("Refused ${hello.device}: $reason")
            send(ServerMessage.Rejected(reason))
            return close(CloseReason(CloseReason.Codes.NORMAL, reason))
        }

        val forDevelopmentBuild = hello.runtimeId.startsWith(DEV_CLIENT_RUNTIME_PREFIX) && project.devClient == null
        Console.success("${hello.device} connected" + if (forDevelopmentBuild) " (development build)" else "")
        send(ServerMessage.Welcome(project.name))
        val target = if (!forDevelopmentBuild) primary else {
            send(ServerMessage.Building)
            developmentTarget() ?: return close(CloseReason(CloseReason.Codes.NORMAL, "Can't build for the development build"))
        }
        val isDevelopmentBuild = hello.runtimeId.startsWith(DEV_CLIENT_RUNTIME_PREFIX)
        val onlyWhole = !hello.takesPatches && !isDevelopmentBuild // a development build's code is never patched
        if (onlyWhole) withoutPatches.incrementAndGet() else if (hello.takesPatches) patching = true
        val running = AtomicReference(hello.running)
        suspend fun push(state: BuildState) {
            val messages = state.messagesFor(running.get()) ?: return buildWhole(target)
            messages.forEach { send(it) }
            if (state is BuildState.Ready) running.set(state.bundle.id)
        }
        val pushes = launch { target.state.collect { push(it) } }
        val saves = if (!isDevelopmentBuild) null else {
            developmentBuilds.incrementAndGet()
            launch { saveRequests.collect { send(ServerMessage.SaveVersion) } }
        }
        val phone = AgentRelay.Phone(hello.device) { send(it) }.also(agent::connected)
        try {
            while (true) {
                when (val message = receiveMessage() ?: break) {
                    is ClientMessage.Crash -> {
                        Console.error("${hello.device}: the app crashed")
                        Console.raw(message.stackTrace.prependIndent("    "))
                    }
                    ClientMessage.NeedWhole -> {
                        running.set(null)
                        (target.state.value as? BuildState.Ready)?.let { push(it) } // a build under way sees that nothing runs
                    }
                    is ClientMessage.AgentReply -> agent.replied(message)
                    is ClientMessage.Hello -> Unit // only meaningful as the first message
                }
            }
        } finally {
            agent.disconnected(phone)
            pushes.cancel()
            if (onlyWhole) withoutPatches.decrementAndGet()
            if (saves != null) {
                saves.cancel()
                developmentBuilds.decrementAndGet()
            }
            Console.info("${hello.device} disconnected")
        }
    }

    /** Keys typed in the terminal, each followed by Enter: `s` saves the running version on development builds. */
    private fun readKeys() {
        val input = System.`in`.bufferedReader()
        while (true) {
            val line = input.readLine() ?: return // no terminal: nothing to read
            when (line.trim().lowercase()) {
                "s" -> if (developmentBuilds.get() == 0) Console.info("No development build is connected: open it on the phone first")
                    else {
                        saveRequests.tryEmit(Unit)
                        Console.success("Saved: the development build runs this version without the PC too")
                    }
                "" -> Unit
                else -> Console.info("Keys: s + Enter saves this version on the development build")
            }
        }
    }

    /**
     * Building for the app's development build, set up the first time one connects: Gradle describes the
     * project for it, and from then on every save builds for it too. Null when that fails; the next
     * development build to connect tries again.
     */
    private suspend fun developmentTarget(): BuildTarget? {
        val setup = forDevelopmentBuild ?: return null
        val pending = synchronized(this) {
            developmentTarget ?: scope.async(Dispatchers.IO) {
                Console.info("Setting up for the development build: it gets the same code, live, on every save")
                try {
                    setup().also { target ->
                        targets.add(target)
                        dirty.add(target)
                        buildRequests.send(Unit)
                    }
                } catch (e: IllegalArgumentException) {
                    Console.error("Can't build for the development build: ${e.message}")
                    synchronized(this@DevServer) { developmentTarget = null }
                    null
                }
            }.also { developmentTarget = it }
        }
        return pending.await()
    }

    private fun info() = ProjectInfo(
        name = project.name,
        sdk = KODOK_SDK,
        hasIcon = icon != null,
        applicationId = project.applicationId,
        build = when (primary.state.value) {
            BuildState.Building -> "building"
            is BuildState.Ready -> "ready"
            is BuildState.Failed -> "failed"
        },
    )

    private fun status() = AgentServerStatus(
        project = project.name,
        root = project.root.toString(),
        devices = agent.devices,
        build = when (val current = primary.state.value) {
            BuildState.Building -> "building"
            is BuildState.Ready -> "ready"
            is BuildState.Failed -> "failed:\n" + current.errors.joinToString("\n")
        },
    )

    private fun rejection(hello: ClientMessage.Hello): String? = when {
        hello.protocolVersion != PROTOCOL_VERSION ->
            "This Kodok app speaks protocol ${hello.protocolVersion}, the dev server speaks $PROTOCOL_VERSION. Install the matching shell app."
        // A development build carries the app's own libraries: what Kodok has doesn't matter to it.
        hello.runtimeId.startsWith(DEV_CLIENT_RUNTIME_PREFIX) -> {
            val app = hello.runtimeId.removePrefix(DEV_CLIENT_RUNTIME_PREFIX)
            when {
                // Its code is built against this app's native libraries; another app's code would not run on them.
                project.applicationId != null && app != project.applicationId ->
                    "This server is running ${project.name}, a different app from this one. Open it in Kodok instead, " +
                        "which runs any app; or start kodok start in this app's project on your PC."
                project.devClient != null || forDevelopmentBuild != null -> null
                else -> "This is a development build. Restart the dev server with kodok start --dev-client to serve it."
            }
        }
        project.devClient != null ->
            "This dev server runs for the app's development build. Open the project in that build, or restart kodok start without --dev-client."
        hello.runtimeId != runtime.id ->
            "This Kodok app was built with different libraries than the dev server compiles against. Rebuild and reinstall the shell app."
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
