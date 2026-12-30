package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class TransportKind(val label: String) {
    LAN("Wi-Fi"),
    ONLINE("Online"),
}

/** What a host is hosting, so a phone looking for one sort is not shown the other. */
enum class HostPurpose { GAME, SCOREKEEPER }

/**
 * A host someone could join, found by one of the transports. [address] is
 * transport-specific: an IP for LAN.
 */
data class DiscoveredHost(
    val id: String,
    val name: String,
    val kind: TransportKind,
    val address: String,
    val port: Int = 0,
    val purpose: HostPurpose = HostPurpose.GAME,
)

/**
 * Where a host is listening, for reading out loud.
 *
 * Discovery is not always possible — a phone sharing its own hotspot does not
 * reliably advertise over the tethering interface, whatever the other end does
 * — so a host has to be able to say where it is in a form somebody can type
 * into the other phone.
 */
data class HostEndpoint(val addresses: List<String>, val port: Int) {
    /** The one to read out, tethering address first. */
    val primary: String? get() = addresses.firstOrNull()?.let { "$it:$port" }
}

/**
 * The port a host listens on when it can have it.
 *
 * Fixed rather than assigned by the system, so that joining by hand is typing
 * an address and not an address and a five-digit number. A host that finds it
 * taken falls back to whatever it is given and says so.
 */
const val DEFAULT_HOST_PORT = 47_654

/**
 * One peer-to-peer link carrying [NetMessage]s.
 *
 * A transport ends up with a plain byte link, so the framing and
 * serialisation live in [LineConnection] rather than in each transport.
 */
interface Connection : AutoCloseable {
    val peerId: String
    val kind: TransportKind
    val incoming: SharedFlow<NetMessage>
    suspend fun send(message: NetMessage)
    val isOpen: Boolean
}

/**
 * A table that can be handed a replacement for a link it was given.
 *
 * A dropped link is not the end of a game — the position is untouched and the
 * player is still sitting there — so the lobby, which owns the sockets and goes
 * on listening for the whole match, reconnects and passes the new link through
 * this. Narrow on purpose: the lobby has no business knowing what game is being
 * played on the other side of it.
 */
interface LinkRebinder {

    /** Host: [connection] is the seat's link from now on. */
    fun rebindPeer(seat: Int, connection: Connection)

    /** Client: [connection] is the way to the host from now on. */
    fun rebindHostLink(connection: Connection)
}

/**
 * Discovery and connection setup. Everything after the handshake is transport
 * independent, so a lobby accepts players without caring how they arrived.
 */
interface Transport {

    val kind: TransportKind

    /** Whether the radio exists and is usable right now. */
    fun isAvailable(): Boolean

    /** Starts advertising and emits each client that connects. */
    fun host(
        displayName: String,
        scope: CoroutineScope,
        purpose: HostPurpose = HostPurpose.GAME,
    ): Flow<Connection>

    /** Emits the current list of visible hosts as it changes. */
    fun discover(scope: CoroutineScope): Flow<List<DiscoveredHost>>

    suspend fun join(host: DiscoveredHost, scope: CoroutineScope): Connection

    fun stop()
}

/** A [Transport] that exposes the host's reachable addresses while hosting. */
interface EndpointTransport : Transport {
    val endpoint: StateFlow<HostEndpoint?>
}
