package dev.kodok.client

import dev.kodok.protocol.ClientMessage
import dev.kodok.protocol.ProtocolJson
import dev.kodok.protocol.ServerMessage
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

sealed interface ConnectionEvent {
    /** Hello was sent; [send] talks back to the server on this connection. */
    class Opened(val send: (ClientMessage) -> Unit) : ConnectionEvent
    data class Received(val message: ServerMessage) : ConnectionEvent
    data class Lost(val reason: String) : ConnectionEvent
}

/**
 * A connection to the dev server that keeps coming back: when it drops, it reconnects
 * with backoff until the collector stops collecting.
 */
class DevServerConnection(
    private val client: OkHttpClient,
    private val address: ServerAddress,
    /** Asked for each time it connects: it says what runs on the phone by then. */
    private val hello: () -> ClientMessage.Hello,
) {
    fun events(): Flow<ConnectionEvent> = flow {
        var failures = 0
        while (true) {
            session().collect { event ->
                if (event is ConnectionEvent.Opened) failures = 0
                emit(event)
            }
            failures++
            delay(backoff(failures))
        }
    }

    /** One WebSocket, from opening to its end. */
    private fun session(): Flow<ConnectionEvent> = callbackFlow {
        val request = Request.Builder().url(address.socketUrl).build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.sendMessage(hello())
                trySend(ConnectionEvent.Opened { webSocket.sendMessage(it) })
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    trySend(ConnectionEvent.Received(ProtocolJson.decodeFromString(ServerMessage.serializer(), text)))
                } catch (_: SerializationException) {
                    // A message from a newer server: skipping it keeps older shells working.
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                trySend(ConnectionEvent.Lost(reason.ifEmpty { "Connection closed" }))
                channel.close()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // Something answered, but not a dev server: another program, or kodok sharing an APK.
                val reason = if (response != null) {
                    "Something other than kodok start answers there (HTTP ${response.code}). " +
                        "Use the link kodok start prints."
                } else if (t is ConnectException || t is SocketTimeoutException || t is NoRouteToHostException) {
                    "Nothing answers there. Is kodok start running, with the PC on this Wi-Fi?"
                } else {
                    t.message ?: t.javaClass.simpleName
                }
                trySend(ConnectionEvent.Lost(reason))
                channel.close()
            }
        })
        awaitClose { socket.cancel() }
    }

    private fun WebSocket.sendMessage(message: ClientMessage) {
        send(ProtocolJson.encodeToString(ClientMessage.serializer(), message))
    }

    private companion object {
        val FIRST_RETRY = 500.milliseconds
        val MAX_RETRY = 5.seconds

        /** 0.5 s, 1 s, 2 s, 4 s, then every 5 s. */
        fun backoff(failures: Int): Duration =
            (FIRST_RETRY * (1 shl min(failures - 1, 4))).coerceAtMost(MAX_RETRY)
    }
}
