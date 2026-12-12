package dev.kotlingo.protocol

import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** Bumped whenever a message changes shape; the server refuses shells that speak another version. */
const val PROTOCOL_VERSION = 4

const val DEFAULT_PORT = 8081

/** Dev servers take the first free port from [DEFAULT_PORT] among this many; `kotlingo mcp` looks there. */
const val PORT_SEARCH = 20

/** WebSocket endpoint: build events and agent requests go server → phone; hello, crash reports and agent replies come back. */
const val SOCKET_PATH = "/ws"

/** HTTP endpoint serving one bundle part by its content hash. */
fun partPath(hash: String): String = "/parts/$hash"

/**
 * The class the dev server generates around the project's entry function,
 * and the shell instantiates after loading a bundle.
 */
const val ENTRY_CLASS = "dev.kotlingo.generated.Entry"

/**
 * Resource package id of loaded apps. The shell's own resources (and its libraries') use 0x7f,
 * so a loaded app's resources live in their own package and can never replace the shell's.
 */
const val APP_RESOURCE_PACKAGE_ID = 0x80

val ProtocolJson: Json = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Parts are named by the SHA-256 of their bytes: the same bytes are never sent twice, and the phone can verify what it got. */
fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
