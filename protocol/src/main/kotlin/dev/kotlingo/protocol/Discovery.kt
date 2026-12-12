package dev.kotlingo.protocol

import kotlinx.serialization.Serializable

/**
 * The Kotlin Go SDK a shell carries and a dev server compiles for: one set of built-in libraries,
 * like an Expo SDK. A project runs in any shell of the same SDK.
 */
const val KOTLINGO_SDK = 1

/** Links that open a project in the Kotlin Go app: `kotlingo://192.168.1.5:8081`, printed and shown as a QR code. */
const val URL_SCHEME = "kotlingo"

fun projectUrl(host: String, port: Int): String = "$URL_SCHEME://$host:$port"

/** Dev servers announce themselves on the local network under this DNS-SD type, so phones list them by themselves. */
const val SERVICE_TYPE = "_kotlingo._tcp"

/** HTTP endpoint describing the project a dev server serves, as [ProjectInfo]. */
const val INFO_PATH = "/info"

/** HTTP endpoint serving the project's launcher icon as PNG or WebP; 404 when it has none Kotlin Go can show. */
const val ICON_PATH = "/icon"

@Serializable
data class ProjectInfo(
    val name: String,
    val sdk: Int,
    /** Whether [ICON_PATH] has an image. */
    val hasIcon: Boolean,
    /** `ready`, `building` or `failed`. */
    val build: String,
)

/**
 * A development build says it is one with a runtime id of this prefix and its application id: it
 * runs code compiled against the app's own libraries, which only `kotlingo start --dev-client` serves.
 */
const val DEV_CLIENT_RUNTIME_PREFIX = "dev:"
