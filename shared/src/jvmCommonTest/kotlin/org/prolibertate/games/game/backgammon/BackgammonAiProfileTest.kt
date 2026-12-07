package org.prolibertate.games.game.backgammon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles

class BackgammonAiProfileTest {

    private fun playout(ai: BackgammonAi, seed: Long, steps: Int): List<BackgammonMove> {
        var state = BackgammonRules.initialState(BackgammonOptions(), seed)
        val chosen = mutableListOf<BackgammonMove>()
        repeat(steps) {
            if (BackgammonRules.isFinished(state)) return chosen
            val seat = BackgammonRules.currentSeat(state) ?: return chosen
            val legal = BackgammonRules.legalMoves(state, seat)
            if (legal.isEmpty()) return chosen
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", move in legal)
            chosen += move
            state = BackgammonRules.applyMove(state, seat, move)
        }
        return chosen
    }

    @Test
    fun everyLevelAndStyleReturnsLegalMoves() {
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD, AiDifficulty.MIXED)) {
            for (seed in 0L..5L) {
                val moves = playout(BackgammonAi(AiProfiles(difficulty, seed)), seed, 14)
                assertTrue(moves.isNotEmpty())
            }
        }
    }

    @Test
    fun defaultProfilePlaysAsBefore() {
        val plain = playout(BackgammonAi(), 3L, 20)
        val medium = playout(BackgammonAi(AiProfiles(AiDifficulty.MEDIUM, 77L)), 3L, 20)
        assertEquals(plain, medium)
    }
}
