package org.prolibertate.games.ui.game

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.euchre.CallTrump
import org.prolibertate.games.game.euchre.Discard
import org.prolibertate.games.game.euchre.EuchreOptions
import org.prolibertate.games.game.euchre.EuchrePhase
import org.prolibertate.games.game.euchre.EuchreRules
import org.prolibertate.games.game.euchre.OrderUp
import org.prolibertate.games.game.euchre.Pass

class EuchreTableIndicatorsTest {
    @get:Rule
    val strings = EnglishStringsRule()


    private fun initialState(seed: Long = 17L) = EuchreRules.initialState(
        TableConfig(
            gameId = GameCatalog.EUCHRE,
            seats = (0 until 4).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it % 2) },
            optionsJson = Json { encodeDefaults = true }.encodeToString(EuchreOptions()),
            seed = seed,
        ),
    )

    @Test
    fun `relativePosition and seatLabel map clockwise from localSeat`() {
        val expectedLabels = listOf("You", "Left", "Partner", "Right")
        for (localSeat in 0 until 4) {
            for (offset in 0 until 4) {
                val seat = (localSeat + offset) % 4
                val rel = euchreRelativePosition(seat, localSeat)
                assertEquals(offset, rel)
                assertEquals(expectedLabels[offset], euchreSeatLabel(rel))
            }
        }
    }

    @Test
    fun `passedSeatsInBidRound tracks passes across both bid rounds and clears afterward`() {
        val s0 = initialState().copy(dealer = 2, turn = 3, passes = 0)
        assertEquals(emptySet<Int>(), passedSeatsInBidRound(s0))

        val s1 = EuchreRules.applyMove(s0, 3, Pass)
        assertEquals(setOf(3), passedSeatsInBidRound(s1))

        val s2 = EuchreRules.applyMove(s1, 0, Pass)
        assertEquals(setOf(3, 0), passedSeatsInBidRound(s2))

        val s3 = EuchreRules.applyMove(s2, 1, Pass)
        assertEquals(setOf(3, 0, 1), passedSeatsInBidRound(s3))

        // 4th pass moves to BID_ROUND_2 and resets pass indicators.
        val r2 = EuchreRules.applyMove(s3, 2, Pass)
        assertEquals(EuchrePhase.BID_ROUND_2, r2.phase)
        assertEquals(emptySet<Int>(), passedSeatsInBidRound(r2))

        val r2p1 = EuchreRules.applyMove(r2, 3, Pass)
        assertEquals(setOf(3), passedSeatsInBidRound(r2p1))

        val r2p2 = EuchreRules.applyMove(r2p1, 0, Pass)
        assertEquals(setOf(3, 0), passedSeatsInBidRound(r2p2))

        val calledSuit = EuchreRules.legalMoves(r2p2, 1).filterIsInstance<CallTrump>().first()
        val playing = EuchreRules.applyMove(r2p2, 1, calledSuit)
        assertEquals(EuchrePhase.PLAYING, playing.phase)
        assertEquals(emptySet<Int>(), passedSeatsInBidRound(playing))
    }

    @Test
    fun `seatBidStatus and trumpCallerSummary reflect bidding, discarding, calling, and going alone`() {
        val start = initialState() // dealer = 0, turn = 1
        assertEquals(SeatBidStatus.BIDDING, seatBidStatus(start, 1))
        assertEquals(SeatBidStatus.NONE, seatBidStatus(start, 0))
        assertNull(trumpCallerSummary(start, localSeat = 0))

        val afterPass = EuchreRules.applyMove(start, 1, Pass)
        assertEquals(SeatBidStatus.PASSED, seatBidStatus(afterPass, 1))
        assertEquals(SeatBidStatus.BIDDING, seatBidStatus(afterPass, 2))

        // Seat 2 orders up alone -> enters DEALER_DISCARD for dealer 0.
        val ordered = EuchreRules.applyMove(afterPass, 2, OrderUp(alone = true))
        assertEquals(EuchrePhase.DEALER_DISCARD, ordered.phase)
        assertEquals(SeatBidStatus.DISCARDING, seatBidStatus(ordered, 0))
        assertEquals(SeatBidStatus.CALLED_ALONE, seatBidStatus(ordered, 2))
        assertEquals("Called by Partner · Alone", trumpCallerSummary(ordered, localSeat = 0))
        assertEquals("Called by Left · Alone", trumpCallerSummary(ordered, localSeat = 1))

        val discard = EuchreRules.legalMoves(ordered, 0).filterIsInstance<Discard>().first()
        val playing = EuchreRules.applyMove(ordered, 0, discard)
        assertEquals(EuchrePhase.PLAYING, playing.phase)
        assertEquals(SeatBidStatus.CALLED_ALONE, seatBidStatus(playing, 2))
        assertEquals(SeatBidStatus.SITTING_OUT, seatBidStatus(playing, 0))
        assertEquals(SeatBidStatus.NONE, seatBidStatus(playing, 1))
    }

    @Test
    fun `trumpCallerSummary reports normal non-alone call cleanly`() {
        val start = initialState() // dealer = 0, turn = 1
        val ordered = EuchreRules.applyMove(start, 1, OrderUp(alone = false))
        assertEquals(SeatBidStatus.CALLED_TRUMP, seatBidStatus(ordered, 1))
        assertEquals("Called by Left", trumpCallerSummary(ordered, localSeat = 0))
        assertEquals("Called by You", trumpCallerSummary(ordered, localSeat = 1))
        assertEquals("Called by Right", trumpCallerSummary(ordered, localSeat = 2))
        assertEquals("Called by Partner", trumpCallerSummary(ordered, localSeat = 3))
    }
}
