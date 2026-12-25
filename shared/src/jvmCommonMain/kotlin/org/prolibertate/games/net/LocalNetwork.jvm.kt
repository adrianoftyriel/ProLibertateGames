package org.prolibertate.games.net

import java.net.Inet4Address
import java.net.NetworkInterface

private val IGNORED_INTERFACE_PREFIXES = listOf(
    "tun", "tap", "wg", "tailscale", "utun", "ipsec",
    "rmnet", "ccmni", "pdp", "dummy", "p2p", "awdl", "llw",
    "docker", "br-", "veth", "virbr",
)

internal fun isReachableLanInterface(name: String): Boolean {
    val lower = name.lowercase()
    return IGNORED_INTERFACE_PREFIXES.none { lower.startsWith(it) }
}

/**
 * The addresses another device on the same Wi-Fi/LAN could reach this one at.
 *
 * Excludes VPN tunnels, cellular data interfaces, Wi-Fi Direct/P2P interfaces
 * and container bridges so the displayed address is the actual LAN/hotspot IP.
 */
actual fun localIpv4Addresses(): List<String> {
    val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }
        .getOrNull() ?: return emptyList()

    val found = mutableListOf<Pair<Int, String>>()
    for (nic in interfaces) {
        if (runCatching { !nic.isUp || nic.isLoopback }.getOrDefault(true)) continue
        if (!isReachableLanInterface(nic.name)) continue
        for (address in nic.inetAddresses) {
            if (address !is Inet4Address || address.isLoopbackAddress || address.isLinkLocalAddress) continue
            val text = address.hostAddress ?: continue
            // Tethering interfaces first, then Wi-Fi, then wired/other LAN interfaces.
            val lower = nic.name.lowercase()
            val rank = when {
                lower.startsWith("ap") || lower.startsWith("swlan") -> 0
                lower.startsWith("wlan") || lower.startsWith("wl") -> 1
                else -> 2
            }
            found += rank to text
        }
    }
    return found.sortedBy { it.first }.map { it.second }.distinct()
}
