package org.prolibertate.games.game.wizard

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

class WizardAiProfilesTest {

    private val json = Json { encodeDefaults = true }

    private fun config(seed: Long, options: WizardOptions) = TableConfig(
        gameId = "wizard",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    /** Plays a whole game with every seat on [ai], returning every move chosen. */
    private fun playGame(ai: WizardAi, seed: Long, options: WizardOptions): List<WizardMove> {
        val moves = mutableListOf<WizardMove>()
        var state = WizardRules.initialState(config(seed, options))
        var guard = 0
        while (!WizardRules.isFinished(state) && guard++ < 5000) {
            val seat = WizardRules.currentSeat(state)
            if (seat == null) {
                state = WizardRules.nextRound(state)
                continue
            }
            val legal = WizardRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move in ${state.phase}", legal.contains(move))
            moves += move
            state = WizardRules.applyMove(state, seat, move)
        }
        assertTrue("game with seed $seed did not finish", WizardRules.isFinished(state))
        return moves
    }

    @Test
    fun `every difficulty and style plays whole games legally`() {
        for (difficulty in AiDifficulty.entries) {
            for (seed in 1L..6L) {
                val options = WizardOptions(
                    playerCount = 3 + (seed % 4).toInt(),
                    rounds = 6,
                    screwTheDealer = seed % 2L == 0L,
                )
                playGame(WizardAi(AiProfiles(difficulty, seed)), seed, options)
            }
        }
    }

    @Test
    fun `the default profile plays as a medium balanced seat`() {
        val options = WizardOptions(playerCount = 4, rounds = 6)
        for (seed in 1L..3L) {
            val standard = playGame(WizardAi(), seed, options)
            val explicit = playGame(WizardAi(AiProfiles(AiDifficulty.MEDIUM, 99L)), seed, options)
            assertEquals(standard, explicit)
        }
    }
}
