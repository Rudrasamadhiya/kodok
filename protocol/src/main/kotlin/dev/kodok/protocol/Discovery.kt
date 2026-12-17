package dev.kodok.protocol

import kotlinx.serialization.Serializable

/**
 * The Kodok SDK a shell carries and a dev server compiles for: one set of built-in libraries,
 * like an Expo SDK. A project runs in any shell of the same SDK.
 */
const val KODOK_SDK = 1

/** Links that open a project in the Kodok app: `kodok://192.168.1.5:8081`, printed and shown as a QR code. */
const val URL_SCHEME = "kodok"

fun projectUrl(host: String, port: Int): String = "$URL_SCHEME://$host:$port"

/** Dev servers announce themselves on the local network under this DNS-SD type, so phones list them by themselves. */
const val SERVICE_TYPE = "_kodok._tcp"

/** HTTP endpoint describing the project a dev server serves, as [ProjectInfo]. */
const val INFO_PATH = "/info"

/** HTTP endpoint serving the project's launcher icon as PNG or WebP; 404 when it has none Kodok can show. */
const val ICON_PATH = "/icon"

/**
 * The app builds the phone can ask `kodok start` for, each its own APK. [path] is the HTTP endpoint:
 * GET says how it is going, POST starts making it; [apkPath] serves the APK once ready.
 */
enum class PhoneBuild(val id: String) {
    /** The app with Kodok's dev client: runs the dev server's code, live. */
    Development("development"),

    /** The app as it will ship, minified and signed: runs alone, no PC; for testing and sharing. */
    Preview("preview");

    val path: String get() = "/$id-build"
    val apkPath: String get() = "/$id-build.apk"
}

@Serializable
data class DevBuildStatus(
    val state: State,
    /** The APK's size once ready. */
    val bytes: Long = 0,
    /** Why it failed, or why it cannot be made for this project. */
    val message: String? = null,
) {
    enum class State { None, Building, Ready, Failed, Unavailable }
}

@Serializable
data class ProjectInfo(
    val name: String,
    val sdk: Int,
    /** Whether [ICON_PATH] has an image. */
    val hasIcon: Boolean,
    /** `ready`, `building` or `failed`. */
    val build: String,
    /** The app's application id: development builds only connect to their own app's server. Null when unknown. */
    val applicationId: String? = null,
)

/**
 * A development build says it is one with a runtime id of this prefix and its application id: it
 * runs code compiled against the app's own libraries, which only `kodok start --dev-client` serves.
 */
const val DEV_CLIENT_RUNTIME_PREFIX = "dev:"
