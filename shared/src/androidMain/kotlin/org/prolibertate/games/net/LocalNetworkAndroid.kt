package org.prolibertate.games.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/** The Wi-Fi network this device is on, internet or no internet. */
fun wifiNetwork(context: Context): Network? {
    val manager = context.applicationContext
        .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return null
    @Suppress("DEPRECATION")
    return manager.allNetworks.firstOrNull { network ->
        val capabilities = manager.getNetworkCapabilities(network)
        capabilities != null &&
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }
}

/**
 * Points this socket at the network [target] is actually on, before it
 * connects.
 */
fun bindForTarget(context: Context, socket: Socket, target: String) {
    val network = wifiNetwork(context)
    if (network != null) {
        runCatching { network.bindSocket(socket) }
        return
    }
    val source = localIpv4Addresses().firstOrNull { sameSubnet(it, target) } ?: return
    runCatching { socket.bind(InetSocketAddress(InetAddress.getByName(source), 0)) }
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
