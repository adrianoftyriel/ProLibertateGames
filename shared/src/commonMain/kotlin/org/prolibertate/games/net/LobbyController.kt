package org.prolibertate.games.net

import org.prolibertate.games.game.engine.defaultSeatName
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.AppText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.platform.AtomicFlag
import org.prolibertate.games.platform.generateSecureToken

/**
 * The pre-game lobby.
 *
 * The host advertises on every available transport at once — from the seat
 * list's point of view a peer is a peer, whichever one it arrived on. Seats
 * start filled with AI and are handed over to people as they join, which is
 * what makes "AI, humans, or any combination" fall out for free: whatever is
 * still AI when the host starts, stays AI.
 */
class LobbyController(
    private val lan: EndpointTransport,
    private val scope: CoroutineScope,
) {

    data class State(
        val hosting: Boolean = false,
        val joining: Boolean = false,
        val connecting: Boolean = false,
        val connected: Boolean = false,
        val gameId: String? = null,
        val optionsJson: String = "{}",
        val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
        val hostName: String = "",
        val seats: List<PlayerSlot> = emptyList(),
        val discovered: List<DiscoveredHost> = emptyList(),
        /** Where this device is listening while hosting, for reading out. */
        val endpoint: HostEndpoint? = null,
        val message: String? = null,
        val started: TableConfig? = null,
        /** Guest's assigned seat index, provided privately in [Welcome]. */
        val mySeat: Int? = null,
    )

    val transports: List<Transport> = listOf(lan)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Peer id -> live connection, for every seated remote player. */
    private val connections = linkedMapOf<String, Connection>()
    /** Seat index -> secret rejoin token issued privately in [Welcome]. */
    private val seatRejoinTokens = linkedMapOf<Int, String>()
    private var clientLink: Connection? = null
    private var clientJob: Job? = null
    private var joinJob: Job? = null
    private val jobs = mutableListOf<Job>()

    /**
     * Where this device joined, so it can find its way back.
     *
     * The host goes on listening on the same port for as long as it is hosting,
     * which is the whole match, so a guest that has lost its link can dial the
     * address it already knows rather than go round discovery again.
     */
    private var joinedHost: DiscoveredHost? = null
    private var joinedName: String = ""
    private var joinedPeerId: String = ""
    private var joinedRejoinToken: String? = null
    private val reconnecting = AtomicFlag(false)

    /**
     * The table currently being played, if any, so a replaced link can be given
     * to it. Set by the match screen for as long as it is on screen.
     */
    var rebinder: LinkRebinder? = null

    val hostConnections: List<Connection> get() = connections.values.toList()
    val clientConnection: Connection? get() = clientLink

    fun availableTransports(): List<Transport> = transports.filter { it.isAvailable() }

    // -----------------------------------------------------------------------
    // Hosting
    // -----------------------------------------------------------------------

    fun startHosting(
        gameId: String,
        optionsJson: String,
        hostName: String,
        seatCount: Int,
        teamOf: (Int) -> Int,
        aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    ) {
        stop()
        val seats = (0 until seatCount).map { seat ->
            PlayerSlot(
                seat = seat,
                name = if (seat == 0) hostName else defaultSeatName(gameId, seat, teamOf(seat)),
                kind = if (seat == 0) PlayerKind.HUMAN_LOCAL else PlayerKind.AI,
                team = teamOf(seat),
            )
        }
        _state.value = State(
            hosting = true,
            gameId = gameId,
            optionsJson = optionsJson,
            aiDifficulty = aiDifficulty,
            hostName = hostName,
            seats = seats,
            message = AppText.get(Str.net_waiting_players),
        )

        for (transport in availableTransports()) {
            jobs += scope.launch {
                transport.host(hostName, scope).collect { connection ->
                    onClientConnected(connection)
                }
            }
        }

        // Discovery is not guaranteed — a phone sharing its own hotspot cannot
        // be relied on to advertise over the tethering interface — so where the
        // host is listening is put on its screen to be read out.
        jobs += scope.launch {
            lan.endpoint.collect { endpoint ->
                _state.value = _state.value.copy(endpoint = endpoint)
            }
        }
    }

    private fun onClientConnected(connection: Connection) {
        jobs += scope.launch {
            connection.incoming.collect { message ->
                if (message !is Hello) return@collect
                if (message.purpose != PURPOSE_GAME) {
                    connection.send(
                        Welcome(
                            hostName = _state.value.hostName,
                            gameId = _state.value.gameId.orEmpty(),
                            accepted = false,
                            reason = REASON_NOT_SCORE_SHEET,
                        )
                    )
                    connection.close()
                    return@collect
                }
                if (message.protocol != PROTOCOL_VERSION) {
                    connection.send(
                        Welcome(
                            hostName = _state.value.hostName,
                            gameId = _state.value.gameId.orEmpty(),
                            accepted = false,
                            reason = REASON_VERSION,
                        )
                    )
                    connection.close()
                    return@collect
                }
                seatPlayer(connection, message)
            }
        }
    }

    /** Gives an arriving player the first seat still held by the computer. */
    private suspend fun seatPlayer(connection: Connection, hello: Hello) {
        val current = _state.value
        val seats = current.seats.toMutableList()

        // A device the table already knows is not somebody new asking for a
        // seat: it is a player whose link went away — a phone locked long
        // enough for the radio to drop it is the usual way — coming back to the
        // one it already has. Seating it again would find no free seat and turn
        // it away from its own game, so it is put back where it was.
        // Only a player holding the private rejoin token issued in Welcome may reclaim a seat.
        // Matching by peerId alone would allow another guest to hijack a seat.
        val suppliedToken = hello.rejoinToken?.takeIf { it.isNotBlank() }
        val returningSeat = if (suppliedToken != null) {
            seatRejoinTokens.entries.firstOrNull { constantTimeEquals(it.value, suppliedToken) }?.key
        } else {
            null
        }
        val returning = if (returningSeat != null) {
            seats.indexOfFirst { it.seat == returningSeat && it.kind != PlayerKind.AI }
        } else {
            -1
        }
        if (returning >= 0) {
            val slot = seats[returning]
            val stale = slot.peerId?.let { connections.remove(it) }
            seats[returning] = slot.copy(
                name = hello.displayName,
                kind = PlayerKind.HUMAN_REMOTE,
                peerId = connection.peerId,
            )
            connections[connection.peerId] = connection
            if (stale != null && stale !== connection) runCatching { stale.close() }
            _state.value = current.copy(
                seats = seats,
                message = AppText.get(Str.net_player_back, hello.displayName),
            )
            connection.send(
                Welcome(
                    hostName = current.hostName,
                    gameId = current.gameId.orEmpty(),
                    accepted = true,
                    yourSeat = slot.seat,
                    rejoinToken = suppliedToken,
                ),
            )
            broadcastLobby()
            // A match already under way keeps the seat and the position it is
            // sitting in. Only the link is new.
            rebinder?.rebindPeer(slot.seat, connection)
            return
        }

        val index = seats.indexOfFirst { it.kind == PlayerKind.AI }
        if (index < 0) {
            connection.send(
                Welcome(current.hostName, current.gameId.orEmpty(), accepted = false, reason = REASON_TABLE_FULL)
            )
            connection.close()
            return
        }

        val assignedSeat = seats[index].seat
        val issuedToken = generateSecureToken()
        seatRejoinTokens[assignedSeat] = issuedToken
        seats[index] = seats[index].copy(
            name = hello.displayName,
            kind = PlayerKind.HUMAN_REMOTE,
            peerId = connection.peerId,
            deviceId = hello.peerId,
        )
        connections[connection.peerId] = connection
        _state.value = current.copy(
            seats = seats,
            message = AppText.get(Str.net_player_joined, hello.displayName, connection.kind.label),
        )

        connection.send(
            Welcome(
                hostName = current.hostName,
                gameId = current.gameId.orEmpty(),
                accepted = true,
                yourSeat = assignedSeat,
                rejoinToken = issuedToken,
            ),
        )
        broadcastLobby()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    private suspend fun broadcastLobby() {
        val current = _state.value
        val update = LobbyUpdate(
            gameId = current.gameId.orEmpty(),
            // Never broadcast deviceIds to guests; each guest receives yourSeat privately in Welcome.
            seats = current.seats.map { it.copy(deviceId = null) },
            optionsJson = current.optionsJson,
            hostName = current.hostName,
        )
        connections.values.forEach { it.send(update) }
    }

    /** Host: lock the table in and tell everyone to build the same match. */
    fun startMatch(seed: Long): TableConfig {
        val current = _state.value
        val config = TableConfig(
            gameId = current.gameId.orEmpty(),
            seats = current.seats,
            optionsJson = current.optionsJson,
            seed = seed,
            aiDifficulty = current.aiDifficulty,
        )
        val clientConfig = config.copy(
            seed = 0L,
            seats = config.seats.map { it.copy(deviceId = null) },
        )
        scope.launch { connections.values.forEach { it.send(StartGame(clientConfig)) } }
        _state.value = current.copy(started = config)
        return config
    }

    /** Replaces a seat's occupant — used by the host to swap a person for AI. */
    fun setSeatKind(seat: Int, kind: PlayerKind, name: String? = null) {
        val current = _state.value
        val seats = current.seats.toMutableList()
        if (seat !in seats.indices) return
        if (kind == PlayerKind.AI) {
            seatRejoinTokens.remove(seats[seat].seat)
        }
        seats[seat] = seats[seat].copy(
            kind = kind,
            name = name ?: seats[seat].name,
            peerId = if (kind == PlayerKind.AI) null else seats[seat].peerId,
            // A dropped player must stop claiming the seat, or it would still
            // recognise itself in it when the table starts.
            deviceId = if (kind == PlayerKind.AI) null else seats[seat].deviceId,
        )
        _state.value = current.copy(seats = seats)
        scope.launch { broadcastLobby() }
    }

    // -----------------------------------------------------------------------
    // Joining
    // -----------------------------------------------------------------------

    fun startDiscovery() {
        stop()
        _state.value = State(joining = true, message = AppText.get(Str.net_looking_games))
        for (transport in availableTransports()) {
            jobs += scope.launch {
                transport.discover(scope).collect { found ->
                    // Score sheets are joined from the Scorekeeper, not from here.
                    val hosts = found.filter { it.purpose == HostPurpose.GAME }
                    val others = _state.value.discovered.filter { it.kind != transport.kind }
                    _state.value = _state.value.copy(discovered = others + hosts)
                }
            }
        }
    }

    /**
     * Joins a host from an invite link, pasted invite message, or address
     * somebody typed in.
     *
     * The way in when discovery cannot work (such as over a phone's hotspot) or
     * when a player received a shared invite link.
     */
    fun joinAt(typed: String, displayName: String, peerId: String) {
        val invite = parseGameInvite(typed)
        if (invite == null) {
            _state.value = _state.value.copy(
                message = AppText.get(Str.net_bad_address),
            )
            return
        }
        joinInvite(invite, displayName, peerId)
    }

    /** Joins the hosted game described by [invite]. */
    fun joinInvite(invite: GameInvite, displayName: String, peerId: String) {
        val label = invite.hostName?.takeIf { it.isNotBlank() } ?: invite.address
        join(
            host = DiscoveredHost(
                id = "lan:${invite.address}:${invite.port}",
                name = label,
                kind = TransportKind.LAN,
                address = invite.address,
                port = invite.port,
            ),
            displayName = displayName,
            peerId = peerId,
        )
    }

    fun join(host: DiscoveredHost, displayName: String, peerId: String) {
        joinJob?.cancel()
        joinJob = scope.launch {
            _state.value = _state.value.copy(
                connecting = true,
                connected = false,
                message = AppText.get(Str.net_connecting_to, host.name),
            )
            joinedHost = host
            joinedName = displayName
            joinedPeerId = peerId
            joinedRejoinToken = null
            _state.value = _state.value.copy(mySeat = null)
            val connection = dial(host) ?: return@launch
            attachClientLink(connection)
        }
    }

    private suspend fun dial(host: DiscoveredHost): Connection? {
        val transport = transports.firstOrNull { it.kind == host.kind } ?: run {
            _state.value = _state.value.copy(connecting = false)
            return null
        }
        return runCatching { transport.join(host, scope) }.getOrElse { error ->
            _state.value = _state.value.copy(
                connecting = false,
                message = AppText.get(Str.net_connect_failed, error.message.orEmpty()),
            )
            null
        }
    }

    /**
     * Starts reading [connection] as this device's way to the host, and
     * introduces itself on it.
     *
     * [Hello] is sent from inside [onSubscription] so the reply cannot arrive
     * before this collector is attached, and retried until the host answers in
     * case the host had not yet attached its lobby collector when TCP accepted.
     *
     * Any previous reader is stopped first: collecting a connection's messages
     * never ends on its own, so a link that has been replaced would otherwise
     * leave its collector behind writing into the same lobby state.
     */
    private suspend fun attachClientLink(connection: Connection) {
        clientJob?.cancel()
        clientLink?.let { old -> if (old !== connection) runCatching { old.close() } }
        clientLink = connection
        val hello = Hello(
            peerId = joinedPeerId,
            displayName = joinedName,
            rejoinToken = joinedRejoinToken,
        )
        clientJob = scope.launch {
            var welcomed = false
            val retryJob = launch {
                var tries = 0
                while (isActive && !welcomed && connection.isOpen && tries++ < HELLO_TRIES) {
                    delay(HELLO_RETRY_MILLIS)
                    if (!welcomed && connection.isOpen) connection.send(hello)
                }
                if (!welcomed && connection.isOpen && isActive) {
                    _state.value = _state.value.copy(
                        connecting = false,
                        message = AppText.get(Str.net_connect_failed, "timed out waiting for host"),
                    )
                    connection.close()
                }
            }
            try {
                connection.incoming
                    .onSubscription { connection.send(hello) }
                    .collect { message ->
                        when (message) {
                            is Welcome -> {
                                welcomed = true
                                retryJob.cancel()
                                _state.value = if (message.accepted) {
                                    message.rejoinToken?.takeIf { it.isNotBlank() }?.let { joinedRejoinToken = it }
                                    _state.value.copy(
                                        connecting = false,
                                        connected = true,
                                        gameId = message.gameId,
                                        hostName = message.hostName,
                                        mySeat = message.yourSeat ?: _state.value.mySeat,
                                        message = AppText.get(Str.net_joined_waiting, message.hostName),
                                    )
                                } else {
                                    _state.value.copy(
                                        connecting = false,
                                        message = message.reason?.let { localizedReason(it) } ?: AppText.get(Str.net_host_declined),
                                    )
                                }
                            }

                            is LobbyUpdate -> {
                                welcomed = true
                                retryJob.cancel()
                                _state.value = _state.value.copy(
                                    connecting = false,
                                    seats = message.seats,
                                    gameId = message.gameId,
                                    optionsJson = message.optionsJson,
                                    hostName = message.hostName,
                                )
                            }

                            is StartGame -> {
                                welcomed = true
                                retryJob.cancel()
                                _state.value = _state.value.copy(
                                    connecting = false,
                                    started = message.config,
                                )
                            }

                            is Bye -> {
                                welcomed = true
                                retryJob.cancel()
                                _state.value = _state.value.copy(
                                    connecting = false,
                                    connected = false,
                                    message = AppText.get(Str.net_host_left),
                                )
                                // A link that has gone is worth replacing while there is
                                // still a table to come back to. In its own job, because
                                // taking the new link into use stops this one.
                                if (rebinder != null) jobs += scope.launch { reconnect() }
                            }

                            else -> Unit
                        }
                    }
            } finally {
                retryJob.cancel()
            }
        }
    }

    /**
     * Client: makes sure there is still a way to the host, and asks for the
     * table again.
     *
     * Called when the app comes back to the front. A phone that was locked when
     * its turn came round has missed whatever the host pushed in the meantime —
     * a client draws nothing but what it was sent — and may have lost the link
     * entirely while the radio was down, in which case there is no point asking
     * politely and it dials again instead.
     *
     * Costs nothing when nothing is wrong: a live link is sent one [Resync],
     * and the answer is the state it already has.
     */
    fun restoreLink() {
        if (joinedHost == null) return
        jobs += scope.launch {
            val live = clientLink
            if (live != null && live.isOpen) live.send(Resync) else reconnect()
        }
    }

    /**
     * Dials the host again and hands the new link to whatever is being played.
     *
     * One attempt at a time: the link can be found to be gone twice over — the
     * reader announcing it and the screen coming back both arrive at the same
     * conclusion — and two dials would leave the host holding two links for one
     * seat, having closed the one actually in use.
     */
    private suspend fun reconnect() {
        val host = joinedHost ?: return
        if (!reconnecting.compareAndSet(false, true)) return
        try {
            repeat(RECONNECT_ATTEMPTS) { attempt ->
                if (attempt > 0) delay(RECONNECT_BACKOFF_MILLIS * attempt)
                if (clientLink?.isOpen == true) return
                val connection = dial(host)
                if (connection != null) {
                    // Hello first and rebind second, in that order: the host has
                    // to have put this device back in its seat before it can
                    // answer the table's resync with anything.
                    attachClientLink(connection)
                    rebinder?.rebindHostLink(connection)
                    return
                }
            }
            _state.value = _state.value.copy(message = AppText.get(Str.net_reconnect_failed, host.name))
        } finally {
            reconnecting.set(false)
        }
    }

    fun clearStarted() {
        _state.value = _state.value.copy(started = null)
    }

    fun stop() {
        joinJob?.cancel()
        joinJob = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        clientJob?.cancel()
        clientJob = null
        connections.values.forEach { runCatching { it.close() } }
        connections.clear()
        seatRejoinTokens.clear()
        runCatching { clientLink?.close() }
        clientLink = null
        // Nothing left to get back to, and nothing left to hand a link to.
        joinedHost = null
        joinedName = ""
        joinedPeerId = ""
        joinedRejoinToken = null
        rebinder = null
        transports.forEach { runCatching { it.stop() } }
        _state.value = State()
    }

    private companion object {
        /**
         * Enough to ride out a radio that has not finished waking up, and few
         * enough that a host which is genuinely gone is reported as gone rather
         * than dialled at forever.
         */
        const val RECONNECT_ATTEMPTS = 4
        const val RECONNECT_BACKOFF_MILLIS = 750L
        const val HELLO_RETRY_MILLIS = 500L
        const val HELLO_TRIES = 12
    }
}

// Refusal reasons travel over the wire as plain English text (the Welcome and
// Rejected messages carry a free-form string, and changing that would break an
// older peer). They stay English on the wire; the receiving end looks them up
// here so the player reads them in their own language. An unknown reason, such
// as one from a newer host, is shown as it came.
internal const val REASON_NOT_SCORE_SHEET = "That is a game, not a score sheet."
internal const val REASON_VERSION = "Different app version — update both devices."
internal const val REASON_TABLE_FULL = "The table is full."
internal const val REASON_NOT_SEATED = "You are not seated at this table."
internal const val REASON_UNREADABLE_MOVE = "Unreadable move."
internal const val REASON_NOT_YOUR_TURN = "It is not your turn."
internal const val REASON_ILLEGAL_MOVE = "That move is not legal."

/** The words for a refusal reason received from a peer, in the current language. */
fun localizedReason(reason: String): String = when (reason) {
    REASON_NOT_SCORE_SHEET -> AppText.get(Str.net_reason_not_score_sheet)
    REASON_VERSION -> AppText.get(Str.net_reason_version)
    REASON_TABLE_FULL -> AppText.get(Str.net_reason_table_full)
    REASON_NOT_SEATED -> AppText.get(Str.net_reason_not_seated)
    REASON_UNREADABLE_MOVE -> AppText.get(Str.net_reason_unreadable_move)
    REASON_NOT_YOUR_TURN -> AppText.get(Str.net_reason_not_your_turn)
    REASON_ILLEGAL_MOVE -> AppText.get(Str.net_reason_illegal_move)
    else -> reason
}
