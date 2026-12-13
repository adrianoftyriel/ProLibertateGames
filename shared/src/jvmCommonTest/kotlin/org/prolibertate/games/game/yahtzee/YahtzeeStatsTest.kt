package org.prolibertate.games.game.yahtzee

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YahtzeeStatsTest {
    private fun game(total: Int, bonus: Boolean = false, yahtzees: Int = 0, won: Boolean = true) =
        YahtzeeRecord(total, bonus, yahtzees, zeros = 0, players = 2, won = won)

    @Test
    fun firstGameHasNothingToCompareTo() {
        val c = compareToHistory(emptyList(), game(200))
        assertEquals(1, c.rank)
        assertEquals(0, c.previousGames)
        assertNull(c.bestBefore)
        assertNull(c.averageBefore)
    }

    @Test
    fun ranksAgainstPreviousGames() {
        val history = listOf(game(150, bonus = true, yahtzees = 1), game(250), game(200, won = false))
        val c = compareToHistory(history, game(220))
        assertEquals(2, c.rank)
        assertEquals(4, c.gamesRanked)
        assertEquals(250, c.bestBefore)
        assertEquals(200.0, c.averageBefore!!, 0.001)
        assertEquals(1, c.yahtzeesBefore)
    }
}
