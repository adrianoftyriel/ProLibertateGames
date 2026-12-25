package org.prolibertate.games.net

import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.prolibertate.games.platform.AtomicFlag
import org.prolibertate.games.platform.IoDispatcher
import platform.Foundation.NSData
import platform.Foundation.NSNetService
import platform.Foundation.NSNetServiceBrowser
import platform.Foundation.NSNetServiceBrowserDelegateProtocol
import platform.Foundation.NSNetServiceDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.AF_INET
import platform.posix.close
import platform.posix.sockaddr
import platform.posix.sockaddr_in

/**
 * iOS LAN transport: Bonjour through `NSNetService` for advertising and
 * finding hosts, plain TCP through POSIX sockets for the links. Wire-compatible
 * with Android's [LanTransport] and the desktop's DesktopLanTransport: the same
 * service type and naming, the same port, newline-delimited JSON.
 *
 * Bonjour objects live on the main run loop, which is where their delegates
 * are called; sockets block on [IoDispatcher].
 */
class IosLanTransport : EndpointTransport {

    override val kind: TransportKind = TransportKind.LAN

    private val _endpoint = MutableStateFlow<HostEndpoint?>(null)
    override val endpoint: StateFlow<HostEndpoint?> = _endpoint.asStateFlow()

    private var hosting: Job? = null
    private var service: NSNetService? = null
    private var browser: NSNetServiceBrowser? = null

    // Bonjour holds its delegates weakly; these keep them alive.
    private var browserDelegate: BrowserDelegate? = null
    private var resolver: Resolver? = null

    override fun isAvailable(): Boolean = true

    override fun host(
        displayName: String,
        scope: CoroutineScope,
        purpose: HostPurpose,
    ): Flow<Connection> = callbackFlow {
        val listener = listenTcp(DEFAULT_HOST_PORT) ?: listenTcp(0)
            ?: throw IllegalStateException("Could not open a port to host on")
        val port = boundPort(listener)
        _endpoint.value = HostEndpoint(localIpv4Addresses(), port)

        // The accept loop owns the listening socket and closes it when it ends,
        // so it is never closed under a poll that is still using it.
        val listenerClosed = AtomicFlag(false)
        fun closeListener() {
            if (listenerClosed.compareAndSet(false, true)) close(listener)
        }
        val acceptJob = scope.launch(IoDispatcher) {
            while (isActive) {
                val accepted = try {
                    acceptWithin(listener, ACCEPT_POLL_MS)
                } catch (_: Exception) {
                    break
                } ?: continue
                trySend(SocketConnection(peerId = "${accepted.address}:${accepted.fd}", fd = accepted.fd, scope = scope))
            }
        }
        acceptJob.invokeOnCompletion { closeListener() }
        hosting = acceptJob

        val netService = withContext(Dispatchers.Main) {
            NSNetService(
                domain = BONJOUR_DOMAIN,
                type = BONJOUR_TYPE,
                name = "${serviceLabel(purpose)} @ $displayName",
                port = port,
            ).also { it.publish() }
        }
        service = netService

        awaitClose {
            acceptJob.cancel()
            dispatch_async(dispatch_get_main_queue()) { netService.stop() }
            if (service === netService) service = null
            if (hosting === acceptJob) {
                hosting = null
                _endpoint.value = null
            }
        }
    }

