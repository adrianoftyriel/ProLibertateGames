package org.prolibertate.games.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections

/**
 * LAN play: mDNS service discovery to find the host, then a plain TCP socket
 * per client.
 *
 * NSD is used rather than a UDP broadcast ping because it works across the
 * Wi-Fi isolation settings most home routers ship with, and because Android
 * gives us the resolver for free. It is not, however, trusted to be enough:
 * see [endpoint] and [LocalNetwork] for what a phone's own hotspot does to
 * both discovery and routing, and for the way round it.
 */
class LanTransport(private val context: Context) : EndpointTransport {

    override val kind: TransportKind = TransportKind.LAN

    private val nsdManager: NsdManager
        get() = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    private val wifiManager: WifiManager
        get() = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val multicast = MulticastGuard(context)

    private var serverSocket: ServerSocket? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val _endpoint = MutableStateFlow<HostEndpoint?>(null)

    /** Where this device is listening while hosting, so it can be read out. */
    override val endpoint: StateFlow<HostEndpoint?> = _endpoint.asStateFlow()

    override fun isAvailable(): Boolean = true

    /**
     * Keeps the Wi-Fi radio properly awake for as long as there is a game on.
     *
     * Android puts the radio into power save when the screen goes off, which is
     * what a locked phone is, and a link left to it drops out from under a game
     * that is still being played. FULL_HIGH_PERF is the mode that says otherwise
     * — the deprecation notice points at LOW_LATENCY, which is the wrong one
     * here: that one only applies while the screen is on and the app is in
     * front, which is precisely the case that was never broken.
     */
    @Suppress("DEPRECATION")
    private fun holdRadio() {
        if (wifiLock?.isHeld == true) return
        val lock = wifiLock ?: runCatching {
            wifiManager.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, WIFI_LOCK_TAG)
                .also { it.setReferenceCounted(false) }
        }.getOrNull() ?: return
        wifiLock = lock
        runCatching { lock.acquire() }
    }

    private fun releaseRadio() {
        wifiLock?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        wifiLock = null
    }

    // -----------------------------------------------------------------------
    // Hosting
    // -----------------------------------------------------------------------

    override fun host(
        displayName: String,
        scope: CoroutineScope,
        purpose: HostPurpose,
    ): Flow<Connection> = callbackFlow {
        holdRadio()

        // The known port when it can be had, so that joining by hand needs an
        // address and nothing else; anything free if something already has it.
        // Created on IO with SO_REUSEADDR so re-hosting does not stumble over a
        // TIME_WAIT socket and silently fall back to a random port.
        val (server, addresses) = withContext(Dispatchers.IO) {
            val s = openServerSocket()
            s to localIpv4Addresses()
        }
        serverSocket = server
        _endpoint.value = HostEndpoint(addresses, server.localPort)

        // Advertising is mDNS, and mDNS is multicast.
        multicast.acquire()

        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "${serviceLabel(purpose)} @ $displayName"
            serviceType = SERVICE_TYPE
            port = server.localPort
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        runCatching {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }

        val acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    if (server.isClosed || !isActive) break else continue
                }
                socket.tcpNoDelay = true
                socket.keepAlive = true
                val remoteAddr = socket.inetAddress?.hostAddress ?: "unknown"
                val connection = StreamConnection(
                    peerId = "$remoteAddr:${socket.port}",
                    kind = TransportKind.LAN,
                    input = socket.getInputStream(),
                    output = socket.getOutputStream(),
                    scope = scope,
                    onClosed = { runCatching { socket.close() } },
                )
                trySend(connection)
            }
        }

        awaitClose {
            acceptJob.cancel()
            // Only what this call set up. Hosting stopped and started again
            // runs this for the old host after the new one has begun, and
            // letting it clear the shared fields would unregister the new
            // host's advertisement and blank the address it shows.
            runCatching { nsdManager.unregisterService(listener) }
            if (registrationListener === listener) registrationListener = null
            runCatching { server.close() }
            if (serverSocket === server) {
                serverSocket = null
                _endpoint.value = null
            }
        }
    }

    // -----------------------------------------------------------------------
    // Discovery
    // -----------------------------------------------------------------------

    override fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>> = callbackFlow {
        holdRadio()

        val found = Collections.synchronizedMap(linkedMapOf<String, DiscoveredHost>())

        fun publish() {
            trySend(synchronized(found) { found.values.toList() })
        }

        // Resolutions are queued one at a time: NsdManager rejects concurrent
        // resolve calls with FAILURE_ALREADY_ACTIVE on many devices.
        val pending = ArrayDeque<NsdServiceInfo>()
        var resolving = false

        fun resolveNext() {
            if (resolving) return
            val next = synchronized(pending) { pending.removeFirstOrNull() } ?: return
            resolving = true
            val resolveListener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    resolving = false
                    resolveNext()
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val address = preferredAddress(info)
                    if (address != null) {
                        val host = DiscoveredHost(
                            id = "lan:$address:${info.port}",
                            name = displayNameOf(info.serviceName),
                            kind = TransportKind.LAN,
                            address = address,
                            port = info.port,
                            purpose = purposeOf(info.serviceName),
                        )
                        synchronized(found) { found[host.id] = host }
                        publish()
                    }
                    resolving = false
                    resolveNext()
                }
            }
            @Suppress("DEPRECATION")
            runCatching { nsdManager.resolveService(next, resolveListener) }
                .onFailure {
                    resolving = false
                    resolveNext()
                }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceType?.contains("plgames") != true) return
                synchronized(pending) { pending.addLast(info) }
                resolveNext()
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                val lostName = displayNameOf(info.serviceName)
                synchronized(found) {
                    val key = found.entries.firstOrNull {
                        it.value.name == lostName || it.value.name == info.serviceName
                    }?.key
                    if (key != null) found.remove(key)
                }
                publish()
            }

            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener

        // Listening for mDNS replies needs the multicast filter held open just
        // as much as answering does.
        multicast.acquire()

        publish()
        runCatching {
            nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure { close() }

        awaitClose {
            runCatching { nsdManager.stopServiceDiscovery(listener) }
            if (discoveryListener === listener) discoveryListener = null
        }
    }

    // -----------------------------------------------------------------------
    // Joining
    // -----------------------------------------------------------------------

    override suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection =
        withContext(Dispatchers.IO) {
            holdRadio()
            val socket = connectSocket(host.address, host.port)
            socket.tcpNoDelay = true
            socket.keepAlive = true
            StreamConnection(
                peerId = host.id,
                kind = TransportKind.LAN,
                input = socket.getInputStream(),
                output = socket.getOutputStream(),
                scope = scope,
                onClosed = { runCatching { socket.close() } },
            )
        }

    /**
     * Connects to [address]:[port], first over the matching non-VPN Wi-Fi
     * [android.net.Network] (so hotspot play works when mobile data is default),
     * then falling back to the system routing table if that bound attempt fails
     * (e.g. host on another interface or reachable through a routed network).
     */
    private fun connectSocket(address: String, port: Int): Socket {
        val network = networkForTarget(context, address)
        if (network != null) {
            val bound = Socket()
            try {
                runCatching { network.bindSocket(bound) }
                bound.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
                return bound
            } catch (firstError: Exception) {
                runCatching { bound.close() }
                val fallback = Socket()
                return try {
                    bindSourceAddress(fallback, address)
                    fallback.connect(InetSocketAddress(address, port), FALLBACK_TIMEOUT_MS)
                    fallback
                } catch (_: Exception) {
                    runCatching { fallback.close() }
                    throw firstError
                }
            }
        }
        val socket = Socket()
        return try {
            bindSourceAddress(socket, address)
            socket.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
            socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun openServerSocket(): ServerSocket = runCatching {
        ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(DEFAULT_HOST_PORT))
        }
    }.getOrElse {
        ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(0))
        }
    }

    /** Prefers an IPv4 LAN address over IPv6 link-local addresses NSD may advertise first. */
    private fun preferredAddress(info: NsdServiceInfo): String? {
        val candidates: List<InetAddress> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }
        val chosen = candidates.firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?: candidates.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?: candidates.firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?: candidates.firstOrNull { !it.isLoopbackAddress }
            ?: return null
        return chosen.hostAddress
    }

    // -----------------------------------------------------------------------

    private fun stopAdvertising() {
        registrationListener?.let { runCatching { nsdManager.unregisterService(it) } }
        registrationListener = null
    }

    private fun stopDiscovery() {
        discoveryListener?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
        discoveryListener = null
    }

    override fun stop() {
        stopAdvertising()
        stopDiscovery()
        multicast.release()
        runCatching { serverSocket?.close() }
        serverSocket = null
        releaseRadio()
        _endpoint.value = null
    }

    private companion object {
        /**
         * The service name is the only thing a host says about itself before
         * anyone has connected, so what it is hosting goes in it.
         */
        const val SCOREKEEPER_LABEL = "$SERVICE_NAME Scorekeeper"

        fun serviceLabel(purpose: HostPurpose): String =
            if (purpose == HostPurpose.SCOREKEEPER) SCOREKEEPER_LABEL else SERVICE_NAME

        fun purposeOf(serviceName: String?): HostPurpose =
            if (serviceName?.startsWith("$SCOREKEEPER_LABEL @") == true) {
                HostPurpose.SCOREKEEPER
            } else {
                HostPurpose.GAME
            }

        fun displayNameOf(serviceName: String?): String {
            val raw = serviceName.orEmpty()
            return raw.substringAfter("@ ", missingDelimiterValue = raw).trim().ifBlank { raw }
        }

        const val CONNECT_TIMEOUT_MS = 5_000
        const val FALLBACK_TIMEOUT_MS = 5_000
        const val WIFI_LOCK_TAG = "ProLibertateGames:lan"
    }
}
