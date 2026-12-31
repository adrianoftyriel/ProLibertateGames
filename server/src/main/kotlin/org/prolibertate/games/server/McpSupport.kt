package org.prolibertate.games.server

import kotlinx.serialization.encodeToString
import org.prolibertate.games.game.GameRegistry
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.mcp.DebugSnapshotDto
import org.prolibertate.games.mcp.DebugSnapshotSummary
import org.prolibertate.games.mcp.DebugSnapshotUploadRequest
import org.prolibertate.games.mcp.GameEventEntry
import org.prolibertate.games.mcp.GameInspectionProvider
import org.prolibertate.games.mcp.InspectedSession
import org.prolibertate.games.mcp.InspectedSessionSummary
import org.prolibertate.games.net.online.AuthUser
import org.prolibertate.games.net.online.onlineJson
import java.util.UUID

class SnapshotException(val statusCode: Int, message: String) : RuntimeException(message)

/** SQLite storage for client-uploaded solo/local game debug snapshots. */
class DebugSnapshotStore(
    private val db: Database,
    private val maxRetained: Int = 200,
    private val maxPerUser: Int = 10,
) {
    fun save(user: AuthUser, req: DebugSnapshotUploadRequest): DebugSnapshotSummary {
        if (GameRegistry.byId(req.gameId) == null) {
            throw SnapshotException(400, "Unknown game: ${req.gameId}")
        }
        if (req.stateJson.length > MAX_STATE_BYTES) {
            throw SnapshotException(413, "Snapshot state exceeds ${MAX_STATE_BYTES / 1024} KB limit.")
        }
        val id = UUID.randomUUID().toString().substring(0, 12)
        val now = System.currentTimeMillis()
        val trimmedHistory = req.history.takeLast(100)
        val configJson = onlineJson.encodeToString(TableConfig.serializer(), req.config)
        val historyJson = onlineJson.encodeToString(trimmedHistory)
        val cleanNote = req.note.trim().take(400)
        val cleanSummary = req.summary.trim().take(240)

        db.transaction { c ->
            c.prepareStatement(
                """
                INSERT INTO debug_snapshots(id, user_id, game_id, note, config_json, local_seat, state_json, history_json, summary, created_at)
                VALUES(?,?,?,?,?,?,?,?,?,?)
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, id)
                ps.setString(2, user.id)
                ps.setString(3, req.gameId)
                ps.setString(4, cleanNote)
                ps.setString(5, configJson)
                ps.setInt(6, req.localSeat)
                ps.setString(7, req.stateJson)
                ps.setString(8, historyJson)
                ps.setString(9, cleanSummary)
                ps.setLong(10, now)
                ps.executeUpdate()
            }
            // Per-user retention prevents one user from evicting everyone else's snapshots.
            c.prepareStatement(
                """
                DELETE FROM debug_snapshots
                WHERE user_id = ? AND id NOT IN (
                    SELECT id FROM debug_snapshots WHERE user_id = ? ORDER BY created_at DESC LIMIT ?
                )
                """.trimIndent(),
            ).use { ps ->
                ps.setString(1, user.id)
                ps.setString(2, user.id)
                ps.setInt(3, maxPerUser)
                ps.executeUpdate()
            }
            c.prepareStatement(
                """
                DELETE FROM debug_snapshots
                WHERE id NOT IN (SELECT id FROM debug_snapshots ORDER BY created_at DESC LIMIT ?)
                """.trimIndent(),
            ).use { ps ->
                ps.setInt(1, maxRetained)
                ps.executeUpdate()
            }
        }
        return DebugSnapshotSummary(
            id = id,
            userId = user.id,
            username = user.username,
            gameId = req.gameId,
            note = cleanNote,
            summary = cleanSummary,
            localSeat = req.localSeat,
            eventCount = trimmedHistory.size,
            createdAtMillis = now,
        )
    }

    fun list(userIdFilter: String? = null, limit: Int = 50): List<DebugSnapshotSummary> = db.withConnection { c ->
        val sql = if (userIdFilter == null) {
            """
            SELECT s.id, s.user_id, u.username, s.game_id, s.note, s.summary, s.local_seat, s.history_json, s.created_at
            FROM debug_snapshots s
            LEFT JOIN users u ON u.id = s.user_id
            ORDER BY s.created_at DESC
            LIMIT ?
            """.trimIndent()
        } else {
            """
            SELECT s.id, s.user_id, u.username, s.game_id, s.note, s.summary, s.local_seat, s.history_json, s.created_at
            FROM debug_snapshots s
            LEFT JOIN users u ON u.id = s.user_id
            WHERE s.user_id = ?
            ORDER BY s.created_at DESC
            LIMIT ?
            """.trimIndent()
        }
        c.prepareStatement(sql).use { ps ->
            if (userIdFilter == null) {
                ps.setInt(1, limit.coerceIn(1, 100))
            } else {
                ps.setString(1, userIdFilter)
                ps.setInt(2, limit.coerceIn(1, 100))
            }
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        val events = runCatching {
                            onlineJson.decodeFromString<List<GameEventEntry>>(rs.getString("history_json")).size
                        }.getOrDefault(0)
                        add(
                            DebugSnapshotSummary(
                                id = rs.getString("id"),
                                userId = rs.getString("user_id"),
                                username = rs.getString("username").orEmpty(),
                                gameId = rs.getString("game_id"),
                                note = rs.getString("note"),
                                summary = rs.getString("summary"),
                                localSeat = rs.getInt("local_seat"),
                                eventCount = events,
                                createdAtMillis = rs.getLong("created_at"),
                            ),
                        )
                    }
                }
            }
        }
    }

    fun get(id: String): DebugSnapshotDto? = db.withConnection { c ->
        c.prepareStatement(
            """
            SELECT s.id, s.user_id, u.username, s.game_id, s.note, s.config_json, s.local_seat, s.state_json, s.history_json, s.summary, s.created_at
            FROM debug_snapshots s
            LEFT JOIN users u ON u.id = s.user_id
            WHERE s.id = ?
            """.trimIndent(),
        ).use { ps ->
            ps.setString(1, id.trim())
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                val config = runCatching {
                    onlineJson.decodeFromString(TableConfig.serializer(), rs.getString("config_json"))
                }.getOrNull() ?: return@use null
                val history = runCatching {
                    onlineJson.decodeFromString<List<GameEventEntry>>(rs.getString("history_json"))
                }.getOrDefault(emptyList())
                DebugSnapshotDto(
                    id = rs.getString("id"),
                    userId = rs.getString("user_id"),
                    username = rs.getString("username").orEmpty(),
                    gameId = rs.getString("game_id"),
                    note = rs.getString("note"),
                    config = config,
                    localSeat = rs.getInt("local_seat"),
                    stateJson = rs.getString("state_json"),
                    summary = rs.getString("summary"),
                    history = history,
                    createdAtMillis = rs.getLong("created_at"),
                )
            }
        }
    }

    fun delete(id: String, requester: AuthUser, isAdmin: Boolean) = db.withConnection { c ->
        val owner = c.prepareStatement("SELECT user_id FROM debug_snapshots WHERE id = ?").use { ps ->
            ps.setString(1, id)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        } ?: throw SnapshotException(404, "Snapshot not found.")
        if (!isAdmin && owner != requester.id) {
            throw SnapshotException(403, "You can only delete your own snapshots.")
        }
        c.prepareStatement("DELETE FROM debug_snapshots WHERE id = ?").use { ps ->
            ps.setString(1, id)
            ps.executeUpdate()
        }
    }

    companion object {
        const val MAX_STATE_BYTES = 512 * 1024
    }
}

/** Exposes both server rooms (live + SQLite) and uploaded client debug snapshots to MCP. */
class ServerInspectionProvider(
    private val rooms: RoomManager,
    private val snapshots: DebugSnapshotStore,
) : GameInspectionProvider {
    override val sourceName: String = "plg-server"

    override fun listSessions(): List<InspectedSessionSummary> {
        val roomItems = rooms.listInspectableGameRooms()
        val snapItems = snapshots.list().map { s ->
            InspectedSessionSummary(
                id = "snapshot:${s.id}",
                source = "uploaded-snapshot",
                gameId = s.gameId,
                status = "SNAPSHOT",
                summary = s.summary,
                isLive = false,
                hasAuthoritativeState = false,
                currentSeat = null,
                seatCount = 0,
                eventCount = s.eventCount,
                note = buildString {
                    if (s.username.isNotBlank()) append("@${s.username}")
                    if (s.note.isNotBlank()) {
                        if (isNotEmpty()) append(": ")
                        append(s.note)
                    }
                },
                updatedAtMillis = s.createdAtMillis,
            )
        }
        return (roomItems + snapItems).sortedByDescending { it.updatedAtMillis }
    }

    @Suppress("UNCHECKED_CAST")
    override fun getSession(id: String): InspectedSession? {
        val clean = id.trim()
        if (clean.startsWith("snapshot:", ignoreCase = true)) {
            val snapId = clean.substringAfter(':')
            val dto = snapshots.get(snapId) ?: return null
            val registered = GameRegistry.byId(dto.gameId) ?: return null
            val rules = registered.rules as GameRules<Any, Any>
            val state = runCatching { rules.decodeState(dto.stateJson) }.getOrNull() ?: return null
            return InspectedSession(
                id = "snapshot:${dto.id}",
                source = "uploaded-snapshot",
                gameId = dto.gameId,
                status = "SNAPSHOT",
                config = dto.config,
                localSeat = dto.localSeat,
                authoritative = false,
                rules = rules,
                state = state,
                history = dto.history,
                note = if (dto.username.isNotBlank() && dto.note.isNotBlank()) "@${dto.username}: ${dto.note}" else dto.note,
                updatedAtMillis = dto.createdAtMillis,
            )
        }
        return rooms.inspectGameRoom(clean)
    }
}
