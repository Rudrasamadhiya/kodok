package dev.kotlingo.devserver.mcp

import dev.kotlingo.protocol.AgentCommand
import dev.kotlingo.protocol.AgentResult
import dev.kotlingo.protocol.AgentTarget
import dev.kotlingo.protocol.ScrollDirection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.nio.file.Path
import java.util.Base64
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes

/**
 * `kotlingo mcp`: the Model Context Protocol over stdio, so AI agents (Claude Code, Cursor,
 * Antigravity) see and drive the app running in Kotlin Go. Each tool call goes to the project's
 * dev server, which passes it to the phone.
 */
class McpServer(private val servers: DevServerFinder) {

    private val json = Json { ignoreUnknownKeys = true }

    fun run() {
        val input = System.`in`.bufferedReader(Charsets.UTF_8)
        val output = System.out
        while (true) {
            val line = input.readLine() ?: return
            if (line.isBlank()) continue
            val request = try {
                json.parseToJsonElement(line).jsonObject
            } catch (e: IllegalArgumentException) {
                continue
            }
            val id = request["id"] ?: continue // a notification: nothing to answer
            val response = buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", id)
                try {
                    put("result", answer(request["method"]?.jsonPrimitive?.contentOrNull, request["params"] as? JsonObject))
                } catch (e: McpError) {
                    put("error", buildJsonObject { put("code", e.code); put("message", e.message) })
                }
            }
            output.println(response.toString())
            output.flush()
        }
    }

    private fun answer(method: String?, params: JsonObject?): JsonElement = when (method) {
        "initialize" -> buildJsonObject {
            put("protocolVersion", params?.get("protocolVersion") ?: JsonPrimitive(PROTOCOL_VERSION))
            put("capabilities", buildJsonObject { put("tools", JsonObject(emptyMap())) })
            put("serverInfo", buildJsonObject { put("name", "kotlingo"); put("version", "0.1.0") })
            put("instructions", INSTRUCTIONS)
        }
        "ping" -> JsonObject(emptyMap())
        "tools/list" -> buildJsonObject { put("tools", buildJsonArray { Tools.all.forEach { add(it.definition) } }) }
        "tools/call" -> {
            val name = params?.get("name")?.jsonPrimitive?.contentOrNull ?: throw McpError(-32602, "Missing tool name")
            val arguments = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
            toolResult(call(name, Arguments(arguments)))
        }
        else -> throw McpError(-32601, "Unknown method $method")
    }

    private fun call(name: String, arguments: Arguments): AgentResult = when (name) {
        "app_status" -> servers.status()
        "app_snapshot" -> servers.send(AgentCommand.Snapshot)
        "app_tap" -> servers.send(AgentCommand.Tap(arguments.target(), arguments.boolean("long")))
        "app_type" -> servers.send(
            AgentCommand.Type(arguments.target(), arguments.string("text") ?: "", arguments.boolean("append"), arguments.boolean("submit")),
        )
        "app_scroll" -> servers.send(
            AgentCommand.Scroll(
                ScrollDirection.entries.firstOrNull { it.name.equals(arguments.string("direction"), ignoreCase = true) } ?: ScrollDirection.Down,
                arguments.targetOrNull(),
            ),
        )
        "app_wait" -> waitFor(arguments.string("text") ?: "", arguments.boolean("gone"), arguments.long("timeout") ?: 10_000)
        "app_screenshot" -> screenshot(arguments.int("maxSide") ?: 1280, arguments.string("saveTo"))
        "app_logs" -> servers.send(AgentCommand.Logs(arguments.string("since"), arguments.int("lines") ?: 200, arguments.boolean("errorsOnly")))
        "app_back" -> servers.send(AgentCommand.Back)
        "app_reload" -> servers.send(AgentCommand.Reload)
        else -> AgentResult("Unknown tool $name", failed = true)
    }

    /** Polls the screen until [text] shows (or, with [gone], stops showing). */
    private fun waitFor(text: String, gone: Boolean, timeoutMillis: Long): AgentResult {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (true) {
            val snapshot = servers.send(AgentCommand.Snapshot)
            if (snapshot.failed) return snapshot
            if (snapshot.text.contains(text, ignoreCase = true) != gone) {
                return snapshot.copy(text = (if (gone) "\"$text\" is gone" else "Found \"$text\"") + "\n\n" + snapshot.text)
            }
            if (System.currentTimeMillis() > deadline) {
                return snapshot.copy(text = "Not ${if (gone) "gone" else "found"} within $timeoutMillis ms: \"$text\"\n\n${snapshot.text}", failed = true)
            }
            Thread.sleep(400)
        }
    }

    private fun screenshot(maxSide: Int, saveTo: String?): AgentResult {
        val result = servers.send(AgentCommand.Screenshot(maxSide))
        if (saveTo == null || result.imageJpegBase64 == null) return result
        val file = Path.of(saveTo).toAbsolutePath()
        file.parent?.createDirectories()
        file.writeBytes(Base64.getDecoder().decode(result.imageJpegBase64))
        return result.copy(text = "${result.text}\nSaved to $file")
    }

    private fun toolResult(result: AgentResult) = buildJsonObject {
        put(
            "content",
            buildJsonArray {
                result.imageJpegBase64?.let { image ->
                    add(buildJsonObject { put("type", "image"); put("data", image); put("mimeType", "image/jpeg") })
                }
                add(buildJsonObject { put("type", "text"); put("text", result.text) })
            },
        )
        if (result.failed) put("isError", true)
    }

    private class Arguments(private val values: JsonObject) {
        fun string(name: String): String? = (values[name] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull
        fun boolean(name: String): Boolean = (values[name] as? JsonPrimitive)?.booleanOrNull ?: false
        fun int(name: String): Int? = (values[name] as? JsonPrimitive)?.intOrNull
        fun long(name: String): Long? = (values[name] as? JsonPrimitive)?.longOrNull

        fun targetOrNull(): AgentTarget? =
            AgentTarget(string("ref")?.removeSurrounding("[", "]"), string("tag"), string("label"))
                .takeIf { it.ref != null || it.tag != null || it.text != null }

        fun target(): AgentTarget = targetOrNull() ?: throw McpError(-32602, "Give ref, tag or label")
    }

    private class McpError(val code: Int, override val message: String) : Exception(message)

    private companion object {
        const val PROTOCOL_VERSION = "2025-06-18"

        val INSTRUCTIONS = """
            Drive the Kotlin/Compose app the developer is running in Kotlin Go on their phone.
            Start with app_status, then app_snapshot. Act with app_tap / app_type / app_scroll using a ref
            like e12 from the latest snapshot (refs change when the screen changes), a Compose testTag, or
            visible text as label. Every action returns the new snapshot. Taps and typing run the app's own handlers.
            Use app_logs for println/Log output and crashes, app_screenshot when you need pixels.
            Ask the developer before anything that sends, pays, posts or deletes real data.
        """.trimIndent()
    }
}
