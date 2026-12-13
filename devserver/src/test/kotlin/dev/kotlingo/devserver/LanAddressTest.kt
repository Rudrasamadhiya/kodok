package dev.kotlingo.devserver

import dev.kotlingo.devserver.server.isVirtualAdapter
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LanAddressTest {

    @Test
    fun wifiAndEthernetGoInTheQrCode() {
        listOf("wlan0", "wlp2s0", "wlo1", "eth0", "enp3s0", "eno1", "en0", "Intel(R) Wi-Fi 6 AX201 160MHz", "Realtek PCIe GbE Family Controller")
            .forEach { assertFalse(isVirtualAdapter(it), it) }
    }

    @Test
    fun containersMachinesAndVpnsComeLast() {
        listOf("docker0", "br-3f2a9c1d", "virbr0", "veth12ab", "vboxnet0", "tailscale0", "wg0", "utun3", "bridge100", "Hyper-V Virtual Ethernet Adapter")
            .forEach { assertTrue(isVirtualAdapter(it), it) }
    }
}
