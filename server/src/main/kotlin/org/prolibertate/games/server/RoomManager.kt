package org.prolibertate.games.server

import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameRegistry
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.mcp.InspectedSession
import org.prolibertate.games.mcp.InspectedSessionSummary
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.engine.defaultSeatName
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.BundledStrings
import org.prolibertate.games.settings.AppLanguage
import org.prolibertate.games.net.Connection
import org.prolibertate.games.net.LobbyUpdate
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.net.NetMessage
import org.prolibertate.games.net.Ping
import org.prolibertate.games.net.Pong
import org.prolibertate.games.net.Rejected
import org.prolibertate.games.net.Resync
import org.prolibertate.games.net.SheetEdit
import org.prolibertate.games.net.SheetState
import org.prolibertate.games.net.StartGame
import org.prolibertate.games.net.TransportKind
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.RoomKind
import org.prolibertate.games.net.online.RoomSeatDto
import org.prolibertate.games.net.online.RoomStatus
import org.prolibertate.games.net.online.RoomSummary
import org.prolibertate.games.net.online.UpdateRoomRequest
import org.prolibertate.games.net.online.normalizeRoomCode
import org.prolibertate.games.net.protocolJson
import org.prolibertate.games.score.ScoreSheet
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class RoomException(val statusCode: Int, message: String) : RuntimeException(message)

/**
 * Authoritative server-side WebSocket [Connection].
 * Closing a socket does NOT emit `Bye` to [MatchController] so refreshing a
 * browser tab or losing mobile signal never permanently abandons a table.
 */
class ServerSocketConnection(
    override val peerId: String,
    val userId: String,
    val sessionTokenHash: String?,
    private val session: DefaultWebSocketSession,
    private val scope: CoroutineScope,
) : Connection {
    override val kind: TransportKind = TransportKind.ONLINE
    private val writeLock = Mutex()
    @Volatile
    private var open = true
    override val isOpen: Boolean get() = open

    private val _incoming = MutableSharedFlow<NetMessage>(replay = 0, extraBufferCapacity = 64)
    override val incoming: SharedFlow<NetMessage> = _incoming

    suspend fun emitIncoming(msg: NetMessage) {
        when (msg) {
            is Ping -> send(Pong)
            is Pong -> Unit
            else -> _incoming.emit(msg)
        }
    }

    override suspend fun send(message: NetMessage) {
        if (!open) return
        val payload = protocolJson.encodeToString(NetMessage.serializer(), message)
        writeLock.withLock {
            runCatching { session.send(Frame.Text(payload)) }.onFailure { open = false }
        }
    }

    override fun close() {
        if (!open) return
        open = false
        scope.launch {
            runCatching { session.close(CloseReason(CloseReason.Codes.NORMAL, "closed")) }
        }
    }
}

