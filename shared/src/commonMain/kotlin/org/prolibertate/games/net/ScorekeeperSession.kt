package org.prolibertate.games.net

import org.prolibertate.games.i18n.Str

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.score.ScoreSheet
import org.prolibertate.games.score.SheetOp
import org.prolibertate.games.score.SheetReplica
import kotlin.concurrent.Volatile
import org.prolibertate.games.platform.withLock
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.generateSecureToken
import org.prolibertate.games.platform.AtomicFlag
import org.prolibertate.games.platform.CopyOnWriteList

/**
 * One score sheet shared between several devices, in either of two roles.
 *
 * As HOST this device owns the sheet. Everybody's changes — its own and its
 * guests' — are applied to it here, in the order they arrive, and the result is
 * sent back out. As GUEST it holds what the host last sent, with its own
 * unacknowledged changes laid on top (see [SheetReplica]), and sends changes
 * rather than sheets.
 *
 * A guest is not let in on its own say-so. Its [Hello] lands in [State.requests]
 * and waits there until somebody on the host answers it with [allow] or [deny];
 * nothing the guest sends in the meantime is looked at. A device that has already
 * been let in is let back in without asking again, because a phone that was
 * locked for a minute is not a new person.
 *
 * All the state is changed synchronously, under one lock, and the messages that
 * follow from it are queued and sent in order by one coroutine. The first half
 * is what lets a keystroke show on screen the moment it is typed; the second is
 * what stops a guest being sent a sheet before it has been sent its welcome.
 */
