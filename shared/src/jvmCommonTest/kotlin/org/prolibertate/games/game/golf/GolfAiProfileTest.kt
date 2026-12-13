package org.prolibertate.games.game.golf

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

class GolfAiProfileTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: GolfOptions, seed: Long) = TableConfig(
        gameId = "golf",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun play(ai: GolfAi, options: GolfOptions, seed: Long): List<GolfMove> {
        var state = GolfRules.initialState(config(options, seed))
        val moves = mutableListOf<GolfMove>()
        var guard = 0
        while (!GolfRules.isFinished(state) && guard++ < 8000) {
            val seat = GolfRules.currentSeat(state)
            if (seat == null) {
                state = GolfRules.nextHole(state)
                continue
            }
            val legal = GolfRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = GolfRules.applyMove(state, seat, move)
        }
        assertTrue("game did not finish", GolfRules.isFinished(state))
        return moves
    }

    @Test
    fun `every difficulty and style plays complete games legally`() {
        val variants = listOf(
            GolfOptions(playerCount = 2, gridSize = 6, holes = 2),
            GolfOptions(playerCount = 4, gridSize = 9, holes = 2),
            GolfOptions(playerCount = 3, gridSize = 4, holes = 2, lineUpFinalPutt = true),
            GolfOptions(playerCount = 6, gridSize = 8, holes = 1),
        )
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.HARD, AiDifficulty.MIXED)) {
            for (seed in 0L until 8L) {
                val options = variants[(seed % variants.size).toInt()]
                play(GolfAi(AiProfiles(difficulty, seed)), options, 400L + seed)
            }
        }
    }

    @Test
    fun `the default profile plays like a medium balanced seat`() {
        val options = GolfOptions(playerCount = 3, gridSize = 6, holes = 2)
        for (seed in 1L..3L) {
            val default = play(GolfAi(), options, seed)
            val medium = play(GolfAi(AiProfiles(AiDifficulty.MEDIUM, 13L + seed)), options, seed)
            assertEquals(default, medium)
        }
    }
}
