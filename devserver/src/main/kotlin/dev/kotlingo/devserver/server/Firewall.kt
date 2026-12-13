package dev.kotlingo.devserver.server

import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.readLines

/** A firewall on this computer that turns away a phone on the Wi-Fi, and the command that lets it in. */
data class Firewall(val name: String, val allow: String)

/**
 * The Linux firewall that is on, if any. Windows asks on the first `kotlingo start`; on Linux nothing asks,
 * and a phone that works over USB (adb reverse) just never connects over Wi-Fi. EndeavourOS and openSUSE
 * turn firewalld on, some Manjaro and CachyOS editions ufw. Opening the ports needs sudo, so this only says how.
 */
fun activeFirewall(ports: IntRange): Firewall? {
    if (!System.getProperty("os.name").startsWith("Linux")) return null
    return when {
        isRunning("firewalld") ->
            Firewall("firewalld", "sudo firewall-cmd --permanent --add-port=${ports.first}-${ports.last}/tcp && sudo firewall-cmd --reload")
        ufwEnabled() -> Firewall("ufw", "sudo ufw allow ${ports.first}:${ports.last}/tcp")
        else -> null
    }
}

/** ufw's own switch, readable without sudo (`ufw status` is not). */
private fun ufwEnabled(): Boolean =
    runCatching { Path.of("/etc/ufw/ufw.conf").readLines().any { it.trim() == "ENABLED=yes" } }.getOrDefault(false)

private fun isRunning(service: String): Boolean = try {
    val process = ProcessBuilder("systemctl", "is-active", "--quiet", service).redirectErrorStream(true).start()
    if (process.waitFor(2, TimeUnit.SECONDS)) process.exitValue() == 0 else false.also { process.destroy() }
} catch (e: IOException) {
    false // No systemd.
}
