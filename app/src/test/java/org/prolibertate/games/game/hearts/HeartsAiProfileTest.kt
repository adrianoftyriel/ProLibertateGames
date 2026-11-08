package org.prolibertate.games.game.hearts

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class HeartsAiProfileTest {

    private val json = Json { encodeDefaults = true }

    private fun config(seed: Long) = TableConfig(
        gameId = "hearts",
        seats = (0 until 4).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
        optionsJson = json.encodeToString(HeartsOptions(targetScore = 50)),
        seed = seed,
    )

    /** Plays a whole game and returns every move made, asserting each was legal. */
    private fun play(ai: HeartsAi, seed: Long): List<HeartsMove> {
        var state = HeartsRules.initialState(config(seed))
        val moves = mutableListOf<HeartsMove>()
        var guard = 0
        while (!HeartsRules.isFinished(state) && guard++ < 5000) {
            val seat = HeartsRules.currentSeat(state)
            if (seat == null) {
                state = HeartsRules.startNextRound(state)
                continue
            }
            val legal = HeartsRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = HeartsRules.applyMove(state, seat, move)
        }
        assertTrue("game did not finish", HeartsRules.isFinished(state))
        return moves
    }

    @Test
    fun `every difficulty and style plays complete games legally`() {
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.HARD, AiDifficulty.MIXED)) {
            for (seed in 0L until 8L) {
                play(HeartsAi(AiProfiles(difficulty, seed)), 100L + seed)
            }
        }
    }

    @Test
    fun `the default profile plays like a medium balanced seat`() {
        for (seed in 1L..3L) {
            val default = play(HeartsAi(), seed)
            val medium = play(HeartsAi(AiProfiles(AiDifficulty.MEDIUM, 77L + seed)), seed)
            assertEquals(default, medium)
        }
    }
}
