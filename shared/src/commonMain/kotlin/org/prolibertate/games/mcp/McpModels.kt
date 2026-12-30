package org.prolibertate.games.mcp

import kotlinx.serialization.Serializable
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.game.engine.TableConfig

/** A single recorded move or state transition in a match's ring buffer. */
@Serializable
data class GameEventEntry(
    val seq: Int,
    val timestampMillis: Long,
    val seat: Int? = null,
    val actor: String,
    val moveJson: String? = null,
    val summary: String = "",
    val note: String = "",
)

/** Request body uploaded by web/mobile/desktop clients to share a solo or local game snapshot. */
@Serializable
data class DebugSnapshotUploadRequest(
    val gameId: String,
    val note: String = "",
    val config: TableConfig,
    val localSeat: Int = 0,
    val stateJson: String,
    val summary: String = "",
    val history: List<GameEventEntry> = emptyList(),
)

/** Lightweight summary of an uploaded debug snapshot. */
@Serializable
data class DebugSnapshotSummary(
    val id: String,
    val userId: String,
    val username: String = "",
    val gameId: String,
    val note: String = "",
    val summary: String = "",
    val localSeat: Int = 0,
    val eventCount: Int = 0,
    val createdAtMillis: Long = 0L,
)

/** Full uploaded debug snapshot returned by API / MCP inspection. */
@Serializable
data class DebugSnapshotDto(
    val id: String,
    val userId: String,
    val username: String = "",
    val gameId: String,
    val note: String = "",
    val config: TableConfig,
    val localSeat: Int = 0,
    val stateJson: String,
    val summary: String = "",
    val history: List<GameEventEntry> = emptyList(),
    val createdAtMillis: Long = 0L,
)

/** Admin-facing metadata for an MCP Bearer token (never contains the raw token). */
@Serializable
data class McpTokenDto(
    val id: String,
    val label: String,
    val createdAtMillis: Long,
    val lastUsedAtMillis: Long? = null,
    val revoked: Boolean = false,
)

@Serializable
data class AdminCreateMcpTokenRequest(
    val label: String = "",
)

@Serializable
data class AdminCreateMcpTokenResponse(
    val tokenInfo: McpTokenDto,
    val token: String,
    val endpointUrl: String,
)

/** Summary returned by [GameInspectionProvider.listSessions]. */
@Serializable
data class InspectedSessionSummary(
    val id: String,
    val source: String,
    val gameId: String,
    val status: String,
    val summary: String,
    val isLive: Boolean,
    val hasAuthoritativeState: Boolean,
    val currentSeat: Int? = null,
    val seatCount: Int = 0,
    val eventCount: Int = 0,
    val note: String = "",
    val updatedAtMillis: Long = 0L,
)

/** Full inspectable game session backed by live memory, SQLite room, snapshot, or saved game. */
class InspectedSession(
    val id: String,
    val source: String,
    val gameId: String,
    val status: String,
    val config: TableConfig,
    val localSeat: Int? = null,
    val authoritative: Boolean,
    val rules: GameRules<Any, Any>,
    val state: Any,
    val history: List<GameEventEntry>,
    val note: String = "",
    val updatedAtMillis: Long = 0L,
)

/** Read-only source of game sessions for [GameInspectorService]. */
interface GameInspectionProvider {
    val sourceName: String
    fun listSessions(): List<InspectedSessionSummary>
    fun getSession(id: String): InspectedSession?
    fun listSavedGames(): List<SavedMatch> = emptyList()
}
