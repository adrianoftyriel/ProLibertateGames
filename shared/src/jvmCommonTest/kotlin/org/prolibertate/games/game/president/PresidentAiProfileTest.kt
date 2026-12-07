package org.prolibertate.games.game.president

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

class PresidentAiProfileTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: PresidentOptions, seed: Long) = TableConfig(
        gameId = "president",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun play(ai: PresidentAi, options: PresidentOptions, seed: Long): List<PresidentMove> {
        var state = PresidentRules.initialState(config(options, seed))
        val moves = mutableListOf<PresidentMove>()
        var guard = 0
        while (!PresidentRules.isFinished(state) && guard++ < 6000) {
            val seat = PresidentRules.currentSeat(state)
            if (seat == null) {
                state = PresidentRules.nextRound(state)
                continue
            }
            val legal = PresidentRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = PresidentRules.applyMove(state, seat, move)
        }
        assertTrue("game did not finish", PresidentRules.isFinished(state))
        return moves
    }

    @Test
    fun `every difficulty and style plays complete games legally`() {
        val variants = listOf(
            PresidentOptions(playerCount = 4, roundsToPlay = 3),
            PresidentOptions(playerCount = 5, roundsToPlay = 2, fourOfAKindBomb = true),
            PresidentOptions(playerCount = 3, roundsToPlay = 2, twosClear = false),
        )
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.HARD, AiDifficulty.MIXED)) {
            for (seed in 0L until 6L) {
                val options = variants[(seed % variants.size).toInt()]
                play(PresidentAi(AiProfiles(difficulty, seed)), options, 200L + seed)
            }
        }
    }

    @Test
    fun `the default profile plays like a medium balanced seat`() {
        val options = PresidentOptions(playerCount = 4, roundsToPlay = 2)
        for (seed in 1L..3L) {
            val default = play(PresidentAi(), options, seed)
            val medium = play(PresidentAi(AiProfiles(AiDifficulty.MEDIUM, 55L + seed)), options, seed)
            assertEquals(default, medium)
        }
    }
}
