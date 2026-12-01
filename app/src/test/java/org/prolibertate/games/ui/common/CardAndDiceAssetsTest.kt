package org.prolibertate.games.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit

class CardAndDiceAssetsTest {

    @Test
    fun `every suit maps to a distinct non-zero icon resource`() {
        val icons = Suit.entries.map { it.iconRes() }
        assertTrue(icons.all { it != 0 })
        assertEquals(Suit.entries.size, icons.distinct().size)
    }

    @Test
    fun `isOneEyedJack identifies only spades and hearts jacks`() {
        assertTrue(isOneEyedJack(Card(Rank.JACK, Suit.SPADES)))
        assertTrue(isOneEyedJack(Card(Rank.JACK, Suit.HEARTS)))
        assertFalse(isOneEyedJack(Card(Rank.JACK, Suit.CLUBS)))
        assertFalse(isOneEyedJack(Card(Rank.JACK, Suit.DIAMONDS)))
        assertFalse(isOneEyedJack(Card(Rank.QUEEN, Suit.SPADES)))
        assertFalse(isOneEyedJack(Card(Rank.KING, Suit.HEARTS)))
        assertFalse(isOneEyedJack(Card(Rank.WIZARD, Suit.SPADES)))
    }

    @Test
    fun `rankPipPositions returns exact counts and normalized coordinates`() {
        val pipRanks = listOf(
            Rank.TWO to 2,
            Rank.THREE to 3,
            Rank.FOUR to 4,
            Rank.FIVE to 5,
            Rank.SIX to 6,
            Rank.SEVEN to 7,
            Rank.EIGHT to 8,
            Rank.NINE to 9,
            Rank.TEN to 10,
        )
        pipRanks.forEach { (rank, expected) ->
            val pips = rankPipPositions(rank)
            assertEquals("pip count for $rank", expected, pips.size)
            assertTrue(
                "pip coordinates out of bounds for $rank",
                pips.all { it.x > 0f && it.x < 1f && it.y > 0f && it.y < 1f },
            )
        }

        listOf(Rank.ACE, Rank.JACK, Rank.QUEEN, Rank.KING, Rank.WIZARD, Rank.JESTER).forEach { rank ->
            assertTrue("expected no pip grid for $rank", rankPipPositions(rank).isEmpty())
        }
    }

    @Test
    fun `diePipPositions returns exact counts and normalized coordinates`() {
        for (face in 1..6) {
            val pips = diePipPositions(face)
            assertEquals("pip count for die $face", face, pips.size)
            assertTrue(
                "pip coordinates out of bounds for die $face",
                pips.all { (x, y) -> x > 0f && x < 1f && y > 0f && y < 1f },
            )
        }
        assertTrue(diePipPositions(0).isEmpty())
        assertTrue(diePipPositions(7).isEmpty())
    }
}
