package dev.kotlingo.client

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import dev.kotlingo.protocol.ProjectInfo
import dev.kotlingo.protocol.ProtocolJson
import dev.kotlingo.protocol.SERVICE_TYPE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex

import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.Inet4Address
import java.util.Collections
import kotlin.coroutines.resume

/** A dev server found on the local network, with what it says about its project. */
data class FoundServer(val server: ServerAddress, val info: ProjectInfo)

/**
 * Lists the dev servers announcing themselves on this Wi-Fi (`kotlingo start` does), the way Expo
 * Go lists `expo start`. Nothing to type, and no USB or wireless debugging.
 */
class LanDiscovery(context: Context, private val client: OkHttpClient) {

    private val nsd = context.getSystemService(NsdManager::class.java)

    /** A PC on several networks announces once per network; the phone reaches them all at one address. */
    private fun Map<String, FoundServer>.listed() = synchronized(this) { values.distinctBy { it.server.link } }

    /** The servers found so far, updated as they come and go, while collected. */
    fun servers(): Flow<List<FoundServer>> = callbackFlow {
        // NSD's callbacks and the refresh below both change it.
        val found = Collections.synchronizedMap(linkedMapOf<String, FoundServer>())
        // Before Android 14 NsdManager resolves one service at a time.
        val resolving = Mutex()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                launch {
                    val address = resolving.withLock { resolve(service) } ?: return@launch
                    val info = info(address) ?: return@launch
                    found[service.serviceName] = FoundServer(address, info)
                    trySend(found.listed())
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                if (found.remove(service.serviceName) != null) trySend(found.listed())
            }

            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        trySend(emptyList())
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)

        // NSD says once that a server came, but it builds, becomes ready or fails after that, and one that
        // was stopped can stay announced for minutes: each one is asked again every few seconds, and
        // dropped once it has not answered a few times in a row.
        launch {
            val misses = mutableMapOf<String, Int>()
            while (true) {
                delay(REFRESH_MILLIS)
                var changed = false
                for ((name, server) in synchronized(found) { found.toList() }) {
                    val info = info(server.server)
                    if (info == null) {
                        val missed = (misses[name] ?: 0) + 1
                        misses[name] = missed
                        if (missed >= MISSES_BEFORE_GONE && found.remove(name) != null) {
                            misses.remove(name)
                            changed = true
                        }
                    } else {
                        misses.remove(name)
                        if (info != server.info && found.replace(name, server.copy(info = info)) != null) changed = true
                    }
                }
                if (changed) trySend(found.listed())
            }
        }
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    private companion object {
        const val REFRESH_MILLIS = 2_000L
        const val MISSES_BEFORE_GONE = 3
    }

    @Suppress("DEPRECATION") // resolveService still works everywhere; its replacement needs Android 14.
    private suspend fun resolve(service: NsdServiceInfo): ServerAddress? = suspendCancellableCoroutine { continuation ->
        nsd.resolveService(
            service,
            object : NsdManager.ResolveListener {
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val host = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        resolved.hostAddresses.firstOrNull { it is Inet4Address } ?: resolved.hostAddresses.firstOrNull()
                    } else {
                        resolved.host
                    }
                    continuation.resume(host?.hostAddress?.let { ServerAddress.parse("$it:${resolved.port}") })
                }

                override fun onResolveFailed(service: NsdServiceInfo, errorCode: Int) = continuation.resume(null)
            },
        )
    }

    /** What the server at [server] says about its project; null when it is not a Kotlin Go server after all. */
    suspend fun info(server: ServerAddress): ProjectInfo? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(server.infoUrl).build()).execute().use { response ->
                if (!response.isSuccessful) null
                else ProtocolJson.decodeFromString(ProjectInfo.serializer(), response.body!!.string())
            }
        } catch (e: IOException) {
            null
        } catch (e: SerializationException) {
            null
        }
    }
}
