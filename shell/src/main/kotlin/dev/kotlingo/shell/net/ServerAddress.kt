package dev.kotlingo.shell.net

import dev.kotlingo.protocol.DEFAULT_PORT
import dev.kotlingo.protocol.SOCKET_PATH
import dev.kotlingo.protocol.partPath
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where the dev server runs, as typed by the developer: `192.168.1.5`, `192.168.1.5:8081` or a full `http://` URL. */
class ServerAddress private constructor(private val base: HttpUrl) {

    val socketUrl: HttpUrl get() = base.resolve(SOCKET_PATH)!!

    fun partUrl(hash: String): HttpUrl = base.resolve(partPath(hash))!!

    /** The short form shown in the app and saved for next time. */
    override fun toString(): String = "${base.host}:${base.port}"

    override fun equals(other: Any?) = other is ServerAddress && other.base == base
    override fun hashCode() = base.hashCode()

    companion object {
        fun parse(input: String): ServerAddress? {
            val text = input.trim()
            if (text.isEmpty()) return null
            val url = (if ("://" in text) text else "http://$text").toHttpUrlOrNull() ?: return null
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
