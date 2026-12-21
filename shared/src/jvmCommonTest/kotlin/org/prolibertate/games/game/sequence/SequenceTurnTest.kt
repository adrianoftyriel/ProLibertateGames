package org.prolibertate.games.game.sequence

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class SequenceTurnTest {

    private fun at(turn: Int, over: Boolean = false) = TurnObservation(turn, over)

    @Test
    fun `announces when the game opens on the local seat`() {
        assertTrue(shouldAnnounceTurn(null, at(0), localSeat = 0, multiplayer = true))
    }

    @Test
    fun `does not announce when the game opens on someone else`() {
        assertFalse(shouldAnnounceTurn(null, at(1), localSeat = 0, multiplayer = true))
    }

    @Test
    fun `announces on the step from an opponent into the local turn`() {
        assertTrue(shouldAnnounceTurn(at(1), at(0), localSeat = 0, multiplayer = true))
        assertTrue(shouldAnnounceTurn(at(2), at(1), localSeat = 1, multiplayer = true))
    }

    @Test
    fun `does not announce again for updates inside the same turn`() {
        // A dead-card exchange or a recomposition re-observes the same turn.
        assertFalse(shouldAnnounceTurn(at(0), at(0), localSeat = 0, multiplayer = true))
    }

    @Test
    fun `does not announce when play passes between opponents`() {
        assertFalse(shouldAnnounceTurn(at(1), at(2), localSeat = 0, multiplayer = true))
    }

    @Test
    fun `does not announce when the turn leaves the local seat`() {
        assertFalse(shouldAnnounceTurn(at(0), at(1), localSeat = 0, multiplayer = true))
    }

    @Test
    fun `never announces once the game is over`() {
        assertFalse(shouldAnnounceTurn(at(1), at(0, over = true), localSeat = 0, multiplayer = true))
        assertFalse(shouldAnnounceTurn(null, at(0, over = true), localSeat = 0, multiplayer = true))
    }

    @Test
    fun `never announces in computer-opponent-only games`() {
        assertFalse(shouldAnnounceTurn(null, at(0), localSeat = 0, multiplayer = false))
        assertFalse(shouldAnnounceTurn(at(1), at(0), localSeat = 0, multiplayer = false))
        assertFalse(shouldAnnounceTurn(at(2), at(1), localSeat = 1, multiplayer = false))
    }

    @Test
    fun `TableConfig isMultiplayer distinguishes solo vs AI from human opponents`() {
        fun configOf(vararg kinds: PlayerKind) = TableConfig(
            gameId = "sequence",
            seats = kinds.mapIndexed { i, kind -> PlayerSlot(seat = i, name = "", kind = kind, team = i % 2) },
            optionsJson = "{}",
            seed = 1L,
        )

        assertFalse(configOf(PlayerKind.HUMAN_LOCAL, PlayerKind.AI).isMultiplayer)
        assertFalse(configOf(PlayerKind.HUMAN_LOCAL, PlayerKind.AI, PlayerKind.AI, PlayerKind.AI).isMultiplayer)
        assertTrue(configOf(PlayerKind.HUMAN_LOCAL, PlayerKind.HUMAN_REMOTE).isMultiplayer)
        assertTrue(configOf(PlayerKind.HUMAN_LOCAL, PlayerKind.HUMAN_REMOTE, PlayerKind.AI, PlayerKind.AI).isMultiplayer)
        assertTrue(configOf(PlayerKind.HUMAN_LOCAL, PlayerKind.HUMAN_LOCAL).isMultiplayer)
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
                if (shouldAnnounceTurn(previous, now, localSeat = 0, multiplayer = true)) announcements++
                previous = now
            }
        }
        assertTrue(announcements == 3)
    }
}
