package org.prolibertate.games.game.engine

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.SystemFileSystem
import org.prolibertate.games.platform.withLock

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
class SavedGameStore(
    private val directory: Path,
    private val fileSystem: FileSystem = SystemFileSystem,
) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Reentrant, so [all] can [load] while holding it. */
    private val lock = PlatformLock()

    private fun fileFor(gameId: String): Path {
        // The ids are catalogue constants, but they become file names, so
        // nothing that could climb out of the directory is let through.
        require(gameId.isNotBlank() && gameId.all { it.isLetterOrDigit() || it == '_' || it == '-' }) {
            "Not a game id: $gameId"
        }
        return directory / "$gameId.json"
    }

    private fun isFile(path: Path): Boolean = fileSystem.metadataOrNull(path)?.isRegularFile == true

    /** Writes [match] over whatever was saved for its game. */
    fun save(match: SavedMatch) = lock.withLock {
        fileSystem.createDirectories(directory)
        val target = fileFor(match.gameId)
        val temp = directory / "${match.gameId}.json.tmp"
        fileSystem.write(temp) { writeUtf8(json.encodeToString(SavedMatch.serializer(), match)) }
        try {
            fileSystem.atomicMove(temp, target)
        } catch (_: IOException) {
            // Some file systems will not rename over an existing file.
            fileSystem.delete(target, mustExist = false)
            try {
                fileSystem.atomicMove(temp, target)
            } catch (e: IOException) {
                throw IllegalStateException("Could not write the saved game", e)
            }
        }
    }

    /** The saved game for [gameId], or null if there is none or it cannot be read. */
    fun load(gameId: String): SavedMatch? = lock.withLock {
        val file = fileFor(gameId)
        if (!isFile(file)) return@withLock null
        val match = runCatching {
            json.decodeFromString(SavedMatch.serializer(), fileSystem.read(file) { readUtf8() })
        }.getOrNull()
        if (match == null || match.gameId != gameId) {
            runCatching { fileSystem.delete(file, mustExist = false) }
            return@withLock null
        }
        match
    }

    /** Forgets the saved game for [gameId]. A no-op if there is none. */
    fun clear(gameId: String) = lock.withLock {
        fileSystem.delete(fileFor(gameId), mustExist = false)
    }

    /** Every readable saved game, the most recently played first. */
    fun all(): List<SavedMatch> = lock.withLock {
        val files = fileSystem.listOrNull(directory)
            ?.filter { it.name.endsWith(".json") && isFile(it) }
            ?: return@withLock emptyList()
        files
            .mapNotNull { file -> runCatching { load(file.name.removeSuffix(".json")) }.getOrNull() }
            .sortedByDescending { it.savedAtMillis }
    }
}
