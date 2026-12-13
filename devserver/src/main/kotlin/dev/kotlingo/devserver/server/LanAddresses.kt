package dev.kotlingo.devserver.server

import java.net.Inet4Address
import java.net.NetworkInterface

/** A local-network address the phone can reach this PC on, with the adapter it belongs to. */
data class LanAddress(val ip: String, val adapter: String)

/** Private IPv4 addresses of the network adapters that are up (Wi-Fi, Ethernet, hotspot), likeliest first. */
fun lanAddresses(): List<LanAddress> =
    NetworkInterface.networkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { adapter ->
            adapter.inetAddresses().toList()
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .map { LanAddress(it.hostAddress, adapter.displayName) }
        }
        // Real Wi-Fi and Ethernet before virtual adapters (hotspots, VMs, containers, VPNs): the first one goes in the QR code.
        .sortedBy { isVirtualAdapter(it.adapter) }

/**
 * Whether [adapter] is not the Wi-Fi or Ethernet a phone shares. Windows names adapters by what they are
 * ("Hyper-V Virtual Ethernet Adapter"); Linux and macOS by kind and number, as docker0 or utun3. Docker's
 * 172.17.0.1 in the QR code is a phone that never connects over Wi-Fi.
 */
internal fun isVirtualAdapter(adapter: String): Boolean =
    WINDOWS_VIRTUAL.any { adapter.contains(it, ignoreCase = true) } || UNIX_VIRTUAL.any { adapter.startsWith(it) }

private val WINDOWS_VIRTUAL = listOf("virtual", "direct", "vmware", "hyper-v", "vethernet", "loopback")

private val UNIX_VIRTUAL = listOf(
    "docker", "br-", "veth", "podman", "cni", "flannel", "lxc", "lxd", // containers
    "virbr", "vboxnet", "vmnet", // virtual machines
    "tun", "tap", "wg", "zt", "tailscale", "utun", "ham", // VPNs
    "bridge", "awdl", "llw", "anpi", // macOS: Internet Sharing, AirDrop and Apple's own links
)
