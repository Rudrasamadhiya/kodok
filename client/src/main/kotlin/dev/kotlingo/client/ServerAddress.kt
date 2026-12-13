package dev.kotlingo.client

import dev.kotlingo.protocol.DEFAULT_PORT
import dev.kotlingo.protocol.PhoneBuild
import dev.kotlingo.protocol.ICON_PATH
import dev.kotlingo.protocol.INFO_PATH
import dev.kotlingo.protocol.URL_SCHEME
import dev.kotlingo.protocol.projectUrl
import dev.kotlingo.protocol.SOCKET_PATH
import dev.kotlingo.protocol.partPath
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Where a dev server runs, as typed, scanned or found: `192.168.1.5`, `192.168.1.5:8081`,
 * a `kotlingo://192.168.1.5:8081` link, or a full `http://` URL.
 */
class ServerAddress private constructor(private val base: HttpUrl) {

    val socketUrl: HttpUrl get() = base.resolve(SOCKET_PATH)!!

    fun partUrl(hash: String): HttpUrl = base.resolve(partPath(hash))!!

    val infoUrl: HttpUrl get() = base.resolve(INFO_PATH)!!
    val iconUrl: HttpUrl get() = base.resolve(ICON_PATH)!!
    fun buildUrl(build: PhoneBuild): HttpUrl = base.resolve(build.path)!!
    fun buildApkUrl(build: PhoneBuild): HttpUrl = base.resolve(build.apkPath)!!

    /** The link the dev server prints and puts in its QR code. */
    val link: String get() = projectUrl(base.host, base.port)

    /** The short form saved for next time. */
    override fun toString(): String = "${base.host}:${base.port}"

    override fun equals(other: Any?) = other is ServerAddress && other.base == base
    override fun hashCode() = base.hashCode()

    companion object {
        fun parse(input: String): ServerAddress? {
            val text = input.trim()
            if (text.isEmpty()) return null
            val http = when {
                // kotlingo:// for Kotlin Go; kotlingo+<application id>:// for that app's development build.
                text.startsWith("$URL_SCHEME://", ignoreCase = true) || text.startsWith("$URL_SCHEME+", ignoreCase = true) ->
                    "http://" + text.substringAfter("://")
                "://" in text -> text
                else -> "http://$text"
            }
            val url = http.toHttpUrlOrNull() ?: return null
            if (url.scheme != "http") return null
            // HttpUrl fills in 80 when no port is typed; the dev server's default is what's meant.
            val portTyped = ':' in text.substringAfter("://").substringBefore('/')
            return ServerAddress(
                url.newBuilder()
                    .port(if (portTyped) url.port else DEFAULT_PORT)
                    .encodedPath("/")
                    .query(null)
                    .fragment(null)
                    .build(),
            )
        }
    }
}
