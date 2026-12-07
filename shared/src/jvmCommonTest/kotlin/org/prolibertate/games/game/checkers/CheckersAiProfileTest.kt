package org.prolibertate.games.game.checkers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles

class CheckersAiProfileTest {

    @Test
    fun `every difficulty and seeded style plays only legal moves`() {
        val seen = mutableSetOf<Pair<Any, Any>>()
        for (difficulty in AiDifficulty.entries) for (seed in 0L until 12L) {
            val profiles = AiProfiles(difficulty, seed)
            for (seat in 0..1) profiles.of(seat).let { seen += it.level to it.style }
            val ai = CheckersAi(profiles, CheckersLevel.CASUAL)
            var state = CheckersRules.initialState(CheckersOptions(level = CheckersLevel.CASUAL))
            var plies = 0
            while (!CheckersRules.isFinished(state) && plies < 10) {
                val legal = CheckersRules.legalMoves(state)
                val move = ai.chooseMove(state, state.turn, legal)
                assertTrue("$difficulty/$seed illegal move $move", move in legal)
                state = CheckersRules.applyMove(state, state.turn, move)
                plies++
            }
        }
        assertTrue("expected a spread of level/style pairs, saw ${seen.size}", seen.size >= 8)
    }

    @Test
    fun `default profile plays the same as an explicit medium table`() {
        val state = CheckersRules.initialState(CheckersOptions(level = CheckersLevel.CASUAL))
        val legal = CheckersRules.legalMoves(state)
        val a = CheckersAi(level = CheckersLevel.CASUAL).chooseMove(state, state.turn, legal)
        val b = CheckersAi(AiProfiles(AiDifficulty.MEDIUM, 5L), CheckersLevel.CASUAL)
            .chooseMove(state, state.turn, legal)
        assertEquals(a, b)
    }
}
