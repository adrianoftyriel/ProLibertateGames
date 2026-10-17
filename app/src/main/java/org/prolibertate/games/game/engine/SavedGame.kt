package org.prolibertate.games.game.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A game in progress, kept so it can be picked up again after the app has been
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

/**
 * One saved game per game, kept as a file each under [directory].
 *
 * One slot per game rather than a list: the player is mid-way through a game of
 * Chess or they are not. Starting a new one replaces it, which is what the
 * resume prompt on the setup screen says.
 *
 * Writes are atomic — the position goes to a temporary file that is then moved
 * over the real one — so being killed half way through a save leaves the
 * previous position, not half of the new one. Reads never throw: a file that
 * will not parse is a game that cannot be resumed, so it is removed and reported
 * as absent.
 */
class SavedGameStore(private val directory: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun fileFor(gameId: String): File {
        // The ids are catalogue constants, but they become file names, so
        // nothing that could climb out of the directory is let through.
        require(gameId.isNotBlank() && gameId.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            "Not a game id: $gameId"
        }
        return File(directory, "$gameId.json")
    }

    /** Writes [match] over whatever was saved for its game. */
    @Synchronized
    fun save(match: SavedMatch) {
        directory.mkdirs()
        val target = fileFor(match.gameId)
        val temp = File(directory, "${match.gameId}.json.tmp")
        temp.writeText(json.encodeToString(SavedMatch.serializer(), match))
        if (!temp.renameTo(target)) {
            // Some file systems will not rename over an existing file.
            target.delete()
            check(temp.renameTo(target)) { "Could not write the saved game" }
        }
    }

    /** The saved game for [gameId], or null if there is none or it cannot be read. */
    @Synchronized
    fun load(gameId: String): SavedMatch? {
        val file = fileFor(gameId)
        if (!file.isFile) return null
        val match = runCatching {
            json.decodeFromString(SavedMatch.serializer(), file.readText())
        }.getOrNull()
        if (match == null || match.gameId != gameId) {
            file.delete()
            return null
        }
        return match
    }

    /** Forgets the saved game for [gameId]. A no-op if there is none. */
    @Synchronized
    fun clear(gameId: String) {
        fileFor(gameId).delete()
    }

    /** Every readable saved game, the most recently played first. */
    @Synchronized
    fun all(): List<SavedMatch> {
        val files = directory.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files
            .mapNotNull { file -> runCatching { load(file.name.removeSuffix(".json")) }.getOrNull() }
            .sortedByDescending { it.savedAtMillis }
    }
}
