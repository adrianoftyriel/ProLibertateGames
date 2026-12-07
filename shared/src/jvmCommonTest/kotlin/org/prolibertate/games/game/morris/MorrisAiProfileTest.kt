package org.prolibertate.games.game.morris

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles

class MorrisAiProfileTest {

    @Test
    fun `every difficulty and seeded style plays only legal moves`() {
        val seen = mutableSetOf<Pair<Any, Any>>()
        for (difficulty in AiDifficulty.entries) for (seed in 0L until 12L) {
            val profiles = AiProfiles(difficulty, seed)
            for (seat in 0..1) profiles.of(seat).let { seen += it.level to it.style }
            val ai = MorrisAi(profiles, MorrisLevel.CASUAL)
            var state = MorrisRules.initialState(MorrisOptions(level = MorrisLevel.CASUAL))
            var plies = 0
            while (!MorrisRules.isFinished(state) && plies < 8) {
                val legal = MorrisRules.legalMoves(state)
                val move = ai.chooseMove(state, state.turn, legal)
                assertTrue("$difficulty/$seed illegal move $move", move in legal)
                state = MorrisRules.applyMove(state, state.turn, move)
                plies++
            }
        }
        assertTrue("expected a spread of level/style pairs, saw ${seen.size}", seen.size >= 8)
    }

    @Test
    fun `default profile plays the same as an explicit medium table`() {
        val state = MorrisRules.initialState(MorrisOptions(level = MorrisLevel.CASUAL))
        val legal = MorrisRules.legalMoves(state)
        val a = MorrisAi(level = MorrisLevel.CASUAL).chooseMove(state, state.turn, legal)
        val b = MorrisAi(AiProfiles(AiDifficulty.MEDIUM, 5L), MorrisLevel.CASUAL)
            .chooseMove(state, state.turn, legal)
        assertEquals(a, b)
    }
}
