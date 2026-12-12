package dev.kotlingo.devserver.mcp

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The tools `kotlingo mcp` offers, with the JSON schema of their arguments. */
internal object Tools {

    class Tool(val name: String, private val description: String, private val properties: Map<String, Property>, private val required: List<String> = emptyList()) {
        val definition: JsonObject
            get() = buildJsonObject {
                put("name", name)
                put("description", description)
                put(
                    "inputSchema",
                    buildJsonObject {
                        put("type", "object")
                        put("properties", buildJsonObject { properties.forEach { (key, property) -> put(key, property.schema) } })
                        if (required.isNotEmpty()) put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
                    },
                )
            }
    }

    class Property(private val type: String, private val description: String, private val values: List<String> = emptyList()) {
        val schema: JsonObject
            get() = buildJsonObject {
                put("type", type)
                put("description", description)
                if (values.isNotEmpty()) put("enum", buildJsonArray { values.forEach { add(JsonPrimitive(it)) } })
            }
    }

    private val target = mapOf(
        "ref" to Property("string", "Element ref from the latest app_snapshot, like e12 (most reliable)"),
        "tag" to Property("string", "Compose Modifier.testTag of the element"),
        "label" to Property("string", "Visible text or content description of the element"),
    )

    val all = listOf(
        Tool("app_status", "Which project, phone and build are connected; build errors if the last build failed.", emptyMap()),
        Tool("app_snapshot", "Outline of what the app shows: one line per element with its ref, role, text, tag and state.", emptyMap()),
        Tool(
            "app_tap", "Tap (or long-press) an element; runs its click handler. Returns the new snapshot.",
            target + ("long" to Property("boolean", "Long-press instead of a tap")),
        ),
        Tool(
            "app_type", "Put text into an input (replaces its text unless append). Returns the new snapshot.",
            target + mapOf(
                "text" to Property("string", "The text to enter"),
                "append" to Property("boolean", "Keep the current text and add to it"),
                "submit" to Property("boolean", "Then run the field's IME action (Done, Search, Send)"),
            ),
            required = listOf("text"),
        ),
        Tool(
            "app_scroll", "Scroll a list or page; without a target, the largest scrollable area. Returns the new snapshot.",
            target + ("direction" to Property("string", "Where to reveal content", listOf("down", "up", "left", "right", "top", "bottom"))),
            required = listOf("direction"),
        ),
        Tool(
            "app_wait", "Wait until text appears on screen (or disappears with gone), for loading and network results.",
            mapOf(
                "text" to Property("string", "Text to wait for (case-insensitive, contains)"),
                "gone" to Property("boolean", "Wait for the text to disappear instead"),
                "timeout" to Property("integer", "Milliseconds before giving up (default 10000)"),
            ),
            required = listOf("text"),
        ),
        Tool(
            "app_screenshot", "JPEG of the app's screen.",
            mapOf(
                "maxSide" to Property("integer", "Longest side in pixels (default 1280)"),
                "saveTo" to Property("string", "Also save the JPEG to this file path"),
            ),
        ),
        Tool(
            "app_logs", "The app's log lines (println, Log.*, exceptions). Pass since from the previous call to get only new lines.",
            mapOf(
                "since" to Property("string", "The time the previous app_logs call returned"),
                "lines" to Property("integer", "At most this many lines (default 200)"),
                "errorsOnly" to Property("boolean", "Only warnings and errors"),
            ),
        ),
        Tool("app_back", "Press back: closes a dialog or goes to the previous screen.", emptyMap()),
        Tool("app_reload", "Start the app over from its current build, with fresh state.", emptyMap()),
    )
}
