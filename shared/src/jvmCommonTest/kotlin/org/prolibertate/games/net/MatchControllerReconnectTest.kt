package org.prolibertate.games.net

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.checkers.CheckersAi
import org.prolibertate.games.game.checkers.CheckersMove
import org.prolibertate.games.game.checkers.CheckersRules
import org.prolibertate.games.game.checkers.CheckersState
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class MatchControllerReconnectTest {

    private class FakeConnection(override val peerId: String) : Connection {
        override val kind: TransportKind = TransportKind.ONLINE
        override var isOpen: Boolean = true
        private val _incoming = MutableSharedFlow<NetMessage>(replay = 0, extraBufferCapacity = 32)
        override val incoming: SharedFlow<NetMessage> = _incoming
        val sent = mutableListOf<NetMessage>()

        override suspend fun send(message: NetMessage) {
            synchronized(sent) { sent.add(message) }
        }

        suspend fun emitFromClient(message: NetMessage) {
            _incoming.emit(message)
        }

        override fun close() {
            isOpen = false
        }
    }

    @Test
    fun reconnectedPeerWithNewPeerIdStillReceivesPublishedMoves() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val config = TableConfig(
                gameId = GameCatalog.CHECKERS,
                seats = listOf(
                    PlayerSlot(0, "Host", PlayerKind.HUMAN_REMOTE, 0, peerId = "p0-old"),
                    PlayerSlot(1, "Guest", PlayerKind.HUMAN_REMOTE, 1, peerId = "p1-old"),
                ),
                optionsJson = "{}",
                seed = 123L,
            )
            val controller = MatchController<CheckersState, CheckersMove>(
                rules = CheckersRules,
                ai = CheckersAi(AiProfiles(config)),
                config = config,
                scope = scope,
                role = MatchController.Role.HOST,
                localSeats = emptySet(),
                primarySeat = 0,
            )
            val c0Old = FakeConnection("p0-old")
            val c1Old = FakeConnection("p1-old")
            controller.startAsHost(listOf(c0Old, c1Old))
            repeat(50) {
                if (controller.state.value != null) return@repeat
                delay(20)
            }

            // Both players reconnect with brand new peerIds (exact web reconnect scenario)
            val c0New = FakeConnection("p0-new")
            val c1New = FakeConnection("p1-new")
            controller.rebindPeer(0, c0New)
            controller.rebindPeer(1, c1New)
            delay(100)

            val beforeC0 = synchronized(c0New.sent) { c0New.sent.count { it is StateSync } }
            val beforeC1 = synchronized(c1New.sent) { c1New.sent.count { it is StateSync } }
            val current = controller.state.value!!
            val turnSeat = CheckersRules.currentSeat(current)!!
            val firstMove = CheckersRules.legalMoves(current, turnSeat).first()
            val moverConn = if (turnSeat == 0) c0New else c1New
            moverConn.emitFromClient(MoveIntent(CheckersRules.encodeMove(firstMove)))
            delay(200)

            val afterC0 = synchronized(c0New.sent) { c0New.sent.count { it is StateSync } }
            val afterC1 = synchronized(c1New.sent) { c1New.sent.count { it is StateSync } }
            assertTrue("Reconnected seat 0 must receive published move (before=$beforeC0, after=$afterC0)", afterC0 > beforeC0)
            assertTrue("Reconnected seat 1 must receive published move (before=$beforeC1, after=$afterC1)", afterC1 > beforeC1)
            val maxSeqC0 = synchronized(c0New.sent) { c0New.sent.filterIsInstance<StateSync>().maxOf { it.seq } }
            val maxSeqC1 = synchronized(c1New.sent) { c1New.sent.filterIsInstance<StateSync>().maxOf { it.seq } }
            assertTrue("Seat 0 must see seq >= 2 (got $maxSeqC0)", maxSeqC0 >= 2)
            assertTrue("Seat 1 must see seq >= 2 (got $maxSeqC1)", maxSeqC1 >= 2)
            controller.close()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun rebindPeerDuringAiThinkDelayDoesNotStallAiTurn() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val config = TableConfig(
                gameId = GameCatalog.CHECKERS,
                seats = listOf(
                    PlayerSlot(0, "Host", PlayerKind.HUMAN_REMOTE, 0, peerId = "p0-old"),
                    PlayerSlot(1, "Bot", PlayerKind.AI, 1),
                ),
                optionsJson = "{}",
                seed = 123L,
            )
            val controller = MatchController<CheckersState, CheckersMove>(
                rules = CheckersRules,
                ai = CheckersAi(AiProfiles(config)),
                config = config,
                scope = scope,
                role = MatchController.Role.HOST,
                localSeats = emptySet(),
                primarySeat = 0,
                aiThinkingMillis = { 400L },
            )
            val c0Old = FakeConnection("p0-old")
            controller.startAsHost(listOf(c0Old))
            repeat(50) {
                if (controller.state.value != null) return@repeat
                delay(20)
            }

            // Human seat 0 makes a move; AI seat 1 starts its 400ms think delay on host scope.
            val startState = controller.state.value!!
            val firstMove = CheckersRules.legalMoves(startState, 0).first()
            c0Old.emitFromClient(MoveIntent(CheckersRules.encodeMove(firstMove)))
            delay(100)

            // Reconnect seat 0 mid-AI-think (cancels p0-old reader job; must NOT cancel idleJob!).
            val c0New = FakeConnection("p0-new")
            controller.rebindPeer(0, c0New)

            // Wait for AI turn to finish and publish back to seat 0.
            var advancedToHuman = false
            repeat(40) {
                val st = controller.state.value
                if (st != null && CheckersRules.currentSeat(st) == 0 && st != startState) {
                    advancedToHuman = true
                    return@repeat
                }
                delay(50)
            }
            assertTrue("AI turn must complete even when seat 0 reconnects during AI think delay", advancedToHuman)
            controller.close()
        } finally {
            scope.cancel()
        }
    }
}