class ScorekeeperSession(
    private val transport: Transport,
    private val endpoint: StateFlow<HostEndpoint?>,
    private val scope: CoroutineScope,
    /** Identifies this device across reconnects, so a returning guest is recognised. */
    private val deviceId: String,
) {

    enum class Role { NONE, HOST, GUEST }

    /** A guest the host has let in. [online] is false while its link is down. */
    data class Guest(val id: String, val name: String, val online: Boolean)

    /** Somebody asking to be let in. */
    data class Request(val id: String, val name: String)

    data class State(
        val role: Role = Role.NONE,
        val hostName: String = "",
        /** The sheet being shared: the host's own, or a guest's view of it. */
        val sheet: ScoreSheet = ScoreSheet(),
        /** Guest: let in, and the link to the host is up. */
        val connected: Boolean = false,
        /** Guest: asked to join and not yet answered. */
        val awaiting: Boolean = false,
        /** Guest: turned away, or removed. Nothing will be retried. */
        val refused: Boolean = false,
        val guests: List<Guest> = emptyList(),
        val requests: List<Request> = emptyList(),
        val searching: Boolean = false,
        val discovered: List<DiscoveredHost> = emptyList(),
        /** Host: where this device is listening, for reading out. */
        val endpoint: HostEndpoint? = null,
        /**
         * Host: links accepted, and hellos read off them. For telling "nobody
         * reached this phone" from "they reached it and were not understood",
         * which look the same from the other end.
         */
        val connections: Int = 0,
        val hellos: Int = 0,
        val message: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val lock = PlatformLock()
    private val jobs = CopyOnWriteList<Job>()
    private var discoveryJob: Job? = null

    /** Everything that goes out, in order. See the class comment. */
    private val outbox = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch {
            for (task in outbox) runCatching { task() }
        }
    }

    private fun enqueue(connection: Connection, message: NetMessage) {
        outbox.trySend { connection.send(message) }
    }

    private fun enqueueClose(connection: Connection) {
        outbox.trySend { connection.close() }
    }

    // -----------------------------------------------------------------------
    // Host
    // -----------------------------------------------------------------------

    /** A guest that has been let in. Its [connection] is null while the link is down. */
    private class HostLink(
        val deviceId: String,
        var name: String,
        var connection: Connection?,
        /** Secret token required to reclaim this seat on reconnect. */
        val rejoinToken: String,
        /** The last change from this guest, on this link, that has been applied. */
        var lastSeq: Int = 0,
    )

    private val admitted = linkedMapOf<String, HostLink>()
    private val waiting = linkedMapOf<String, Pair<String, Connection>>()
    private var hostSheet = ScoreSheet()
    private var revision = 0
    private var hostName = ""

    /** Starts sharing [sheet] with whoever is allowed to join. */
    fun startHosting(name: String, sheet: ScoreSheet) {
        stop()
        lock.withLock {
            hostName = name
            hostSheet = sheet
            revision = 0
            _state.value = State(
                role = Role.HOST,
                hostName = name,
                sheet = sheet,
                endpoint = endpoint.value,
                message = AppText.get(Str.score_s_waiting_others),
            )
        }
        jobs += scope.launch {
            transport.host(name, scope, HostPurpose.SCOREKEEPER).collect { connection ->
                listenToGuest(connection)
            }
        }
        jobs += scope.launch {
            endpoint.collect { where -> _state.update { it.copy(endpoint = where) } }
        }
    }

    private fun listenToGuest(connection: Connection) {
        _state.update { it.copy(connections = it.connections + 1) }
        jobs += scope.launch {
            connection.incoming.collect { message ->
                lock.withLock { onHostMessage(connection, message) }
            }
        }
    }

    private fun linkFor(connection: Connection): HostLink? =
        admitted.values.firstOrNull { it.connection === connection }

    private fun onHostMessage(connection: Connection, message: NetMessage) {
        if (_state.value.role != Role.HOST) return
        when (message) {
            is Hello -> onHello(connection, message)

            is SheetEdit -> {
                val link = linkFor(connection) ?: return
                // A change already applied is answered rather than applied twice.
                if (message.seq > link.lastSeq) {
                    link.lastSeq = message.seq
                    val next = message.op.applyTo(hostSheet)
                    if (next != hostSheet) {
                        hostSheet = next
                        revision++
                    }
                }
                broadcast()
            }

            is Resync -> linkFor(connection)?.let { sendSheet(it) }

            is Bye -> {
                val link = linkFor(connection)
                if (link != null) {
                    link.connection = null
                    publishHost(AppText.get(Str.score_s_lost_connection, link.name))
                } else {
                    val gone = waiting.filterValues { it.second === connection }.keys
                    if (gone.isNotEmpty()) {
                        gone.toList().forEach { waiting.remove(it) }
                        publishHost(null)
                    }
                }
            }

            else -> Unit
        }
    }

    private fun onHello(connection: Connection, hello: Hello) {
        _state.update { it.copy(hellos = it.hellos + 1) }
        val refusal = when {
            hello.purpose != PURPOSE_SCOREKEEPER -> REASON_NOT_SHEET
            hello.protocol != PROTOCOL_VERSION -> REASON_VERSION
            else -> null
        }
        if (refusal != null) {
            enqueue(connection, Welcome(hostName, "", accepted = false, reason = refusal))
            enqueueClose(connection)
            return
        }

        val suppliedToken = hello.rejoinToken?.takeIf { it.isNotBlank() }
        val known = if (suppliedToken != null) {
            admitted.values.firstOrNull { constantTimeEquals(it.rejoinToken, suppliedToken) }
        } else {
            null
        }
        if (known != null) {
            val stale = known.connection
            if (stale != null && stale !== connection) enqueueClose(stale)
            if (known.connection !== connection) known.lastSeq = 0
            known.connection = connection
            known.name = hello.displayName
            enqueue(connection, Welcome(hostName, "", accepted = true, rejoinToken = known.rejoinToken))
            sendSheet(known)
            publishHost(AppText.get(Str.score_s_is_back, known.name))
            return
        }

        if (admitted.size >= MAX_GUESTS) {
            enqueue(connection, Welcome(hostName, "", accepted = false, reason = REASON_FULL))
            enqueueClose(connection)
            return
        }

        // Repeated Hellos from the same socket before admission should not create duplicate rows.
        val existingWaiting = waiting.entries.firstOrNull { it.value.second === connection }
        if (existingWaiting != null) {
            waiting[existingWaiting.key] = hello.displayName to connection
            return
        }
        // Do not let another peer overwrite/close an existing pending requester by spoofing peerId.
        val requestKey = if (waiting.containsKey(hello.peerId)) "${hello.peerId}:${generateSecureToken().take(8)}" else hello.peerId
        waiting[requestKey] = hello.displayName to connection
        publishHost(AppText.get(Str.score_s_wants_join, hello.displayName))
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].code xor b[i].code)
        return diff == 0
    }

    /** Host: lets a waiting guest in. */
    fun allow(requestId: String) = lock.withLock {
        val (name, connection) = waiting.remove(requestId) ?: return@withLock
        val token = generateSecureToken()
        val link = HostLink(requestId, name, connection, token)
        admitted[requestId] = link
        enqueue(connection, Welcome(hostName, "", accepted = true, rejoinToken = token))
        sendSheet(link)
        publishHost(AppText.get(Str.score_s_joined, name))
    }

    /** Host: turns a waiting guest away. */
    fun deny(requestId: String) = lock.withLock {
        val (name, connection) = waiting.remove(requestId) ?: return@withLock
        enqueue(connection, Welcome(hostName, "", accepted = false, reason = REASON_DECLINED))
        enqueueClose(connection)
        publishHost(AppText.get(Str.score_s_turned_away, name))
    }

    /** Host: takes a guest who was let in back out. They are asked again if they return. */
    fun remove(guestId: String) = lock.withLock {
        val link = admitted.remove(guestId) ?: return@withLock
        link.connection?.let {
            enqueue(it, Welcome(hostName, "", accepted = false, reason = REASON_REMOVED))
            enqueueClose(it)
        }
        publishHost(AppText.get(Str.score_s_was_removed, link.name))
    }

    private fun sendSheet(link: HostLink) {
        link.connection?.let { enqueue(it, SheetState(revision, hostSheet, link.lastSeq)) }
    }

    private fun broadcast() {
        admitted.values.forEach { sendSheet(it) }
        publishHost(_state.value.message)
    }

    private fun publishHost(message: String?) {
        _state.update {
            it.copy(
                sheet = hostSheet,
                guests = admitted.values.map { g -> Guest(g.deviceId, g.name, g.connection != null) },
                requests = waiting.map { (id, entry) -> Request(id, entry.first) },
                message = message,
            )
        }
    }

    // -----------------------------------------------------------------------
    // Guest
    // -----------------------------------------------------------------------

    private val replica = SheetReplica()
    private var link: Connection? = null
    private var linkJob: Job? = null
    private var joined: DiscoveredHost? = null
    private var joinedName = ""
    private var joinedRejoinToken: String? = null
    @Volatile
    private var heardBack = false
    private var refused = false
    private val reconnecting = AtomicFlag(false)

    /** Starts looking for sheets being shared nearby. */
    fun startDiscovery() {
        stop()
        _state.value = State(searching = true, message = AppText.get(Str.score_s_looking))
        discoveryJob = scope.launch {
            transport.discover(scope).collect { found ->
                val sheets = found.filter { it.purpose == HostPurpose.SCOREKEEPER }
                _state.update { it.copy(discovered = sheets) }
            }
        }
    }

    /** Joins a host at an address somebody typed in, as [LobbyController.joinAt] does. */
    fun joinAt(typed: String, name: String) {
        val parsed = parseManualAddress(typed)
        if (parsed == null) {
            _state.update { it.copy(message = AppText.get(Str.score_s_bad_address)) }
            return
        }
        join(
            DiscoveredHost(
                id = "lan:${parsed.address}:${parsed.port}",
                name = parsed.address,
                kind = TransportKind.LAN,
                address = parsed.address,
                port = parsed.port,
                purpose = HostPurpose.SCOREKEEPER,
            ),
            name,
        )
    }

    fun join(host: DiscoveredHost, name: String) {
        discoveryJob?.cancel()
        discoveryJob = null
        lock.withLock {
            joined = host
            joinedName = name
            joinedRejoinToken = null
            heardBack = false
            refused = false
            replica.reset()
            _state.value = State(
                role = Role.GUEST,
                hostName = host.name,
                awaiting = true,
                message = AppText.get(Str.score_s_connecting, host.name),
            )
        }
        jobs += scope.launch {
            val connection = dial(host)
            if (connection == null) {
                // Back to the list, with the reason on it.
                val why = _state.value.message
                startDiscovery()
                _state.update { it.copy(message = why) }
                return@launch
            }
            attach(connection)
        }
    }

    private suspend fun dial(host: DiscoveredHost): Connection? =
        runCatching { transport.join(host, scope) }.getOrElse { error ->
            _state.update { it.copy(message = AppText.get(Str.score_s_couldnt_connect, error.message.orEmpty())) }
            null
        }

    /**
     * Starts reading [connection] as the way to the host, and introduces this
     * device on it.
     *
     * The hello is sent from inside the subscription, so it cannot leave before
     * anything is listening for the answer. It is then repeated until the host
     * has said something, because a host that has only just accepted the link
     * may not be listening yet either, and a hello nobody heard is a guest
     * waiting for an answer to a question that was never asked.
     */
    private fun attach(connection: Connection) {
        lock.withLock {
            linkJob?.cancel()
            link?.let { old -> if (old !== connection) enqueueClose(old) }
            link = connection
            heardBack = false
            replica.reset()
            _state.update { it.copy(message = AppText.get(Str.score_s_waiting_answer, it.hostName)) }
        }
        val hello = Hello(
            peerId = deviceId,
            displayName = joinedName,
            purpose = PURPOSE_SCOREKEEPER,
            rejoinToken = joinedRejoinToken,
        )
        linkJob = scope.launch {
            launch {
                var tries = 0
                while (isActive && !heardBack && connection.isOpen && tries++ < HELLO_TRIES) {
                    delay(HELLO_RETRY_MILLIS)
                    if (!heardBack && connection.isOpen) connection.send(hello)
                }
            }
            connection.incoming
                .onSubscription { connection.send(hello) }
                .collect { message -> lock.withLock { onGuestMessage(connection, message) } }
        }
    }

    private fun onGuestMessage(connection: Connection, message: NetMessage) {
        if (connection !== link || _state.value.role != Role.GUEST) return
        when (message) {
            is Welcome -> {
                heardBack = true
                if (message.accepted) {
                    message.rejoinToken?.takeIf { it.isNotBlank() }?.let { joinedRejoinToken = it }
                    _state.update {
                        it.copy(
                            hostName = message.hostName.ifBlank { it.hostName },
                            awaiting = false,
                            connected = true,
                            message = AppText.get(Str.score_s_joined_host, message.hostName.ifBlank { it.hostName }),
                        )
                    }
                } else {
                    refused = true
                    enqueueClose(connection)
                    _state.update {
                        it.copy(
                            awaiting = false,
                            connected = false,
                            refused = true,
                            message = localizedReason(message.reason),
                        )
                    }
                }
            }

            is SheetState -> {
                if (refused) return
                heardBack = true
                replica.receive(message.sheet, message.revision, message.acknowledged)
                _state.update { it.copy(sheet = replica.view) }
            }

            is Bye -> {
                // A refusal closes the link too, and the Bye that follows it
                // must not turn into an attempt to get back in.
                if (refused) return
                _state.update {
                    it.copy(connected = false, message = AppText.get(Str.score_s_lost_host))
                }
                reconnectLater()
            }

            else -> Unit
        }
    }

    /**
     * Guest: asks the host for the sheet as it stands, or gets back to the host
     * if the link has gone.
     *
     * Always safe, and cheap when nothing is wrong — a live link is sent one
     * [Resync] and answered with the sheet it already has.
     */
    fun sync() {
        val live = lock.withLock {
            if (_state.value.role != Role.GUEST || refused) return
            link
        }
        if (live != null && live.isOpen) {
            enqueue(live, Resync)
        } else {
            reconnectLater()
        }
    }

    private fun reconnectLater() {
        jobs += scope.launch { reconnect() }
    }

    private suspend fun reconnect() {
        val host = lock.withLock { if (refused) null else joined } ?: return
        if (!reconnecting.compareAndSet(false, true)) return
        try {
            repeat(RECONNECT_ATTEMPTS) { attempt ->
                if (attempt > 0) delay(RECONNECT_BACKOFF_MILLIS * attempt)
                if (lock.withLock { refused || _state.value.role != Role.GUEST }) return
                _state.update { it.copy(message = AppText.get(Str.score_s_reconnecting, host.name)) }
                val connection = dial(host)
                if (connection != null) {
                    attach(connection)
                    return
                }
            }
            _state.update { it.copy(message = AppText.get(Str.score_s_couldnt_get_back, host.name)) }
        } finally {
            reconnecting.set(false)
        }
    }

    // -----------------------------------------------------------------------
    // Either role
    // -----------------------------------------------------------------------

    /**
     * Makes a change to the sheet being shared.
     *
     * Applied here before it returns, so the screen draws it at once. As host it
     * is then sent to everyone; as guest it is sent to the host, which may
     * disagree — the sheet it sends back is the answer.
     */
    fun edit(op: SheetOp) {
        lock.withLock {
            when (_state.value.role) {
                Role.HOST -> {
                    val next = op.applyTo(hostSheet)
                    if (next != hostSheet) {
                        hostSheet = next
                        revision++
                        broadcast()
                    }
                }

                Role.GUEST -> {
                    val live = link
                    if (!_state.value.connected || live == null || !live.isOpen) {
                        _state.update {
                            it.copy(message = AppText.get(Str.score_s_tap_sync))
                        }
                        return
                    }
                    val seq = replica.local(op)
                    _state.update { it.copy(sheet = replica.view) }
                    enqueue(live, SheetEdit(seq, op))
                }

                Role.NONE -> Unit
            }
        }
    }

    /** Stops hosting, joining or looking, and lets go of every link. */
    fun stop() {
        discoveryJob?.cancel()
        discoveryJob = null
        jobs.forEach { it.cancel() }
        jobs.clear()
        linkJob?.cancel()
        linkJob = null
        val open = lock.withLock {
            val all = admitted.values.mapNotNull { it.connection } +
                waiting.values.map { it.second } + listOfNotNull(link)
            admitted.clear()
            waiting.clear()
            link = null
            joined = null
            joinedRejoinToken = null
            refused = false
            heardBack = false
            replica.reset()
            hostSheet = ScoreSheet()
            revision = 0
            all
        }
        open.forEach { runCatching { it.close() } }
        runCatching { transport.stop() }
        _state.value = State()
    }

    /**
     * Refusal reasons travel in English inside [Welcome] — the wire format is not
     * localised, so an older host still reads — and are shown here in the
     * guest's own language. A reason this build does not know is shown as sent.
     */
    private fun localizedReason(reason: String?): String = when (reason) {
        null, REASON_DECLINED -> AppText.get(Str.score_r_declined)
        REASON_NOT_SHEET -> AppText.get(Str.score_r_not_sheet)
        REASON_VERSION -> AppText.get(Str.score_r_version)
        REASON_FULL -> AppText.get(Str.score_r_full)
        REASON_REMOVED -> AppText.get(Str.score_r_removed)
        else -> reason
    }

    private companion object {
        // Wire values: do not translate, and do not reword.
        const val REASON_NOT_SHEET = "That is a score sheet, not a game."
        const val REASON_VERSION = "Different app version — update both devices."
        const val REASON_FULL = "The sheet is full."
        const val REASON_DECLINED = "The host declined."
        const val REASON_REMOVED = "The host removed you."
        /** A table of friends, not a room. */
        const val MAX_GUESTS = 8
        const val HELLO_RETRY_MILLIS = 2_000L
        const val HELLO_TRIES = 15
        const val RECONNECT_ATTEMPTS = 4
        const val RECONNECT_BACKOFF_MILLIS = 750L
    }
}
