package dev.kotlingo.devserver.server

import java.net.Inet4Address
import java.net.NetworkInterface

/** A local-network address the phone can reach this PC on, with the adapter it belongs to. */
data class LanAddress(val ip: String, val adapter: String)

/** Private IPv4 addresses of the network adapters that are up (Wi-Fi, Ethernet, hotspot). */
fun lanAddresses(): List<LanAddress> =
    NetworkInterface.networkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { adapter ->
            adapter.inetAddresses().toList()
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .map { LanAddress(it.hostAddress, adapter.displayName) }
        }
