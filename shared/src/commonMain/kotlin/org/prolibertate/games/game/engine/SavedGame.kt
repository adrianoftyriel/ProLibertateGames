package org.prolibertate.games.game.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock

/**
 * A game in progress, kept so it can be picked up after the app has been
 * closed.
 *
 * The match is stored the way the host holds it: the [config] it was dealt from
 * (seed, seats, options) and the whole authoritative [stateJson], hidden cards
 * included, as the game's own rules encode it. Nothing here knows what game it
 * is; [gameId] is only the name of the slot.
 */
@Serializable
data class SavedMatch(
    val gameId: String,
    val config: TableConfig,
    /** The seat the person at this device plays. */
    val localSeat: Int,
    val stateJson: String,
    /** Wall-clock milliseconds when the position was written. */
    val savedAtMillis: Long,
    /** A line saying how the game stands, from the rules' own summary. */
    val summary: String = "",
)

/** Platform persistence backend for [SavedGameStore]. */
interface SavedGameBackend {
    fun save(gameId: String, json: String)
    fun load(gameId: String): String?
    fun clear(gameId: String)
    fun listIds(): List<String>
}

/**
 * One saved game per game, backed by a [SavedGameBackend].
 *
 * One slot per game rather than a list: the player is mid-way through a game of
 * Chess or they are not. Starting a new one replaces it, which is what the
 * resume prompt on the setup screen says.
 *
 * Reads never throw: a payload that will not parse is a game that cannot be
 * resumed, so it is removed and reported as absent.
 */
class SavedGameStore(private val backend: SavedGameBackend) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Reentrant, so [all] can [load] while holding it. */
    private val lock = PlatformLock()

    private fun validateId(gameId: String): String {
        // The ids are catalogue constants, but they become file names, so
        // nothing that could climb out of the directory is let through.
        require(gameId.isNotBlank() && gameId.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            "Not a game id: $gameId"
        }
        return gameId
    }

    /** Writes [match] over whatever was saved for its game. */
    fun save(match: SavedMatch) = lock.withLock {
        val id = validateId(match.gameId)
        backend.save(id, json.encodeToString(SavedMatch.serializer(), match))
    }

    /** The saved game for [gameId], or null if there is none or it cannot be read. */
    fun load(gameId: String): SavedMatch? = lock.withLock {
        val id = validateId(gameId)
        val raw = backend.load(id) ?: return@withLock null
        val match = runCatching {
            json.decodeFromString(SavedMatch.serializer(), raw)
        }.getOrNull()
        if (match == null || match.gameId != id) {
            runCatching { backend.clear(id) }
            return@withLock null
        }
        match
    }

    /** Forgets the saved game for [gameId]. A no-op if there is none. */
    fun clear(gameId: String) = lock.withLock {
        backend.clear(validateId(gameId))
    }

    /** Every readable saved game, the most recently played first. */
    fun all(): List<SavedMatch> = lock.withLock {
        backend.listIds()
            .mapNotNull { id -> runCatching { load(id) }.getOrNull() }
            .sortedByDescending { it.savedAtMillis }
    }
}
