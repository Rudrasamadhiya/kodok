package dev.kotlingo.devserver.server

import dev.kotlingo.devserver.Console
import dev.kotlingo.protocol.KOTLINGO_SDK
import dev.kotlingo.protocol.SERVICE_TYPE
import java.io.IOException
import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

/**
 * Announces the dev server on each local network over multicast DNS, so the Kotlin Go app lists it
 * under "On this network" without anyone typing an address.
 */
internal class LanAnnouncer(private val projectName: String, private val port: Int) : AutoCloseable {

    private val announcers = mutableListOf<JmDNS>()

    /** Starts announcing on [addresses]; a network that refuses multicast is skipped. */
    fun start(addresses: List<LanAddress>) {
        addresses.forEach { address ->
            try {
                val dns = JmDNS.create(InetAddress.getByName(address.ip), "kotlingo-${address.ip.replace('.', '-')}")
                dns.registerService(
                    ServiceInfo.create("$SERVICE_TYPE.local.", projectName, port, 0, 0, mapOf("sdk" to KOTLINGO_SDK.toString())),
                )
                announcers += dns
            } catch (e: IOException) {
                Console.info("Not announced on ${address.ip}: ${e.message}")
            }
        }
    }

    override fun close() {
        announcers.forEach { runCatching { it.close() } }
    }
}