    override fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>> = callbackFlow {
        // Touched only on the main thread, where Bonjour calls back.
        val found = linkedMapOf<String, DiscoveredHost>()
        val pending = mutableListOf<NSNetService>()
        fun publish() {
            trySend(found.values.toList())
        }

        val onResolved = Resolver { resolved ->
            pending.remove(resolved)
            val address = ipv4AddressOf(resolved) ?: return@Resolver
            val name = resolved.name
            val host = DiscoveredHost(
                id = "lan:$address:${resolved.port}",
                name = name.substringAfter("@ ").trim().ifBlank { name },
                kind = TransportKind.LAN,
                address = address,
                port = resolved.port.toInt(),
                purpose = purposeOf(name),
            )
            found[host.id] = host
            publish()
        }
        val delegate = BrowserDelegate(
            onFound = { candidate ->
                pending += candidate
                candidate.delegate = onResolved
                candidate.resolveWithTimeout(RESOLVE_TIMEOUT_S)
            },
            onRemoved = { gone ->
                val key = found.entries.firstOrNull {
                    gone.name.endsWith("@ ${it.value.name}") || it.value.name == gone.name
                }?.key
                if (key != null) found.remove(key)
                publish()
            },
        )
        resolver = onResolved
        browserDelegate = delegate
        publish()

        val search = withContext(Dispatchers.Main) {
            NSNetServiceBrowser().also {
                it.delegate = delegate
                it.searchForServicesOfType(BONJOUR_TYPE, inDomain = BONJOUR_DOMAIN)
            }
        }
        browser = search

        awaitClose {
            dispatch_async(dispatch_get_main_queue()) {
                search.stop()
                pending.forEach { it.stop() }
                pending.clear()
            }
            if (browser === search) browser = null
            if (browserDelegate === delegate) browserDelegate = null
            if (resolver === onResolved) resolver = null
        }
    }

    override suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection =
        withContext(IoDispatcher) {
            val fd = connectTcp(host.address, host.port, CONNECT_TIMEOUT_MS)
            SocketConnection(peerId = host.id, fd = fd, scope = scope)
        }

    override fun stop() {
        hosting?.cancel()
        hosting = null
        val published = service
        val searching = browser
        service = null
        browser = null
        browserDelegate = null
        resolver = null
        dispatch_async(dispatch_get_main_queue()) {
            published?.stop()
            searching?.stop()
        }
        _endpoint.value = null
    }

    /** The first IPv4 address a resolved service carries. */
    private fun ipv4AddressOf(service: NSNetService): String? =
        service.addresses.orEmpty().firstNotNullOfOrNull { entry ->
            val data = entry as? NSData ?: return@firstNotNullOfOrNull null
            val bytes = data.bytes ?: return@firstNotNullOfOrNull null
            if (bytes.reinterpret<sockaddr>().pointed.sa_family.toInt() != AF_INET) return@firstNotNullOfOrNull null
            ipv4Text(bytes.reinterpret<sockaddr_in>().pointed.sin_addr.s_addr)
                .takeUnless { it.startsWith("127.") }
        }

    private class BrowserDelegate(
        private val onFound: (NSNetService) -> Unit,
        private val onRemoved: (NSNetService) -> Unit,
    ) : NSObject(), NSNetServiceBrowserDelegateProtocol {

        @ObjCSignatureOverride
        override fun netServiceBrowser(
            browser: NSNetServiceBrowser,
            didFindService: NSNetService,
            moreComing: Boolean,
        ) = onFound(didFindService)

        @ObjCSignatureOverride
        override fun netServiceBrowser(
            browser: NSNetServiceBrowser,
            didRemoveService: NSNetService,
            moreComing: Boolean,
        ) = onRemoved(didRemoveService)
    }

    private class Resolver(
        private val onResolved: (NSNetService) -> Unit,
    ) : NSObject(), NSNetServiceDelegateProtocol {
        override fun netServiceDidResolveAddress(sender: NSNetService) = onResolved(sender)
    }

    private companion object {
        /** Bonjour wants the type fully qualified, trailing dot and all. */
        const val BONJOUR_TYPE = "$SERVICE_TYPE."
        const val BONJOUR_DOMAIN = "local."
        const val SCOREKEEPER_LABEL = "$SERVICE_NAME Scorekeeper"
        const val CONNECT_TIMEOUT_MS = 8_000
        const val ACCEPT_POLL_MS = 250
        const val RESOLVE_TIMEOUT_S = 5.0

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
