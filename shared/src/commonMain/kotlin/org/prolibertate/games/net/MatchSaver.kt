package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.platform.IoDispatcher
import org.prolibertate.games.platform.currentTimeMillis
import org.prolibertate.games.platform.withLock
import org.prolibertate.games.platform.PlatformLock

/**
 * Keeps the position of one table on disk as it is played.
 *
 * It is fed every position the host reaches ([offer]) and writes the newest one
 * off the main thread. Positions that arrive while a write is under way are
 * dropped in favour of the latest — a computer's turn can be several moves in a
 * second, and only where the game stands matters. A finished game is not kept:
 * its slot is cleared, so a won game is not offered back as one to resume.
 *
 * [flush] writes whatever has not been written yet, on the caller's thread. It
 * is what makes leaving the table, or the app going to the background, safe: the
 * background writer may not have caught up, and the process may not be given the
 * chance to let it.
 */
class MatchSaver(
    private val store: SavedGameStore,
    private val gameId: String,
    private val config: TableConfig,
    private val localSeat: Int,
    private val scope: CoroutineScope,
    private val clock: () -> Long = ::currentTimeMillis,
) {
    private val latest = MutableStateFlow<MatchController.HostSnapshot?>(null)
    private var worker: Job? = null
    private var written: MatchController.HostSnapshot? = null
    private var discarded = false
    private val lock = PlatformLock()

    /** Starts the background writer. */
    fun start() {
        worker = scope.launch(IoDispatcher) {
            latest.filterNotNull().collectLatest { write(it) }
        }
    }

    /** Hands over the newest position. Cheap: the encoding happens on the writer. */
    fun offer(snapshot: MatchController.HostSnapshot) {
        latest.value = snapshot
    }

    /** Writes the newest position now if the writer has not already. */
    fun flush() {
        latest.value?.let { write(it) }
    }

    /** The game was ended on purpose: forget the saved position and write no more. */
    fun discard() {
        lock.withLock {
            discarded = true
            worker?.cancel()
            worker = null
            runCatching { store.clear(gameId) }
        }
    }

    fun stop() {
        worker?.cancel()
        worker = null
    }

    private fun write(snapshot: MatchController.HostSnapshot) {
        lock.withLock {
            if (discarded || snapshot === written) return
            written = snapshot
            // Saving is a courtesy to the player: a full disk must not take the game
            // down with it.
            runCatching {
                if (snapshot.finished) {
                    store.clear(gameId)
                } else {
                    store.save(
                        SavedMatch(
                            gameId = gameId,
                            config = config,
                            localSeat = localSeat,
                            stateJson = snapshot.stateJson(),
                            savedAtMillis = clock(),
                            summary = snapshot.summary,
                        ),
                    )
                }
            }
        }
    }
}
