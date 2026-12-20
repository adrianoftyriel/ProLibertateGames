package org.prolibertate.games.game.sequence

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SequenceTurnTest {

    private fun at(turn: Int, over: Boolean = false) = TurnObservation(turn, over)

    @Test
    fun `announces when the game opens on the local seat`() {
        assertTrue(shouldAnnounceTurn(null, at(0), localSeat = 0))
    }

    @Test
    fun `does not announce when the game opens on someone else`() {
        assertFalse(shouldAnnounceTurn(null, at(1), localSeat = 0))
    }

    @Test
    fun `announces on the step from an opponent into the local turn`() {
        assertTrue(shouldAnnounceTurn(at(1), at(0), localSeat = 0))
        assertTrue(shouldAnnounceTurn(at(2), at(1), localSeat = 1))
    }

    @Test
    fun `does not announce again for updates inside the same turn`() {
        // A dead-card exchange or a recomposition re-observes the same turn.
        assertFalse(shouldAnnounceTurn(at(0), at(0), localSeat = 0))
    }

    @Test
    fun `does not announce when play passes between opponents`() {
        assertFalse(shouldAnnounceTurn(at(1), at(2), localSeat = 0))
    }

    @Test
    fun `does not announce when the turn leaves the local seat`() {
        assertFalse(shouldAnnounceTurn(at(0), at(1), localSeat = 0))
    }

    @Test
    fun `never announces once the game is over`() {
        assertFalse(shouldAnnounceTurn(at(1), at(0, over = true), localSeat = 0))
        assertFalse(shouldAnnounceTurn(null, at(0, over = true), localSeat = 0))
    }

    @Test
    fun `a full round announces exactly once per local turn`() {
        val turns = listOf(0, 1, 2, 0, 1, 2, 0)
        var previous: TurnObservation? = null
        var announcements = 0
        for (turn in turns) {
            val now = at(turn)
            // Each state is observed twice, as repeated recompositions would.
            repeat(2) {
                if (shouldAnnounceTurn(previous, now, localSeat = 0)) announcements++
                previous = now
            }
        }
        assertTrue(announcements == 3)
    }
}
