package dev.kotlingo.devserver.server

import dev.kotlingo.protocol.AgentCommand
import dev.kotlingo.protocol.AgentResult
import dev.kotlingo.protocol.ClientMessage
import dev.kotlingo.protocol.ServerMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds

/**
 * Passes an AI agent's commands to the phone showing the app, and the phone's answers back.
 * With several phones connected, the one that connected last gets the commands.
 */
class AgentRelay {

    /** A connected phone; [send] writes to its WebSocket. */
    class Phone(val device: String, internal val send: suspend (ServerMessage) -> Unit)

    private val phones = CopyOnWriteArrayList<Phone>()
    private val pending = ConcurrentHashMap<String, CompletableDeferred<AgentResult>>()

    val devices: List<String> get() = phones.map { it.device }

    fun connected(phone: Phone) {
        phones += phone
    }

    fun disconnected(phone: Phone) {
        phones -= phone
    }

    fun replied(reply: ClientMessage.AgentReply) {
        pending.remove(reply.id)?.complete(reply.result)
    }

    suspend fun request(command: AgentCommand): AgentResult {
        val phone = phones.lastOrNull()
            ?: return AgentResult("No phone has this app open. Open it in the Kotlin Go app with the address `kotlingo start` printed.", failed = true)
        val id = UUID.randomUUID().toString()
        val answer = CompletableDeferred<AgentResult>().also { pending[id] = it }
        return try {
            phone.send(ServerMessage.AgentRequest(id, command))
            withTimeoutOrNull(TIMEOUT) { answer.await() }
                ?: AgentResult("${phone.device} did not answer within ${TIMEOUT.inWholeSeconds} s; is the app in front?", failed = true)
        } finally {
            pending.remove(id)
        }
    }

    private companion object {
        val TIMEOUT = 30.seconds
    }
}
