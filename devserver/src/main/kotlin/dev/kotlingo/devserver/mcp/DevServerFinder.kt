package dev.kotlingo.devserver.mcp

import dev.kotlingo.devserver.server.AgentServerStatus
import dev.kotlingo.protocol.AGENT_PATH
import dev.kotlingo.protocol.AgentCommand
import dev.kotlingo.protocol.AgentResult
import dev.kotlingo.protocol.DEFAULT_PORT
import dev.kotlingo.protocol.PORT_SEARCH
import dev.kotlingo.protocol.ProtocolJson
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.time.Duration

/**
 * Finds the `kotlingo start` serving the project an agent works in, among the dev servers on this
 * computer's ports, and sends it commands. With [port] given, only that one is used.
 */
class DevServerFinder(private val workingFolder: Path, private val port: Int?) {

    private class Found(val port: Int, val status: AgentServerStatus)

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(400)).build()
    private var chosen: Int? = port

    fun send(command: AgentCommand): AgentResult {
        val server = chosen ?: find().let { found -> found.singleOrNull() ?: return choiceProblem(found) }.port.also { chosen = it }
        return try {
            val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$server$AGENT_PATH"))
                .timeout(Duration.ofSeconds(40))
                .POST(HttpRequest.BodyPublishers.ofString(ProtocolJson.encodeToString(AgentCommand.serializer(), command)))
                .build()
            val body = http.send(request, HttpResponse.BodyHandlers.ofString()).body()
            ProtocolJson.decodeFromString(AgentResult.serializer(), body)
        } catch (e: IOException) {
            if (port == null) chosen = null // it may have moved to another port; look again next time
            AgentResult("The dev server on port $server is not answering (${e.message}). Is `kotlingo start` still running?", failed = true)
        } catch (e: SerializationException) {
            AgentResult("The dev server on port $server sent something unexpected: ${e.message}", failed = true)
        }
    }

    /** The dev server's view (project, phones, build) followed by the phone's. */
    fun status(): AgentResult {
        val servers = find()
        val server = servers.singleOrNull() ?: return choiceProblem(servers)
        chosen = server.port
        val summary = buildString {
            appendLine("Dev server: port ${server.port} · ${server.status.project} · ${server.status.root}")
            appendLine("Build: ${server.status.build}")
            append("Phones: ${server.status.devices.ifEmpty { listOf("none; open the app in Kotlin Go") }.joinToString()}")
        }
        if (server.status.devices.isEmpty()) return AgentResult(summary)
        val phone = send(AgentCommand.Status)
        return phone.copy(text = "$summary\n\n${phone.text}")
    }

    /** The dev servers to use: the one given by port, or those whose project contains or is in the working folder. */
    private fun find(): List<Found> {
        val all = (port?.let { listOf(it) } ?: (DEFAULT_PORT until DEFAULT_PORT + PORT_SEARCH)).mapNotNull(::statusAt)
        if (port != null) return all
        val folder = workingFolder.toAbsolutePath().normalize()
        val related = all.filter { found ->
            val root = Path.of(found.status.root).toAbsolutePath().normalize()
            folder.startsWith(root) || root.startsWith(folder)
        }
        return related.ifEmpty { all }
    }

    private fun statusAt(port: Int): Found? = try {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$AGENT_PATH")).timeout(Duration.ofSeconds(3)).GET().build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) null
        else Found(port, ProtocolJson.decodeFromString(AgentServerStatus.serializer(), response.body()))
    } catch (e: IOException) {
        null
    } catch (e: SerializationException) {
        null // another program on this port
    }

    private fun choiceProblem(found: List<Found>) = AgentResult(
        if (found.isEmpty()) {
            "No `kotlingo start` is running on this computer (looked at ports $DEFAULT_PORT–${DEFAULT_PORT + PORT_SEARCH - 1}). Start it in the project folder."
        } else {
            "Several Kotlin Go dev servers run here; start `kotlingo mcp --port <port>` for one of them:\n" +
                found.joinToString("\n") { "  ${it.port}: ${it.status.project} (${it.status.root})" }
        },
        failed = true,
    )

}
