package dev.kotlingo.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What an AI agent asks the app on the phone to do, through `kotlingo mcp` and the dev server.
 * The phone acts on the app's Compose semantics, so taps and typing run the app's own handlers.
 */
@Serializable
sealed interface AgentCommand {

    /** Device, project, build and connection state. */
    @Serializable
    @SerialName("status")
    data object Status : AgentCommand

    /** An outline of what is on screen, each element with a ref like `e12` to act on. */
    @Serializable
    @SerialName("snapshot")
    data object Snapshot : AgentCommand

    @Serializable
    @SerialName("tap")
    data class Tap(val target: AgentTarget, val long: Boolean = false) : AgentCommand

    /** Puts [text] into an input, replacing what is there unless [append]; [submit] runs its IME action. */
    @Serializable
    @SerialName("type")
    data class Type(val target: AgentTarget, val text: String, val append: Boolean = false, val submit: Boolean = false) : AgentCommand

    /** Scrolls [target], or the largest scrollable area when it is null. */
    @Serializable
    @SerialName("scroll")
    data class Scroll(val direction: ScrollDirection, val target: AgentTarget? = null) : AgentCommand

    @Serializable
    @SerialName("screenshot")
    data class Screenshot(val maxSide: Int = 1280) : AgentCommand

    /** The app's log lines, after [since] (a time the previous call returned) or the last [lines]. */
    @Serializable
    @SerialName("logs")
    data class Logs(val since: String? = null, val lines: Int = 200, val errorsOnly: Boolean = false) : AgentCommand

    /** The system back gesture. */
    @Serializable
    @SerialName("back")
    data object Back : AgentCommand

    /** Starts the app over from its current build: fresh screens, fresh ViewModels. */
    @Serializable
    @SerialName("reload")
    data object Reload : AgentCommand
}

/** An element on screen: by [ref] from a snapshot, by Compose `testTag`, or by visible [text] or label. */
@Serializable
data class AgentTarget(val ref: String? = null, val tag: String? = null, val text: String? = null) {
    override fun toString(): String = ref?.let { "[$it]" } ?: tag?.let { "tag \"$it\"" } ?: "\"$text\""
}

@Serializable
enum class ScrollDirection {
    @SerialName("down") Down,
    @SerialName("up") Up,
    @SerialName("left") Left,
    @SerialName("right") Right,
    @SerialName("top") Top,
    @SerialName("bottom") Bottom,
}

/** The phone's answer: text for the agent, a JPEG for screenshots, [failed] when it could not do it. */
@Serializable
data class AgentResult(val text: String, val imageJpegBase64: String? = null, val failed: Boolean = false)

/** HTTP endpoint of the dev server: GET for its status, POST an [AgentCommand] for an [AgentResult]. */
const val AGENT_PATH = "/agent"
