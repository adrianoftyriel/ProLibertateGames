package org.prolibertate.games.mcp

import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock

/** Read-only snapshot taken from a live [org.prolibertate.games.net.MatchController]. */
class LiveMatchInspection(
    val id: String,
    val gameId: String,
    val config: TableConfig,
    val localSeat: Int,
    val onlineRoomCode: String?,
    val authoritative: Boolean,
    val rules: GameRules<Any, Any>,
    val state: Any,
    val history: List<GameEventEntry>,
    val sequence: Int,
    val updatedAtMillis: Long,
)

/**
 * Tracks the currently active match in a client app so both the opt-in local
 * desktop MCP server and the client's "Upload debug snapshot" action can read
 * live game state and recent move history without coupling UI screens to MCP.
 */
object ActiveMatchRegistry {
    private val lock = PlatformLock()
    private var activeId: String? = null
    private var provider: (() -> LiveMatchInspection?)? = null

    fun register(id: String, read: () -> LiveMatchInspection?) = lock.withLock {
        activeId = id
        provider = read
    }

    fun clear(id: String) = lock.withLock {
        if (activeId == id) {
            activeId = null
            provider = null
        }
    }

    fun current(): LiveMatchInspection? = lock.withLock { provider }?.invoke()

    fun buildUploadRequest(note: String = ""): DebugSnapshotUploadRequest? {
        val snap = current() ?: return null
        return DebugSnapshotUploadRequest(
            gameId = snap.gameId,
            note = note.trim().take(400),
            config = snap.config,
            localSeat = snap.localSeat,
            stateJson = snap.rules.encodeState(snap.state),
            summary = snap.rules.summary(snap.state),
            history = snap.history,
        )
    }
}
