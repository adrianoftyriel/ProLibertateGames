package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import org.prolibertate.games.platform.AtomicFlag
import org.prolibertate.games.platform.IoDispatcher
import kotlin.concurrent.Volatile
import kotlin.time.TimeSource

/**
 * Newline-delimited JSON over a byte link.
 *
 * Line framing keeps this debuggable — you can watch a session with netcat —
 * and JSON payloads never contain a raw newline, so the framing is safe.
 *
 * The framing, the heartbeat and the rules for how a link ends live here; a
 * platform supplies only the blocking I/O ([readLine], [writeLine]) and the
 * means to cut the link ([closeLink]). A subclass calls [start] at the end of
 * its own construction, once the link it reads from exists.
 */
abstract class LineConnection(
    final override val peerId: String,
    final override val kind: TransportKind,
    private val scope: CoroutineScope,
    /** How often a link with nothing to say is pinged. */
    private val heartbeatMillis: Long = HEARTBEAT_MILLIS,
    /** How long a link may go completely silent before it counts as gone. */
    private val silenceMillis: Long = SILENCE_MILLIS,
) : Connection {

    /** Blocks for the next line, without its newline; null once the peer has hung up. */
    protected abstract fun readLine(): String?

    /** Writes [line] and a newline and flushes them. Throws if the link is broken. */
    protected abstract fun writeLine(line: String)

    /** Closes the reading side from the reader's own thread, once reading is over. */
    protected open fun closeReader() = Unit

    /**
     * Lets go of the link so that a blocked [readLine] returns or throws. Called
     * once, from any thread, including the one drawing the screen.
     */
    protected abstract fun closeLink()

    private val writeLock = Mutex()
    private val closed = AtomicFlag(false)
    private val closedState = MutableStateFlow(false)

    /**
     * Whether this end closed the link on purpose, as leaving a game does.
     *
     * Kept apart from [closed] because the two answer different questions. A
     * link is closed either way; only one of the two ways is worth telling
     * anybody about, and the heartbeat closes links that very much are.
     */
    private val closedOnPurpose = AtomicFlag(false)

    /**
     * When the peer was last heard from, on the monotonic clock.
     *
     * Wall time would do the wrong thing across a clock adjustment, and
     * SystemClock is Android's, which the unit tests do not have.
     */
    @Volatile
    private var lastHeard = TimeSource.Monotonic.markNow()

    private val _incoming = MutableSharedFlow<NetMessage>(replay = 0, extraBufferCapacity = 64)
    override val incoming: SharedFlow<NetMessage> = _incoming

    override val isOpen: Boolean get() = !closed.get()

    protected fun start() {
        lastHeard = TimeSource.Monotonic.markNow()
        scope.launch(IoDispatcher) {
            var droppedByPeer = false
            try {
                while (isActive && !closed.get()) {
                    val line = readLine()
                    if (line == null) {
                        droppedByPeer = true
                        break
                    }
                    // Anything at all counts as a sign of life, including a line
                    // this version cannot make sense of: the point is that the
                    // peer is still there and still talking.
                    lastHeard = TimeSource.Monotonic.markNow()
                    if (line.isBlank()) continue
                    val message = runCatching {
                        protocolJson.decodeFromString<NetMessage>(line)
                    }.getOrNull() ?: continue // ignore anything we can't parse
                    // The heartbeat is the transport's own business and stops
                    // here. Answering on this thread is safe: send() hops to IO,
                    // which is where this already is.
                    when (message) {
                        is Ping -> send(Pong)
                        is Pong -> Unit
                        else -> {
                            // A fast peer (e.g. a client sending Hello the instant TCP
                            // connects) can deliver its first message on IoDispatcher
                            // before the host's lobby coroutine has subscribed to
                            // incoming. Holding delivery until a collector attaches
                            // ensures the opening handshake is never silently dropped.
                            if (_incoming.subscriptionCount.value == 0) {
                                combine(_incoming.subscriptionCount, closedState) { count, isClosed ->
                                    count > 0 || isClosed
                                }.first { it }
                            }
                            if (!closed.get()) _incoming.emit(message)
                        }
                    }
                }
            } catch (_: Exception) {
                // A dropped link is normal: someone walked out of range or
                // closed the app. Fall through to close().
                droppedByPeer = true
            } finally {
                // Safe here and nowhere else: this thread owns the reader, so it
                // is the only one that can close it without waiting. See close().
                runCatching { closeReader() }
                val deliberate = closedOnPurpose.get()
                shutdown()
                // A link that died on its own reaches the screens on the same
                // channel as everything else, so losing a player is something the
                // other end finds out about the same way it finds out about a
                // move. Withdrawing deliberately needs no announcement, and the
                // emit is not cancellable — the whole point of it is to arrive
                // while everything around it is being torn down.
                if (droppedByPeer && !deliberate) {
                    withContext(NonCancellable) { runCatching { _incoming.emit(Bye) } }
                }
            }
        }

        // Keeps the link warm and, more to the point, keeps it answerable: a
        // link nobody has spoken on cannot be told from a link that no longer
        // exists, and between two turns of a card game that is most of the game.
        scope.launch(IoDispatcher) {
            while (isActive && !closed.get()) {
                delay(heartbeatMillis)
                if (closed.get()) break
                val silentFor = lastHeard.elapsedNow().inWholeMilliseconds
                if (silentFor > silenceMillis) {
                    // Closing the link is what unblocks the read; the reader
                    // then announces the drop from its own thread, exactly as it
                    // would for a peer that had hung up.
                    shutdown()
                    break
                }
                send(Ping)
            }
        }
    }

    override suspend fun send(message: NetMessage) {
        if (closed.get()) return
        withContext(IoDispatcher) {
            // One message at a time. The framing is what makes a line a message,
            // and a write is three calls — the text, the newline, the flush — so
            // two of them running at once would splice one message through the
            // middle of another and neither would arrive. The heartbeat is what
            // makes that likely: it writes on its own schedule, without caring
            // what the game happens to be sending.
            writeLock.withLock {
                try {
                    writeLine(protocolJson.encodeToString<NetMessage>(message))
                } catch (_: Exception) {
                    // Not close(): a write that failed is a link that broke, and
                    // the screen has to hear about that. Going through close()
                    // here used to mark it deliberate, so a player whose link
                    // had died tapped a board that answered nothing and was
                    // never told why.
                    shutdown()
                }
            }
        }
    }

    /**
     * Safe to call from any thread, including the one drawing the screen.
     *
     * Only the raw link is cut here, and that is deliberate: a reader parked in
     * a blocking read may hold locks of its own that closing its wrapper from
     * another thread would wait on, and the caller is usually the main thread
     * leaving a game. Cutting the link is what actually ends the read; the
     * reader coroutine then unblocks and closes its own side on its own thread.
     */
    override fun close() {
        closedOnPurpose.set(true)
        shutdown()
    }

    /** Lets go of the link without saying anything about why. */
    protected fun shutdown() {
        if (!closed.compareAndSet(false, true)) return
        closedState.value = true
        closeLink()
    }

    private companion object {
        /**
         * Often enough to hold an access point's idea of the association open
         * and to notice a dead link inside a turn, seldom enough that it is a
         * few dozen bytes a minute.
         */
        const val HEARTBEAT_MILLIS = 5_000L

        /**
         * Several missed beats rather than one. A phone with its screen off
         * answers late — the radio is in power save and the timer that would
         * have sent the ping is deferred — and a link is not dead just because
         * it is slow.
         */
        const val SILENCE_MILLIS = 25_000L
    }
}
