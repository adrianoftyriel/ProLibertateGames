package org.prolibertate.games.net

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
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

/**
 * Desktop LAN transport: JmDNS mDNS service discovery/advertising plus plain TCP sockets,
 * wire-compatible with Android's [LanTransport].
 */
class DesktopLanTransport : EndpointTransport {

    override val kind: TransportKind = TransportKind.LAN

    private var serverSocket: ServerSocket? = null
    private var jmdns: JmDNS? = null
    private var serviceInfo: ServiceInfo? = null
    private var serviceListener: ServiceListener? = null

    private val _endpoint = MutableStateFlow<HostEndpoint?>(null)
    override val endpoint: StateFlow<HostEndpoint?> = _endpoint.asStateFlow()

    override fun isAvailable(): Boolean = true

    override fun host(
        displayName: String,
        scope: CoroutineScope,
        purpose: HostPurpose,
    ): Flow<Connection> = callbackFlow {
        val (server, addresses) = withContext(Dispatchers.IO) {
            val s = runCatching {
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
            s to localIpv4Addresses()
        }
        serverSocket = server
        _endpoint.value = HostEndpoint(addresses, server.localPort)

        val mdns = createJmDns()
        val info = ServiceInfo.create(
            JMDNS_SERVICE_TYPE,
            "${serviceLabel(purpose)} @ $displayName",
            server.localPort,
            "ProLibertateGames",
        )
        jmdns = mdns
        serviceInfo = info
        scope.launch(Dispatchers.IO) {
            runCatching { mdns?.registerService(info) }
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
            runCatching { mdns?.unregisterService(info) }
            runCatching { mdns?.close() }
            if (jmdns === mdns) jmdns = null
            if (serviceInfo === info) serviceInfo = null
            runCatching { server.close() }
            if (serverSocket === server) {
                serverSocket = null
                _endpoint.value = null
            }
        }
    }

    override fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>> = callbackFlow {
        val found = Collections.synchronizedMap(linkedMapOf<String, DiscoveredHost>())
        fun publish() {
            trySend(synchronized(found) { found.values.toList() })
        }

        val mdns = createJmDns()
        jmdns = mdns

        val listener = object : ServiceListener {
            override fun serviceAdded(event: ServiceEvent) {
                runCatching { mdns?.requestServiceInfo(event.type, event.name, true) }
            }

            override fun serviceRemoved(event: ServiceEvent) {
                synchronized(found) {
                    val key = found.entries.firstOrNull {
                        event.name.endsWith("@ ${it.value.name}") || it.value.name == event.name
                    }?.key
                    if (key != null) found.remove(key)
                }
                publish()
            }

            override fun serviceResolved(event: ServiceEvent) {
                val info = event.info ?: return
                val address = info.inet4Addresses.firstOrNull { !it.isLoopbackAddress }?.hostAddress
                    ?: info.inetAddresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
                    ?: return
                val host = DiscoveredHost(
                    id = "lan:$address:${info.port}",
                    name = info.name.substringAfter("@ ").trim().ifBlank { info.name },
                    kind = TransportKind.LAN,
                    address = address,
                    port = info.port,
                    purpose = purposeOf(info.name),
                )
                synchronized(found) { found[host.id] = host }
                publish()
            }
        }
        serviceListener = listener
        publish()

        scope.launch(Dispatchers.IO) {
            runCatching { mdns?.addServiceListener(JMDNS_SERVICE_TYPE, listener) }
        }

        awaitClose {
            runCatching { mdns?.removeServiceListener(JMDNS_SERVICE_TYPE, listener) }
            runCatching { mdns?.close() }
            if (serviceListener === listener) serviceListener = null
            if (jmdns === mdns) jmdns = null
        }
    }

    override suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection =
        withContext(Dispatchers.IO) {
            val source = localIpv4Addresses().firstOrNull { sameSubnet(it, host.address) }
            val socket = if (source != null) {
                val bound = Socket()
                try {
                    runCatching { bound.bind(InetSocketAddress(InetAddress.getByName(source), 0)) }
                    bound.connect(InetSocketAddress(host.address, host.port), CONNECT_TIMEOUT_MS)
                    bound
                } catch (firstError: Exception) {
                    runCatching { bound.close() }
                    val fallback = Socket()
                    try {
                        fallback.connect(InetSocketAddress(host.address, host.port), CONNECT_TIMEOUT_MS)
                        fallback
                    } catch (_: Exception) {
                        runCatching { fallback.close() }
                        throw firstError
                    }
                }
            } else {
                Socket().also { s ->
                    try {
                        s.connect(InetSocketAddress(host.address, host.port), CONNECT_TIMEOUT_MS)
                    } catch (e: Exception) {
                        runCatching { s.close() }
                        throw e
                    }
                }
            }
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

    override fun stop() {
        val mdns = jmdns
        serviceListener?.let { listener ->
            runCatching { mdns?.removeServiceListener(JMDNS_SERVICE_TYPE, listener) }
        }
        serviceListener = null
        serviceInfo?.let { info ->
            runCatching { mdns?.unregisterService(info) }
        }
        serviceInfo = null
        runCatching { mdns?.close() }
        jmdns = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _endpoint.value = null
    }

    private fun createJmDns(): JmDNS? = runCatching {
        val addr = localIpv4Addresses().firstOrNull()?.let { InetAddress.getByName(it) }
        if (addr != null) JmDNS.create(addr) else JmDNS.create()
    }.getOrNull()

    private companion object {
        const val JMDNS_SERVICE_TYPE = "$SERVICE_TYPE.local."
        const val SCOREKEEPER_LABEL = "$SERVICE_NAME Scorekeeper"
        const val CONNECT_TIMEOUT_MS = 8_000

        fun serviceLabel(purpose: HostPurpose): String =
            if (purpose == HostPurpose.SCOREKEEPER) SCOREKEEPER_LABEL else SERVICE_NAME

        fun purposeOf(serviceName: String?): HostPurpose =
            if (serviceName?.startsWith("$SCOREKEEPER_LABEL @") == true) {
                HostPurpose.SCOREKEEPER
            } else {
                HostPurpose.GAME
            }
    }
}
