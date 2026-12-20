package dev.kodok.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Phone → dev server. */
@Serializable
sealed interface ClientMessage {

    /** First message on every connection. */
    @Serializable
    @SerialName("hello")
    data class Hello(
        val protocolVersion: Int,
        /** Identifies the libraries built into this shell; loaded code must be compiled against the same set. */
        val runtimeId: String,
        val device: String,
        /** Whether this phone puts a [ServerMessage.Patch] into the running app. Older ones only load whole bundles. */
        val takesPatches: Boolean = false,
        /** The build it runs now: after a lost connection, the patches since then are enough. */
        val running: String? = null,
    ) : ClientMessage

    /** The phone needs the whole app as a [ServerMessage.BundleReady]: a patch did not go in, or the app is to start over. */
    @Serializable
    @SerialName("needWhole")
    data object NeedWhole : ClientMessage

    /** The loaded app crashed the shell; sent on the next connection so the PC terminal shows it. */
    @Serializable
    @SerialName("crash")
    data class Crash(val stackTrace: String) : ClientMessage

    /** The answer to the [ServerMessage.AgentRequest] with the same [id]. */
    @Serializable
    @SerialName("agentReply")
    data class AgentReply(val id: String, val result: AgentResult) : ClientMessage
}

/** Dev server → phone. */
@Serializable
sealed interface ServerMessage {

    @Serializable
    @SerialName("welcome")
    data class Welcome(val projectName: String) : ServerMessage

    /** The server cannot serve this shell; the phone stops reconnecting and shows [reason]. */
    @Serializable
    @SerialName("rejected")
    data class Rejected(val reason: String) : ServerMessage

    @Serializable
    @SerialName("building")
    data object Building : ServerMessage

    /**
     * The developer saved this version (`s` in kodok start): a development build keeps the code it
     * runs now as the one it runs without the PC. Only development builds are sent it.
     */
    @Serializable
    @SerialName("saveVersion")
    data object SaveVersion : ServerMessage

    /**
     * A new build of the app. Each part is fetched from [partPath] of its hash, unless the phone
     * already has it: editing code leaves the resources part, and its hash, unchanged.
     */
    @Serializable
    @SerialName("bundle")
    data class BundleReady(
        val id: String,
        val parts: List<BundlePart>,
        val buildMillis: Long,
        /** Package prefixes the bundle's own classes win in over the shell's: libraries the app brings its own version of. */
        val ownPackages: List<String> = emptyList(),
    ) : ServerMessage

    /**
     * A new build, as a change to the running app: DEX files to load on top of the code of build [onto],
     * and the class whose static `apply()` switches the app over. Only for phones that take patches.
     */
    @Serializable
    @SerialName("patch")
    data class Patch(val id: String, val onto: String, val entry: String, val parts: List<BundlePart>) : ServerMessage

    @Serializable
    @SerialName("buildFailed")
    data class BuildFailed(val diagnostics: List<Diagnostic>) : ServerMessage

    /** An AI agent's command for the app on screen; the phone answers with an [ClientMessage.AgentReply]. */
    @Serializable
    @SerialName("agentRequest")
    data class AgentRequest(val id: String, val command: AgentCommand) : ServerMessage
}

@Serializable
data class BundlePart(val kind: PartKind, val hash: String, val sizeBytes: Int)

/** Parts of one kind keep their order in a bundle: DEX files load in the order they are listed. */
@Serializable
enum class PartKind {
    /** The app's own classes: one DEX file per 65,536 methods. */
    @SerialName("dex") Dex,

    /**
     * Libraries the app uses that the shell does not carry, as DEX files. They change only when the
     * project's dependencies do, so the shell keeps them loaded across edits.
     */
    @SerialName("library") Library,

    /** The app's compiled resources, as an APK-format resource table plus files. */
    @SerialName("resources") Resources,
}

/** One compiler or tool error, with its place in the project's files when known. */
@Serializable
data class Diagnostic(
    val message: String,
    /** Path relative to the project root. */
    val file: String? = null,
    val line: Int? = null,
    val column: Int? = null,
) {
    override fun toString(): String = buildString {
        if (file != null) {
            append(file)
            if (line != null) append(':').append(line)
            if (column != null) append(':').append(column)
            append(": ")
        }
        append(message)
    }
}
