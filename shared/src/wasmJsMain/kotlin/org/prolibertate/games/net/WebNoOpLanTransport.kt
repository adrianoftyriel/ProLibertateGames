package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Web placeholder for [EndpointTransport]. Browsers cannot open raw TCP
 * sockets or advertise mDNS, so LAN hosting/discovery reports unavailable and
 * online multiplayer runs over WebSockets instead.
 */
class WebUnavailableLanTransport : EndpointTransport {
    override val kind: TransportKind = TransportKind.LAN
    private val _endpoint = MutableStateFlow<HostEndpoint?>(null)
    override val endpoint: StateFlow<HostEndpoint?> = _endpoint.asStateFlow()

    override fun isAvailable(): Boolean = false

    override fun host(
        displayName: String,
        scope: CoroutineScope,
        purpose: HostPurpose,
    ): Flow<Connection> = emptyFlow()

    override fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>> = emptyFlow()

    override suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection {
        error("Direct LAN transport is not supported in web browsers.")
    }

    override fun stop() = Unit
}
