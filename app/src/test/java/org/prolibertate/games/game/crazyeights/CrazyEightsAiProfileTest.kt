package org.prolibertate.games.game.crazyeights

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

class CrazyEightsAiProfileTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: CrazyEightsOptions, seed: Long) = TableConfig(
        gameId = "crazy8s",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun play(ai: CrazyEightsAi, options: CrazyEightsOptions, seed: Long): List<CrazyEightsMove> {
        var state = CrazyEightsRules.initialState(config(options, seed))
        val moves = mutableListOf<CrazyEightsMove>()
        var guard = 0
        while (!CrazyEightsRules.isFinished(state) && guard++ < 6000) {
            val seat = CrazyEightsRules.currentSeat(state)
            if (seat == null) {
                state = CrazyEightsRules.nextRound(state)
                continue
            }
            val legal = CrazyEightsRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = CrazyEightsRules.applyMove(state, seat, move)
        }
        assertTrue("game did not finish", CrazyEightsRules.isFinished(state))
        return moves
    }

    @Test
    fun `every difficulty and style plays complete games legally`() {
        val variants = listOf(
            CrazyEightsOptions(playerCount = 4, roundsToPlay = 2),
            CrazyEightsOptions(playerCount = 2, roundsToPlay = 2, drawUntilPlayable = false),
            CrazyEightsOptions(playerCount = 6, roundsToPlay = 2),
        )
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.HARD, AiDifficulty.MIXED)) {
            for (seed in 0L until 9L) {
                val options = variants[(seed % variants.size).toInt()]
                play(CrazyEightsAi(AiProfiles(difficulty, seed)), options, 300L + seed)
            }
        }
    }

    @Test
    fun `the default profile plays like a medium balanced seat`() {
        val options = CrazyEightsOptions(playerCount = 4, roundsToPlay = 2)
        for (seed in 1L..3L) {
            val default = play(CrazyEightsAi(), options, seed)
            val medium = play(CrazyEightsAi(AiProfiles(AiDifficulty.MEDIUM, 31L + seed)), options, seed)
            assertEquals(default, medium)
        }
    }
}
