package org.prolibertate.games.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

private fun ConnectivityManager.nonVpnNetworks(): List<Network> {
    @Suppress("DEPRECATION")
    return allNetworks.filter { network ->
        val capabilities = getNetworkCapabilities(network) ?: return@filter false
        !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }
}

/**
 * The non-VPN Wi-Fi network this device is on, internet or no internet.
 *
 * Excludes VPN networks: on Android, a VPN running over Wi-Fi carries both
 * [NetworkCapabilities.TRANSPORT_WIFI] and [NetworkCapabilities.TRANSPORT_VPN],
 * so binding a LAN socket to it routes local addresses into the VPN tunnel.
 */
fun wifiNetwork(context: Context): Network? {
    val manager = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return null
    return manager.nonVpnNetworks().firstOrNull { network ->
        manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }
}

/**
 * The best non-VPN Android [Network] for reaching [target]: first one whose
 * assigned IPv4 address is on the same /24 subnet as [target], then any
 * non-VPN Wi-Fi network.
 */
fun networkForTarget(context: Context, target: String): Network? {
    val manager = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return null
    val candidates = manager.nonVpnNetworks()
    val subnetMatch = candidates.firstOrNull { network ->
        val links = manager.getLinkProperties(network)?.linkAddresses.orEmpty()
        links.any { link ->
            val addr = link.address
            addr is Inet4Address && !addr.isLoopbackAddress &&
                sameSubnet(addr.hostAddress.orEmpty(), target)
        }
    }
    if (subnetMatch != null) return subnetMatch
    return candidates.firstOrNull { network ->
        manager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }
}

/** Binds [socket] to a local IPv4 source address on [target]'s subnet, if one exists. */
fun bindSourceAddress(socket: Socket, target: String) {
    val source = localIpv4Addresses().firstOrNull { sameSubnet(it, target) } ?: return
    runCatching { socket.bind(InetSocketAddress(InetAddress.getByName(source), 0)) }
}

/**
 * Points this socket at the network [target] is actually on, before it
 * connects.
 */
fun bindForTarget(context: Context, socket: Socket, target: String) {
    val network = networkForTarget(context, target)
    if (network != null) {
        runCatching { network.bindSocket(socket) }
        return
    }
    bindSourceAddress(socket, target)
}

/**
 * Holds the Wi-Fi chip's multicast filter open for mDNS discovery and advertising.
 */
class MulticastGuard(context: Context) {

    private val wifi = context.applicationContext
        .getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private var lock: WifiManager.MulticastLock? = null

    fun acquire() {
        if (lock != null) return
        lock = runCatching {
            wifi?.createMulticastLock("plgames-discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()
    }

    fun release() {
        runCatching { lock?.takeIf { it.isHeld }?.release() }
        lock = null
    }
}
