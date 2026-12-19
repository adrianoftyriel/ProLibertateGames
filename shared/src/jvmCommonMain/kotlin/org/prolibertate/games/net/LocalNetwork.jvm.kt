package org.prolibertate.games.net

import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * The addresses another device on the same Wi-Fi/LAN could reach this one at.
 */
actual fun localIpv4Addresses(): List<String> {
    val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }
        .getOrNull() ?: return emptyList()

    val found = mutableListOf<Pair<Int, String>>()
    for (nic in interfaces) {
        if (runCatching { !nic.isUp || nic.isLoopback }.getOrDefault(true)) continue
        for (address in nic.inetAddresses) {
            if (address !is Inet4Address || address.isLoopbackAddress) continue
            val text = address.hostAddress ?: continue
            // Tethering interfaces first, then Wi-Fi, then wired/other interfaces.
            val rank = when {
                nic.name.startsWith("ap") || nic.name.startsWith("swlan") -> 0
                nic.name.startsWith("wlan") || nic.name.startsWith("wl") -> 1
                else -> 2
            }
            found += rank to text
        }
    }
    return found.sortedBy { it.first }.map { it.second }.distinct()
}
