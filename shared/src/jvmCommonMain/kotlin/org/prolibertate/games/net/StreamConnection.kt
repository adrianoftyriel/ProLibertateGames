package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.OutputStream

/**
 * A [LineConnection] over a JVM stream pair, as a socket hands out.
 *
 * Closing goes to the raw streams, not the buffered wrappers. A reader parked
 * in [BufferedReader.readLine] holds the reader's own lock for the whole of the
 * blocking read, and [BufferedReader.close] wants that same lock — so closing
 * the wrapper from another thread waits for a read that only this close can
 * end. The writer needs no closing: every send flushes, so nothing is ever left
 * buffered in it.
 */
class StreamConnection(
    peerId: String,
    kind: TransportKind,
    private val input: InputStream,
    private val output: OutputStream,
    scope: CoroutineScope,
    private val onClosed: (StreamConnection) -> Unit = {},
    heartbeatMillis: Long = HEARTBEAT_MILLIS,
    silenceMillis: Long = SILENCE_MILLIS,
) : LineConnection(peerId, kind, scope, heartbeatMillis, silenceMillis) {

    private val reader: BufferedReader = input.bufferedReader()
    private val writer: BufferedWriter = output.bufferedWriter()

    init {
        start()
    }

    override fun readLine(): String? = reader.readLine()

    override fun writeLine(line: String) {
        writer.write(line)
        writer.newLine()
        writer.flush()
    }

    override fun closeReader() = reader.close()

    override fun closeLink() {
        runCatching { input.close() }
        runCatching { output.close() }
        onClosed(this)
    }

    private companion object {
        const val HEARTBEAT_MILLIS = 5_000L
        const val SILENCE_MILLIS = 25_000L
    }
}
