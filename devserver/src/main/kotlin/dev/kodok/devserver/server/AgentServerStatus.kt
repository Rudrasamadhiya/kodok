package dev.kodok.devserver.server

import kotlinx.serialization.Serializable

/** What `GET /agent` tells `kodok mcp`: which project this server runs, and who is connected. */
@Serializable
data class AgentServerStatus(
    val project: String,
    /** The project folder, for `kodok mcp` to pick the server of the project it was started in. */
    val root: String,
    /** Phones with the app open, the one commands go to last. */
    val devices: List<String>,
    /** `ready`, `building`, or `failed:` followed by the errors, one per line. */
    val build: String,
)