class RoomManager(
    private val db: Database,
    private val finishedRoomTtlHours: Long,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val random = SecureRandom()
    private val rooms = ConcurrentHashMap<String, LiveRoom>()
    private val activeSockets = ConcurrentHashMap<String, ServerSocketConnection>()
    private val persistQueue = Channel<() -> Unit>(Channel.UNLIMITED)

    /** Closes live WebSockets matching [userId] (and [tokenHash] if specified, else all for that user). */
    fun closeSocketsFor(userId: String, tokenHash: String? = null) {
        activeSockets.values.forEach { conn ->
            if (conn.userId == userId && (tokenHash == null || conn.sessionTokenHash == tokenHash)) {
                conn.close()
            }
        }
    }

    init {
        if (AppText.source == null) {
            AppText.install(BundledStrings.forLanguage(AppLanguage.ENGLISH))
        }
        scope.launch(Dispatchers.IO) {
            for (op in persistQueue) runCatching { op() }
        }
        restoreActiveRooms()
    }

    fun listRoomsForUser(userId: String): List<RoomSummary> = listRoomsVisibleTo(userId)

    /**
     * Returns all GAME rooms (browsable by any authenticated user) plus SCOREKEEPER
     * rooms the user has joined or created (admins see all rooms).
     */
    fun listRoomsVisibleTo(userId: String, isAdmin: Boolean = false): List<RoomSummary> = db.withConnection { c ->
        val codes = if (isAdmin) {
            c.createStatement().use { st ->
                st.executeQuery("SELECT code FROM rooms ORDER BY updated_at DESC LIMIT 100").use { rs ->
                    buildList { while (rs.next()) add(rs.getString(1)) }
                }
            }
        } else {
            c.prepareStatement(
                """
                SELECT r.code FROM rooms r
                WHERE r.kind = 'GAME'
                   OR r.host_user_id = ?
                   OR EXISTS (SELECT 1 FROM score_room_members m WHERE m.room_code = r.code AND m.user_id = ?)
                ORDER BY r.updated_at DESC
                LIMIT 100
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, userId)
                ps.setString(2, userId)
                ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
            }
        }
        codes.mapNotNull { loadSummary(c, it, userId) }
    }

    fun listAllRooms(): List<RoomSummary> = db.withConnection { c ->
        val codes = c.createStatement().use { st ->
            st.executeQuery("SELECT code FROM rooms ORDER BY updated_at DESC LIMIT 200").use { rs ->
                buildList { while (rs.next()) add(rs.getString(1)) }
            }
        }
        codes.mapNotNull { loadSummary(c, it, null) }
    }

    fun getRoom(codeRaw: String, userId: String?, isAdmin: Boolean = false): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        return db.withConnection { c ->
            val summary = loadSummary(c, code, userId) ?: return@withConnection null
            if (summary.kind == RoomKind.SCOREKEEPER && !isAdmin) {
                if (userId == null || !isScoreRoomMember(c, code, userId, summary.hostUserId)) {
                    throw RoomException(403, "Join this Scorekeeper room with its code first.")
                }
            }
            summary
        } ?: throw RoomException(404, "Room not found.")
    }

    private fun isScoreRoomMember(
        c: java.sql.Connection,
        code: String,
        userId: String,
        hostUserId: String,
    ): Boolean {
        if (userId == hostUserId) return true
        return c.prepareStatement(
            "SELECT 1 FROM score_room_members WHERE room_code = ? AND user_id = ?",
        ).use { ps ->
            ps.setString(1, code)
            ps.setString(2, userId)
            ps.executeQuery().use { rs -> rs.next() }
        }
    }

    /** Lists game rooms (live in-memory or persisted in SQLite) for read-only MCP inspection. */
    fun listInspectableGameRooms(): List<InspectedSessionSummary> = db.withConnection { c ->
        val codes = c.createStatement().use { st ->
            st.executeQuery(
                "SELECT code FROM rooms WHERE kind = 'GAME' ORDER BY updated_at DESC LIMIT 50",
            ).use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
        }
        codes.mapNotNull { code ->
            val row = loadRoomRow(c, code) ?: return@mapNotNull null
            val liveSnap = (rooms[code] as? LiveGameRoom)?.inspect(code)
            val seats = loadSeats(c, code)
            InspectedSessionSummary(
                id = code,
                source = "server-room",
                gameId = row.gameId,
                status = row.status.name,
                summary = liveSnap?.let { it.rules.summary(it.state) } ?: row.summary,
                isLive = liveSnap != null,
                hasAuthoritativeState = liveSnap?.authoritative == true || !row.stateJson.isNullOrBlank(),
                currentSeat = liveSnap?.let { it.rules.currentSeat(it.state) },
                seatCount = seats.size,
                eventCount = liveSnap?.history?.size ?: 0,
                updatedAtMillis = liveSnap?.updatedAtMillis ?: row.updatedAt,
            )
        }
    }

    /** Loads a live or SQLite-persisted game room for read-only MCP inspection. */
    @Suppress("UNCHECKED_CAST")
    fun inspectGameRoom(codeRaw: String): InspectedSession? {
        val code = normalizeRoomCode(codeRaw)
        val row = db.withConnection { c -> loadRoomRow(c, code) } ?: return null
        if (row.kind != RoomKind.GAME) return null
        val liveSnap = (rooms[code] as? LiveGameRoom)?.inspect(code)
        if (liveSnap != null) {
            return InspectedSession(
                id = code,
                source = "server-room-live",
                gameId = row.gameId,
                status = row.status.name,
                config = liveSnap.config,
                localSeat = null,
                authoritative = liveSnap.authoritative,
                rules = liveSnap.rules,
                state = liveSnap.state,
                history = liveSnap.history,
                updatedAtMillis = liveSnap.updatedAtMillis,
            )
        }
        val stateJson = row.stateJson?.takeIf { it.isNotBlank() } ?: return null
        val registered = GameRegistry.byId(row.gameId) ?: return null
        val rules = registered.rules as GameRules<Any, Any>
        val state = runCatching { rules.decodeState(stateJson) }.getOrNull() ?: return null
        val seats = db.withConnection { c -> loadSeats(c, code) }.map { seat ->
            PlayerSlot(
                seat = seat.seat,
                name = seat.name,
                kind = if (seat.isAi) PlayerKind.AI else PlayerKind.HUMAN_REMOTE,
                team = seat.team,
                deviceId = seat.userId,
            )
        }
        val config = TableConfig(
            gameId = row.gameId,
            seats = seats,
            optionsJson = row.optionsJson,
            seed = row.seed,
            aiDifficulty = row.aiDifficulty,
        )
        return InspectedSession(
            id = code,
            source = "server-room-persisted",
            gameId = row.gameId,
            status = row.status.name,
            config = config,
            localSeat = null,
            authoritative = true,
            rules = rules,
            state = state,
            history = emptyList(),
            updatedAtMillis = row.updatedAt,
        )
    }

    fun createGameRoom(
        host: AuthUser,
        gameId: String,
        optionsJson: String,
        aiDifficulty: AiDifficulty,
    ): RoomSummary {
        if (optionsJson.length > MAX_OPTIONS_BYTES) {
            throw RoomException(413, "Game options exceed ${MAX_OPTIONS_BYTES / 1024} KB limit.")
        }
        val registered = GameRegistry.byId(gameId)
            ?: throw RoomException(400, "Unknown or unsupported game: $gameId")
        val descriptor = GameCatalog.byId(gameId)
            ?: throw RoomException(400, "Unknown game: $gameId")
        enforceOpenRoomLimit(host.id)
        val seatCount = GameRegistry.seatCountFor(gameId, optionsJson)
            .coerceIn(descriptor.minPlayers, descriptor.maxPlayers)
        val now = System.currentTimeMillis()
        val code = newUniqueCode()
        val seed = random.nextLong()

        db.transaction { c ->
            c.prepareStatement(
                """
                INSERT INTO rooms(code, kind, game_id, options_json, ai_difficulty, seed, host_user_id, status, summary, created_at, updated_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, code)
                ps.setString(2, RoomKind.GAME.name)
                ps.setString(3, registered.id)
                ps.setString(4, optionsJson.ifBlank { "{}" })
                ps.setString(5, aiDifficulty.name)
                ps.setLong(6, seed)
                ps.setString(7, host.id)
                ps.setString(8, RoomStatus.LOBBY.name)
                ps.setString(9, "Waiting for players")
                ps.setLong(10, now)
                ps.setLong(11, now)
                ps.executeUpdate()
            }

            c.prepareStatement(
                "INSERT INTO room_seats(room_code, seat, user_id, display_name, kind, team) VALUES(?,?,?,?,?,?)",
            ).use { ps ->
                for (seat in 0 until seatCount) {
                    val isHost = seat == 0
                    val team = GameRegistry.teamForSeat(gameId, seat, seatCount)
                    ps.setString(1, code)
                    ps.setInt(2, seat)
                    ps.setString(3, if (isHost) host.id else null)
                    ps.setString(4, if (isHost) host.displayName else defaultSeatName(gameId, seat, team))
                    ps.setString(5, if (isHost) PlayerKind.HUMAN_REMOTE.name else PlayerKind.AI.name)
                    ps.setInt(6, team)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
        }

        val live = LiveGameRoom(code, this)
        rooms[code] = live
        return getRoom(code, host.id)
    }

    fun createScoreRoom(host: AuthUser, title: String): RoomSummary {
        enforceOpenRoomLimit(host.id)
        val now = System.currentTimeMillis()
        val code = newUniqueCode()
        val initialSheet = ScoreSheet()
        val sheetJson = protocolJson.encodeToString(ScoreSheet.serializer(), initialSheet)
        val cleanTitle = title.trim().ifBlank { "${host.displayName}'s Scorekeeper" }.take(64)

        db.transaction { c ->
            c.prepareStatement(
                """
                INSERT INTO rooms(code, kind, game_id, options_json, ai_difficulty, seed, host_user_id, status, summary, created_at, updated_at)
                VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, code)
                ps.setString(2, RoomKind.SCOREKEEPER.name)
                ps.setString(3, "scorekeeper")
                ps.setString(4, "{}")
                ps.setString(5, AiDifficulty.MEDIUM.name)
                ps.setLong(6, 0L)
                ps.setString(7, host.id)
                ps.setString(8, RoomStatus.PLAYING.name)
                ps.setString(9, cleanTitle)
                ps.setLong(10, now)
                ps.setLong(11, now)
                ps.executeUpdate()
            }
            c.prepareStatement(
                "INSERT INTO score_sheets(room_code, revision, sheet_json, updated_at) VALUES(?,0,?,?)",
            ).use { ps ->
                ps.setString(1, code)
                ps.setString(2, sheetJson)
                ps.setLong(3, now)
                ps.executeUpdate()
            }
            c.prepareStatement(
                "INSERT OR IGNORE INTO score_room_members(room_code, user_id, joined_at) VALUES(?,?,?)",
            ).use { ps ->
                ps.setString(1, code)
                ps.setString(2, host.id)
                ps.setLong(3, now)
                ps.executeUpdate()
            }
        }

        rooms[code] = LiveScoreRoom(code, initialSheet, 0, this)
        return getRoom(code, host.id)
    }

    fun joinScoreRoom(codeRaw: String, user: AuthUser): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        val now = System.currentTimeMillis()
        db.transaction { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Scorekeeper room not found.")
            if (row.kind != RoomKind.SCOREKEEPER) throw RoomException(400, "This code is for a game room.")
            c.prepareStatement(
                "INSERT OR IGNORE INTO score_room_members(room_code, user_id, joined_at) VALUES(?,?,?)",
            ).use { ps ->
                ps.setString(1, code)
                ps.setString(2, user.id)
                ps.setLong(3, now)
                ps.executeUpdate()
            }
        }
        return getRoom(code, user.id)
    }

    suspend fun joinGameRoom(codeRaw: String, user: AuthUser): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        val now = System.currentTimeMillis()

        db.transaction { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Room not found.")
            if (row.kind != RoomKind.GAME) throw RoomException(400, "This code is for a Scorekeeper session.")
            val seats = loadSeats(c, code)
            if (seats.any { it.userId == user.id }) {
                return@transaction // already seated — idempotent rejoin
            }
            if (row.status != RoomStatus.LOBBY) {
                throw RoomException(409, "This game has already started.")
            }
            val openAiSeat = seats.firstOrNull { it.userId == null && it.isAi }
                ?: throw RoomException(409, "This room is full.")

            c.prepareStatement(
                "UPDATE room_seats SET user_id = ?, display_name = ?, kind = ? WHERE room_code = ? AND seat = ?",
            ).use { ps ->
                ps.setString(1, user.id)
                ps.setString(2, user.displayName)
                ps.setString(3, PlayerKind.HUMAN_REMOTE.name)
                ps.setString(4, code)
                ps.setInt(5, openAiSeat.seat)
                ps.executeUpdate()
            }
            c.prepareStatement("UPDATE rooms SET updated_at = ? WHERE code = ?").use { ps ->
                ps.setLong(1, now)
                ps.setString(2, code)
                ps.executeUpdate()
            }
        }

        val live = getOrCreateLiveRoom(code) as? LiveGameRoom
        live?.broadcastLobby()
        return getRoom(code, user.id)
    }

    suspend fun startGameRoom(codeRaw: String, user: AuthUser): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        val row = db.withConnection { c -> loadRoomRow(c, code) }
            ?: throw RoomException(404, "Room not found.")
        if (row.kind != RoomKind.GAME) throw RoomException(400, "Scorekeeper rooms do not need starting.")
        if (row.hostUserId != user.id) throw RoomException(403, "Only the host can start this room.")
        if (row.status == RoomStatus.PLAYING) return getRoom(code, user.id)
        if (row.status == RoomStatus.FINISHED) throw RoomException(409, "This game is already finished.")

        val seats = db.withConnection { c -> loadSeats(c, code) }
        val unready = seats.filter { !it.isAi && !it.isHost && !it.ready }
        if (unready.isNotEmpty()) {
            val names = unready.joinToString(", ") { it.name }
            throw RoomException(409, "All players must be ready before starting (waiting on: $names).")
        }

        val live = getOrCreateLiveRoom(code) as? LiveGameRoom
            ?: throw RoomException(500, "Could not start room.")
        live.startMatch(restoreState = null)
        return getRoom(code, user.id)
    }

    suspend fun swapSeats(
        codeRaw: String,
        user: AuthUser,
        seatA: Int,
        seatB: Int,
        isAdmin: Boolean = false,
    ): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        if (seatA == seatB) return getRoom(code, user.id)
        val now = System.currentTimeMillis()
        db.transaction { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Room not found.")
            if (row.kind != RoomKind.GAME) throw RoomException(400, "Not a game room.")
            if (row.status != RoomStatus.LOBBY) {
                throw RoomException(409, "Seats and teams can only be changed before the game starts.")
            }
            val seats = loadSeats(c, code)
            val a = seats.firstOrNull { it.seat == seatA } ?: throw RoomException(400, "Invalid seat $seatA.")
            val b = seats.firstOrNull { it.seat == seatB } ?: throw RoomException(400, "Invalid seat $seatB.")
            val isHostOrAdmin = isAdmin || row.hostUserId == user.id
            if (!isHostOrAdmin && a.userId != user.id && b.userId != user.id) {
                throw RoomException(403, "You can only move your own seat.")
            }

            val teamA = GameRegistry.teamForSeat(row.gameId, seatA, seats.size)
            val teamB = GameRegistry.teamForSeat(row.gameId, seatB, seats.size)
            val aKind = if (a.isAi) PlayerKind.AI.name else PlayerKind.HUMAN_REMOTE.name
            val bKind = if (b.isAi) PlayerKind.AI.name else PlayerKind.HUMAN_REMOTE.name
            val teamChanged = teamA != teamB

            // Swap occupant A -> seat B, occupant B -> seat A (keep room_seats primary key unique via direct updates).
            c.prepareStatement(
                "UPDATE room_seats SET user_id = ?, display_name = ?, kind = ?, team = ?, ready = ? WHERE room_code = ? AND seat = ?",
            ).use { ps ->
                // Seat A gets B's occupant
                ps.setString(1, b.userId)
                ps.setString(2, if (b.isAi) defaultSeatName(row.gameId, seatA, teamA) else b.name)
                ps.setString(3, bKind)
                ps.setInt(4, teamA)
                ps.setInt(5, if (!b.isAi && !teamChanged && b.ready) 1 else 0)
                ps.setString(6, code)
                ps.setInt(7, seatA)
                ps.executeUpdate()

                // Seat B gets A's occupant
                ps.setString(1, a.userId)
                ps.setString(2, if (a.isAi) defaultSeatName(row.gameId, seatB, teamB) else a.name)
                ps.setString(3, aKind)
                ps.setInt(4, teamB)
                ps.setInt(5, if (!a.isAi && !teamChanged && a.ready) 1 else 0)
                ps.setString(6, code)
                ps.setInt(7, seatB)
                ps.executeUpdate()
            }
            c.prepareStatement("UPDATE rooms SET updated_at = ? WHERE code = ?").use { ps ->
                ps.setLong(1, now)
                ps.setString(2, code)
                ps.executeUpdate()
            }
        }
        (getOrCreateLiveRoom(code) as? LiveGameRoom)?.let { live ->
            live.swapSeatSockets(seatA, seatB)
            live.broadcastLobby()
        }
        return getRoom(code, user.id)
    }

    suspend fun setSeatReady(codeRaw: String, user: AuthUser, ready: Boolean): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        val now = System.currentTimeMillis()
        db.transaction { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Room not found.")
            if (row.kind != RoomKind.GAME) throw RoomException(400, "Scorekeeper rooms do not use ready checks.")
            if (row.status != RoomStatus.LOBBY) throw RoomException(409, "Game is already in progress.")
            val updated = c.prepareStatement(
                "UPDATE room_seats SET ready = ? WHERE room_code = ? AND user_id = ?",
            ).use { ps ->
                ps.setInt(1, if (ready) 1 else 0)
                ps.setString(2, code)
                ps.setString(3, user.id)
                ps.executeUpdate()
            }
            if (updated == 0) throw RoomException(403, "You are not seated in this room.")
            c.prepareStatement("UPDATE rooms SET updated_at = ? WHERE code = ?").use { ps ->
                ps.setLong(1, now)
                ps.setString(2, code)
                ps.executeUpdate()
            }
        }
        (getOrCreateLiveRoom(code) as? LiveGameRoom)?.broadcastLobby()
        return getRoom(code, user.id)
    }

    suspend fun updateGameRoom(
        codeRaw: String,
        user: AuthUser,
        req: UpdateRoomRequest,
        isAdmin: Boolean = false,
    ): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        val now = System.currentTimeMillis()
        db.transaction { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Room not found.")
            if (row.kind != RoomKind.GAME) throw RoomException(400, "Cannot configure a Scorekeeper room.")
            if (!isAdmin && row.hostUserId != user.id) {
                throw RoomException(403, "Only the host can change room settings.")
            }
            if (row.status != RoomStatus.LOBBY) {
                throw RoomException(409, "Game settings can only be changed before the game starts.")
            }
            if ((req.optionsJson?.length ?: 0) > MAX_OPTIONS_BYTES) {
                throw RoomException(413, "Game options exceed ${MAX_OPTIONS_BYTES / 1024} KB limit.")
            }

            val newGameId = req.gameId?.trim()?.takeIf { it.isNotEmpty() } ?: row.gameId
            val registered = GameRegistry.byId(newGameId)
                ?: throw RoomException(400, "Unknown or unsupported game: $newGameId")
            val descriptor = GameCatalog.byId(newGameId)
                ?: throw RoomException(400, "Unknown game: $newGameId")
            val newOptionsJson = req.optionsJson?.takeIf { it.isNotBlank() } ?: if (newGameId != row.gameId) "{}" else row.optionsJson
            val newAiDifficulty = req.aiDifficulty ?: row.aiDifficulty

            val targetSeatCount = GameRegistry.seatCountFor(newGameId, newOptionsJson)
                .coerceIn(descriptor.minPlayers, descriptor.maxPlayers)
            val existingSeats = loadSeats(c, code)
            val humanSeats = existingSeats.filter { !it.isAi && it.userId != null }.sortedBy { it.seat }
            if (humanSeats.size > targetSeatCount) {
                throw RoomException(
                    409,
                    "${descriptor.title} supports at most $targetSeatCount players with these settings, but ${humanSeats.size} players are seated.",
                )
            }

            c.prepareStatement(
                "UPDATE rooms SET game_id = ?, options_json = ?, ai_difficulty = ?, seed = ?, updated_at = ? WHERE code = ?",
            ).use { ps ->
                ps.setString(1, registered.id)
                ps.setString(2, newOptionsJson)
                ps.setString(3, newAiDifficulty.name)
                ps.setLong(4, random.nextLong())
                ps.setLong(5, now)
                ps.setString(6, code)
                ps.executeUpdate()
            }

            c.prepareStatement("DELETE FROM room_seats WHERE room_code = ?").use { ps ->
                ps.setString(1, code)
                ps.executeUpdate()
            }
            c.prepareStatement(
                "INSERT INTO room_seats(room_code, seat, user_id, display_name, kind, team, ready) VALUES(?,?,?,?,?,?,0)",
            ).use { ps ->
                for (seat in 0 until targetSeatCount) {
                    val human = humanSeats.getOrNull(seat)
                    val team = GameRegistry.teamForSeat(registered.id, seat, targetSeatCount)
                    ps.setString(1, code)
                    ps.setInt(2, seat)
                    ps.setString(3, human?.userId)
                    ps.setString(4, human?.name ?: defaultSeatName(registered.id, seat, team))
                    ps.setString(5, if (human != null) PlayerKind.HUMAN_REMOTE.name else PlayerKind.AI.name)
                    ps.setInt(6, team)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
        }
        (getOrCreateLiveRoom(code) as? LiveGameRoom)?.broadcastLobby()
        return getRoom(code, user.id)
    }

    suspend fun returnRoomToLobby(codeRaw: String, user: AuthUser, isAdmin: Boolean = false): RoomSummary {
        val code = normalizeRoomCode(codeRaw)
        val now = System.currentTimeMillis()
        var reset = false
        db.transaction { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Room not found.")
            if (row.kind != RoomKind.GAME) throw RoomException(400, "Not a game room.")
            val seats = loadSeats(c, code)
            if (!isAdmin && seats.none { it.userId == user.id }) {
                throw RoomException(403, "Only seated players can return this room to the lobby.")
            }
            if (row.status == RoomStatus.LOBBY) return@transaction
            if (row.status == RoomStatus.PLAYING) {
                throw RoomException(409, "Game is still in progress.")
            }
            c.prepareStatement(
                "UPDATE rooms SET status = ?, state_json = NULL, summary = ?, seed = ?, updated_at = ? WHERE code = ?",
            ).use { ps ->
                ps.setString(1, RoomStatus.LOBBY.name)
                ps.setString(2, "Waiting for players")
                ps.setLong(3, random.nextLong())
                ps.setLong(4, now)
                ps.setString(5, code)
                ps.executeUpdate()
            }
            c.prepareStatement("UPDATE room_seats SET ready = 0 WHERE room_code = ?").use { ps ->
                ps.setString(1, code)
                ps.executeUpdate()
            }
            reset = true
        }
        if (reset) {
            val live = getOrCreateLiveRoom(code) as? LiveGameRoom
            live?.resetToLobby()
        }
        return getRoom(code, user.id)
    }

    fun deleteRoom(codeRaw: String, user: AuthUser, isAdmin: Boolean) {
        val code = normalizeRoomCode(codeRaw)
        val row = db.withConnection { c -> loadRoomRow(c, code) }
            ?: throw RoomException(404, "Room not found.")
        if (!isAdmin && row.hostUserId != user.id) {
            throw RoomException(403, "Only the host or an admin can delete this room.")
        }
        rooms.remove(code)?.close()
        db.withConnection { c ->
            c.prepareStatement("DELETE FROM rooms WHERE code = ?").use { ps ->
                ps.setString(1, code)
                ps.executeUpdate()
            }
        }
    }

    suspend fun handleGameSocket(
        codeRaw: String,
        user: AuthUser,
        session: DefaultWebSocketSession,
        sessionTokenHash: String? = null,
        isSessionValid: (() -> Boolean)? = null,
    ) {
        val code = normalizeRoomCode(codeRaw)
        val row = db.withConnection { c -> loadRoomRow(c, code) }
            ?: throw RoomException(404, "Room not found.")
        if (row.kind != RoomKind.GAME) throw RoomException(400, "Not a game room.")

        // Ensure the user has a seat (auto-joins if lobby has space).
        var summary = getRoom(code, user.id)
        if (summary.mySeat == null) {
            if (row.status == RoomStatus.LOBBY) {
                summary = joinGameRoom(code, user)
            } else {
                throw RoomException(403, "You are not seated in this game.")
            }
        }
        val live = getOrCreateLiveRoom(code) as? LiveGameRoom
            ?: throw RoomException(500, "Room unavailable.")

        val conn = ServerSocketConnection(
            peerId = "ws-${user.id}-${UUID.randomUUID().toString().take(8)}",
            userId = user.id,
            sessionTokenHash = sessionTokenHash,
            session = session,
            scope = scope,
        )
        activeSockets[conn.peerId] = conn
        val watchdog = isSessionValid?.let { check ->
            scope.launch {
                while (conn.isOpen) {
                    kotlinx.coroutines.delay(60_000L)
                    if (!check()) {
                        conn.close()
                        break
                    }
                }
            }
        }
        live.attach(user, conn)
        val msgTimestamps = ArrayDeque<Long>()
        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                if (!allowWsMessage(msgTimestamps)) {
                    conn.send(Rejected("rate-limit"))
                    continue
                }
                val text = frame.data.decodeToString()
                val msg = runCatching { protocolJson.decodeFromString<NetMessage>(text) }.getOrNull() ?: continue
                conn.emitIncoming(msg)
            }
        } finally {
            watchdog?.cancel()
            activeSockets.remove(conn.peerId)
            live.detach(conn)
        }
    }

    suspend fun handleScoreSocket(
        codeRaw: String,
        user: AuthUser,
        session: DefaultWebSocketSession,
        sessionTokenHash: String? = null,
        isAdmin: Boolean = false,
        isSessionValid: (() -> Boolean)? = null,
    ) {
        val code = normalizeRoomCode(codeRaw)
        db.withConnection { c ->
            val row = loadRoomRow(c, code) ?: throw RoomException(404, "Scorekeeper room not found.")
            if (row.kind != RoomKind.SCOREKEEPER) throw RoomException(400, "Not a Scorekeeper room.")
            if (!isAdmin && !isScoreRoomMember(c, code, user.id, row.hostUserId)) {
                throw RoomException(403, "Join this Scorekeeper room with its code first.")
            }
        }
        val live = getOrCreateLiveRoom(code) as? LiveScoreRoom
            ?: throw RoomException(404, "Scorekeeper room not found.")

        val conn = ServerSocketConnection(
            peerId = "ws-score-${user.id}-${UUID.randomUUID().toString().take(8)}",
            userId = user.id,
            sessionTokenHash = sessionTokenHash,
            session = session,
            scope = scope,
        )
        activeSockets[conn.peerId] = conn
        val watchdog = isSessionValid?.let { check ->
            scope.launch {
                while (conn.isOpen) {
                    kotlinx.coroutines.delay(60_000L)
                    if (!check()) {
                        conn.close()
                        break
                    }
                }
            }
        }
        live.attach(conn)
        val msgTimestamps = ArrayDeque<Long>()
        try {
            for (frame in session.incoming) {
                if (frame !is Frame.Text) continue
                if (!allowWsMessage(msgTimestamps)) {
                    conn.send(Rejected("rate-limit"))
                    continue
                }
                val text = frame.data.decodeToString()
                val msg = runCatching { protocolJson.decodeFromString<NetMessage>(text) }.getOrNull() ?: continue
                when (msg) {
                    is Ping -> conn.send(Pong)
                    is Pong -> Unit
                    is Resync -> live.sendCurrent(conn)
                    is SheetEdit -> live.applyEdit(conn, msg)
                    else -> Unit
                }
            }
        } finally {
            watchdog?.cancel()
            activeSockets.remove(conn.peerId)
            live.detach(conn)
        }
    }

    fun pruneOldFinishedRooms() {
        val now = System.currentTimeMillis()
        val finishedCutoff = now - finishedRoomTtlHours * 3_600_000L
        val idleCutoff = now - IDLE_ROOM_TTL_MS
        db.withConnection { c ->
            val expired = c.prepareStatement(
                """
                SELECT code FROM rooms
                WHERE (status = 'FINISHED' AND updated_at < ?)
                   OR (status = 'LOBBY' AND updated_at < ?)
                   OR (kind = 'SCOREKEEPER' AND updated_at < ?)
                """.trimIndent(),
            ).use { ps ->
                ps.setLong(1, finishedCutoff)
                ps.setLong(2, idleCutoff)
                ps.setLong(3, idleCutoff)
                ps.executeQuery().use { rs -> buildList { while (rs.next()) add(rs.getString(1)) } }
            }
            for (code in expired) {
                rooms.remove(code)?.close()
                c.prepareStatement("DELETE FROM rooms WHERE code = ?").use { ps ->
                    ps.setString(1, code)
                    ps.executeUpdate()
                }
            }
        }
    }

    private fun enforceOpenRoomLimit(userId: String) {
        val openCount = db.withConnection { c ->
            c.prepareStatement(
                "SELECT COUNT(*) FROM rooms WHERE host_user_id = ? AND status != 'FINISHED'",
            ).use { ps ->
                ps.setString(1, userId)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
            }
        }
        if (openCount >= MAX_ROOMS_PER_USER) {
            throw RoomException(429, "You already have $MAX_ROOMS_PER_USER open rooms. Close one before creating another.")
        }
    }

    private fun allowWsMessage(timestamps: ArrayDeque<Long>): Boolean {
        val now = System.currentTimeMillis()
        while (timestamps.isNotEmpty() && now - timestamps.first() > 1_000L) {
            timestamps.removeFirst()
        }
        if (timestamps.size >= MAX_WS_MSGS_PER_SECOND) return false
        timestamps.addLast(now)
        return true
    }

    fun shutdown() {
        rooms.values.forEach { runCatching { it.close() } }
        rooms.clear()
        persistQueue.close()
        scope.cancel()
    }

    private fun restoreActiveRooms() {
        val rows = db.withConnection { c ->
            c.createStatement().use { st ->
                st.executeQuery("SELECT code, kind, status, state_json FROM rooms WHERE status = 'PLAYING'").use { rs ->
                    buildList {
                        while (rs.next()) {
                            add(
                                Triple(
                                    rs.getString("code"),
                                    RoomKind.valueOf(rs.getString("kind")),
                                    rs.getString("state_json"),
                                ),
                            )
                        }
                    }
                }
            }
        }
        for ((code, kind, stateJson) in rows) {
            when (kind) {
                RoomKind.GAME -> {
                    val live = LiveGameRoom(code, this)
                    rooms[code] = live
                    scope.launch { runCatching { live.startMatch(restoreState = stateJson) } }
                }

                RoomKind.SCOREKEEPER -> {
                    val loaded = loadScoreSheet(code) ?: continue
                    rooms[code] = LiveScoreRoom(code, loaded.first, loaded.second, this)
                }
            }
        }
    }

    private fun getOrCreateLiveRoom(code: String): LiveRoom? {
        rooms[code]?.let { return it }
        val row = db.withConnection { c -> loadRoomRow(c, code) } ?: return null
        val created: LiveRoom = when (row.kind) {
            RoomKind.GAME -> LiveGameRoom(code, this)
            RoomKind.SCOREKEEPER -> {
                val (sheet, rev) = loadScoreSheet(code) ?: (ScoreSheet() to 0)
                LiveScoreRoom(code, sheet, rev, this)
            }
        }
        return rooms.putIfAbsent(code, created) ?: created
    }

    private fun queuePersist(op: () -> Unit) {
        persistQueue.trySend(op)
    }

    private fun loadScoreSheet(code: String): Pair<ScoreSheet, Int>? = db.withConnection { c ->
        c.prepareStatement("SELECT sheet_json, revision FROM score_sheets WHERE room_code = ?").use { ps ->
            ps.setString(1, code)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                val sheet = runCatching {
                    protocolJson.decodeFromString(ScoreSheet.serializer(), rs.getString("sheet_json"))
                }.getOrDefault(ScoreSheet())
                sheet to rs.getInt("revision")
            }
        }
    }

    private fun newUniqueCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        repeat(40) {
            val code = buildString(6) {
                repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
            }
            val exists = db.withConnection { c ->
                c.prepareStatement("SELECT 1 FROM rooms WHERE code = ?").use { ps ->
                    ps.setString(1, code)
                    ps.executeQuery().use { it.next() }
                }
            }
            if (!exists) return code
        }
        error("Could not allocate a unique room code.")
    }

    private fun loadRoomRow(c: java.sql.Connection, code: String): RoomRow? =
        c.prepareStatement(
            """
            SELECT r.code, r.kind, r.game_id, r.options_json, r.ai_difficulty, r.seed, r.host_user_id,
                   r.status, r.state_json, r.summary, r.created_at, r.updated_at, u.display_name AS host_name
            FROM rooms r
            JOIN users u ON u.id = r.host_user_id
            WHERE r.code = ?
            """.trimIndent(),
        ).use { ps ->
            ps.setString(1, code)
            ps.executeQuery().use { rs ->
                if (!rs.next()) null
                else RoomRow(
                    code = rs.getString("code"),
                    kind = runCatching { RoomKind.valueOf(rs.getString("kind")) }.getOrDefault(RoomKind.GAME),
                    gameId = rs.getString("game_id"),
                    optionsJson = rs.getString("options_json"),
                    aiDifficulty = runCatching { AiDifficulty.valueOf(rs.getString("ai_difficulty")) }.getOrDefault(AiDifficulty.MEDIUM),
                    seed = rs.getLong("seed"),
                    hostUserId = rs.getString("host_user_id"),
                    hostName = rs.getString("host_name"),
                    status = runCatching { RoomStatus.valueOf(rs.getString("status")) }.getOrDefault(RoomStatus.LOBBY),
                    stateJson = rs.getString("state_json"),
                    summary = rs.getString("summary"),
                    createdAt = rs.getLong("created_at"),
                    updatedAt = rs.getLong("updated_at"),
                )
            }
        }

    private fun loadSeats(c: java.sql.Connection, code: String, hostUserId: String? = null): List<RoomSeatDto> {
        val effectiveHostId = hostUserId ?: loadRoomRow(c, code)?.hostUserId
        return c.prepareStatement(
            "SELECT seat, user_id, display_name, kind, team, ready FROM room_seats WHERE room_code = ? ORDER BY seat ASC",
        ).use { ps ->
            ps.setString(1, code)
            ps.executeQuery().use { rs ->
                buildList {
                    val live = rooms[code] as? LiveGameRoom
                    while (rs.next()) {
                        val seat = rs.getInt("seat")
                        val userId = rs.getString("user_id")
                        val kind = rs.getString("kind")
                        val isHost = effectiveHostId != null && userId != null && userId == effectiveHostId
                        add(
                            RoomSeatDto(
                                seat = seat,
                                userId = userId,
                                name = rs.getString("display_name"),
                                team = rs.getInt("team"),
                                isAi = kind == PlayerKind.AI.name,
                                isHost = isHost,
                                online = live?.isSeatOnline(seat) == true,
                                ready = isHost || rs.getInt("ready") != 0,
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun loadSummary(c: java.sql.Connection, code: String, forUserId: String?): RoomSummary? {
        val row = loadRoomRow(c, code) ?: return null
        val seats = if (row.kind == RoomKind.GAME) loadSeats(c, code, row.hostUserId) else emptyList()
        val mySeat = forUserId?.let { uid -> seats.firstOrNull { it.userId == uid }?.seat }
        return RoomSummary(
            code = row.code,
            kind = row.kind,
            gameId = row.gameId,
            hostUserId = row.hostUserId,
            hostName = row.hostName,
            optionsJson = row.optionsJson,
            aiDifficulty = row.aiDifficulty,
            status = row.status,
            summary = row.summary,
            seats = seats,
            mySeat = mySeat,
            createdAtMillis = row.createdAt,
            updatedAtMillis = row.updatedAt,
        )
    }

    private data class RoomRow(
        val code: String,
        val kind: RoomKind,
        val gameId: String,
        val optionsJson: String,
        val aiDifficulty: AiDifficulty,
        val seed: Long,
        val hostUserId: String,
        val hostName: String,
        val status: RoomStatus,
        val stateJson: String?,
        val summary: String,
        val createdAt: Long,
        val updatedAt: Long,
    )

    private sealed interface LiveRoom {
        fun close()
    }

    private class LiveGameRoom(
        private val code: String,
        private val manager: RoomManager,
    ) : LiveRoom {
        private val mutex = Mutex()
        private val seatSockets = ConcurrentHashMap<Int, ServerSocketConnection>()
        @Volatile
        private var controller: MatchController<*, *>? = null
        @Volatile
        private var currentConfig: TableConfig? = null

        fun isSeatOnline(seat: Int): Boolean = seatSockets[seat]?.isOpen == true

        fun swapSeatSockets(seatA: Int, seatB: Int) {
            synchronized(seatSockets) {
                val connA = seatSockets.remove(seatA)
                val connB = seatSockets.remove(seatB)
                if (connB != null) seatSockets[seatA] = connB
                if (connA != null) seatSockets[seatB] = connA
            }
        }

        fun inspect(roomCode: String) = controller?.inspectSnapshot(id = roomCode, onlineRoomCode = roomCode)

        suspend fun attach(user: AuthUser, conn: ServerSocketConnection) {
            val resolvedSeat = mutex.withLock {
                val seats = manager.db.withConnection { c -> manager.loadSeats(c, code) }
                val seat = seats.firstOrNull { it.userId == user.id }?.seat ?: return@withLock null
                val previous = synchronized(seatSockets) {
                    seatSockets.put(seat, conn)
                }
                previous?.close()
                seat
            } ?: run {
                conn.close()
                return
            }
            val row = manager.db.withConnection { c -> manager.loadRoomRow(c, code) } ?: return
            val active = controller
            if (active != null && currentConfig != null) {
                conn.send(StartGame(currentConfig!!.copy(seed = 0L)))
                active.rebindPeer(resolvedSeat, conn)
            } else {
                broadcastLobby()
                if (row.status == RoomStatus.PLAYING) {
                    startMatch(restoreState = row.stateJson)
                }
            }
        }

        fun detach(conn: ServerSocketConnection) {
            val removed = synchronized(seatSockets) {
                val entry = seatSockets.entries.firstOrNull { it.value === conn }
                if (entry != null) {
                    seatSockets.remove(entry.key, conn)
                } else {
                    false
                }
            }
            if (removed) {
                manager.scope.launch {
                    if (controller == null) broadcastLobby()
                }
            }
            conn.close()
        }

        suspend fun broadcastLobby() {
            val row = manager.db.withConnection { c -> manager.loadRoomRow(c, code) } ?: return
            val seats = manager.db.withConnection { c -> manager.loadSeats(c, code) }
            val slots = seats.map { seat ->
                PlayerSlot(
                    seat = seat.seat,
                    name = seat.name,
                    kind = if (seat.isAi) PlayerKind.AI else PlayerKind.HUMAN_REMOTE,
                    team = seat.team,
                    peerId = if (seat.isAi) null else seatSockets[seat.seat]?.peerId,
                    deviceId = seat.userId,
                )
            }
            val readySeats = seats.filter { !it.isAi && it.ready }.map { it.seat }.toSet()
            val msg = LobbyUpdate(
                gameId = row.gameId,
                seats = slots,
                optionsJson = row.optionsJson,
                hostName = row.hostName,
                readySeats = readySeats,
                aiDifficulty = row.aiDifficulty,
            )
            seatSockets.values.forEach { it.send(msg) }
        }

        suspend fun resetToLobby() = mutex.withLock {
            // Keep existing WebSockets open so teammates still viewing the Game Over screen
            // are not interrupted with a disconnect notice; they rejoin cleanly when they return.
            controller?.close()
            controller = null
            currentConfig = null
            broadcastLobby()
        }

        suspend fun startMatch(restoreState: String?) = mutex.withLock {
            if (controller != null) return
            val row = manager.db.withConnection { c -> manager.loadRoomRow(c, code) } ?: return
            val registered = GameRegistry.byId(row.gameId) ?: return
            val seats = manager.db.withConnection { c -> manager.loadSeats(c, code) }

            val slots = seats.map { seat ->
                PlayerSlot(
                    seat = seat.seat,
                    name = seat.name,
                    kind = if (seat.isAi) PlayerKind.AI else PlayerKind.HUMAN_REMOTE,
                    team = seat.team,
                    peerId = if (seat.isAi) null else seatSockets[seat.seat]?.peerId ?: "offline-seat-${seat.seat}",
                    deviceId = seat.userId,
                )
            }
            val config = TableConfig(
                gameId = row.gameId,
                seats = slots,
                optionsJson = row.optionsJson,
                seed = row.seed,
                aiDifficulty = row.aiDifficulty,
            )
            val created = registered.createServerController(config, manager.scope)
            if (!restoreState.isNullOrBlank()) {
                created.restore(restoreState)
            }
            created.onHostState = { snapshot ->
                val stateJson = snapshot.stateJson()
                val newStatus = if (snapshot.finished) RoomStatus.FINISHED else RoomStatus.PLAYING
                val now = System.currentTimeMillis()
                manager.queuePersist {
                    manager.db.withConnection { c ->
                        c.prepareStatement(
                            "UPDATE rooms SET status = ?, state_json = ?, summary = ?, updated_at = ? WHERE code = ?",
                        ).use { ps ->
                            ps.setString(1, newStatus.name)
                            ps.setString(2, stateJson)
                            ps.setString(3, snapshot.summary)
                            ps.setLong(4, now)
                            ps.setString(5, code)
                            ps.executeUpdate()
                        }
                    }
                }
            }

            currentConfig = config
            controller = created
            manager.db.withConnection { c ->
                c.prepareStatement("UPDATE rooms SET status = ?, updated_at = ? WHERE code = ?").use { ps ->
                    ps.setString(1, RoomStatus.PLAYING.name)
                    ps.setLong(2, System.currentTimeMillis())
                    ps.setString(3, code)
                    ps.executeUpdate()
                }
            }

            val clients = seatSockets.values.toList()
            created.startAsHost(clients)
            val startMsg = StartGame(config.copy(seed = 0L))
            seatSockets.entries.forEach { (seat, conn) ->
                conn.send(startMsg)
                created.rebindPeer(seat, conn)
            }
        }

        override fun close() {
            controller?.close()
            controller = null
            seatSockets.values.forEach { it.close() }
            seatSockets.clear()
        }
    }

    private class LiveScoreRoom(
        private val code: String,
        initialSheet: ScoreSheet,
        initialRevision: Int,
        private val manager: RoomManager,
    ) : LiveRoom {
        private val mutex = Mutex()
        private val clients = ConcurrentHashMap<String, ServerSocketConnection>()
        private var sheet: ScoreSheet = initialSheet
        private var revision: Int = initialRevision

        suspend fun attach(conn: ServerSocketConnection) {
            clients[conn.peerId] = conn
            sendCurrent(conn)
        }

        fun detach(conn: ServerSocketConnection) {
            clients.remove(conn.peerId)
            conn.close()
        }

        suspend fun sendCurrent(conn: ServerSocketConnection) = mutex.withLock {
            conn.send(SheetState(revision = revision, sheet = sheet, acknowledged = 0))
        }

        suspend fun applyEdit(sender: ServerSocketConnection, edit: SheetEdit) = mutex.withLock {
            val rawNext = runCatching { edit.op.applyTo(sheet) }.getOrNull()
            if (rawNext == null) {
                sender.send(Rejected("invalid-sheet-op"))
                return
            }
            if (rawNext.players.size > MAX_SHEET_PLAYERS || rawNext.rounds.size > MAX_SHEET_ROUNDS) {
                sender.send(Rejected("sheet-limit-exceeded"))
                return
            }
            val next = rawNext.copy(
                players = rawNext.players.map { it.copy(name = it.name.take(MAX_SHEET_NAME_LEN)) },
            )
            sheet = next
            revision++
            val snapshot = sheet
            val rev = revision
            val encoded = protocolJson.encodeToString(ScoreSheet.serializer(), snapshot)
            val now = System.currentTimeMillis()
            manager.queuePersist {
                manager.db.withConnection { c ->
                    c.prepareStatement(
                        "UPDATE score_sheets SET revision = ?, sheet_json = ?, updated_at = ? WHERE room_code = ?",
                    ).use { ps ->
                        ps.setInt(1, rev)
                        ps.setString(2, encoded)
                        ps.setLong(3, now)
                        ps.setString(4, code)
                        ps.executeUpdate()
                    }
                    c.prepareStatement("UPDATE rooms SET updated_at = ? WHERE code = ?").use { ps ->
                        ps.setLong(1, now)
                        ps.setString(2, code)
                        ps.executeUpdate()
                    }
                }
            }
            clients.values.forEach { client ->
                val ack = if (client.peerId == sender.peerId) edit.seq else 0
                client.send(SheetState(revision = rev, sheet = snapshot, acknowledged = ack))
            }
        }

        override fun close() {
            clients.values.forEach { it.close() }
            clients.clear()
        }
    }

    companion object {
        private const val MAX_ROOMS_PER_USER = 10
        private const val MAX_OPTIONS_BYTES = 8 * 1024
        private const val MAX_WS_MSGS_PER_SECOND = 30
        private const val MAX_SHEET_PLAYERS = 24
        private const val MAX_SHEET_ROUNDS = 500
        private const val MAX_SHEET_NAME_LEN = 40
        private const val IDLE_ROOM_TTL_MS = 7L * 86_400_000L
    }
}
