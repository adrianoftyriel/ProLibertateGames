package org.prolibertate.games.game.euchre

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

class EuchreAiProfilesTest {

    private val json = Json { encodeDefaults = true }

    private fun config(seed: Long) = TableConfig(
        gameId = "euchre",
        seats = (0 until 4).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it % 2)
        },
        optionsJson = json.encodeToString(EuchreOptions(pointsToWin = 4)),
        seed = seed,
    )

    /** Plays a whole game with every seat on [ai], returning every move chosen. */
    private fun playGame(ai: EuchreAi, seed: Long): List<EuchreMove> {
        val moves = mutableListOf<EuchreMove>()
        var state = EuchreRules.initialState(config(seed))
        var guard = 0
        while (!EuchreRules.isFinished(state) && guard++ < 3000) {
            val seat = EuchreRules.currentSeat(state)
            if (seat == null) {
                state = EuchreRules.nextHand(state)
                continue
            }
            val legal = EuchreRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move in ${state.phase}", legal.contains(move))
            moves += move
            state = EuchreRules.applyMove(state, seat, move)
        }
        assertTrue("game with seed $seed did not finish", EuchreRules.isFinished(state))
        return moves
    }

    @Test
    fun `every difficulty and style plays whole games legally`() {
        for (difficulty in AiDifficulty.entries) {
            for (seed in 1L..8L) {
                playGame(EuchreAi(AiProfiles(difficulty, seed)), seed)
            }
        }
    }

    @Test
    fun `the default profile plays as a medium balanced seat`() {
        for (seed in 1L..3L) {
            val standard = playGame(EuchreAi(), seed)
            val explicit = playGame(EuchreAi(AiProfiles(AiDifficulty.MEDIUM, 99L)), seed)
            assertEquals(standard, explicit)
        }
    }
}
