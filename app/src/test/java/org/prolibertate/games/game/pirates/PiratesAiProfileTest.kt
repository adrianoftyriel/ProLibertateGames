package org.prolibertate.games.game.pirates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles

class PiratesAiProfileTest {

    private fun playout(ai: PiratesAi, steps: Int): List<PiratesMove> {
        var state = PiratesRules.initialState(PiratesOptions(level = PiratesLevel.CASUAL))
        val chosen = mutableListOf<PiratesMove>()
        repeat(steps) {
            if (PiratesRules.isFinished(state)) return chosen
            val seat = PiratesRules.currentSeat(state) ?: return chosen
            val legal = PiratesRules.legalMoves(state, seat)
            if (legal.isEmpty()) return chosen
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", move in legal)
            chosen += move
            state = PiratesRules.applyMove(state, seat, move)
        }
        return chosen
    }

    @Test
    fun everyLevelAndStyleReturnsLegalMoves() {
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.MIXED)) {
            for (seed in 0L..5L) {
                assertTrue(playout(PiratesAi(AiProfiles(difficulty, seed)), 12).isNotEmpty())
            }
        }
        for (seed in 0L..3L) {
            assertTrue(playout(PiratesAi(AiProfiles(AiDifficulty.HARD, seed)), 4).isNotEmpty())
        }
    }

    @Test
    fun defaultProfilePlaysAsBefore() {
        val plain = playout(PiratesAi(), 10)
        val medium = playout(PiratesAi(AiProfiles(AiDifficulty.MEDIUM, 77L)), 10)
        assertEquals(plain, medium)
    }
}
