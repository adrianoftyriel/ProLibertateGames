package org.prolibertate.games.game.kaiser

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

class KaiserAiProfilesTest {

    private val json = Json { encodeDefaults = true }

    private fun config(seed: Long) = TableConfig(
        gameId = "kaiser",
        seats = (0 until 4).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it % 2)
        },
        optionsJson = json.encodeToString(KaiserOptions()),
        seed = seed,
    )

    /** Plays up to [hands] hands with every seat on [ai], returning every move chosen. */
    private fun playHands(ai: KaiserAi, seed: Long, hands: Int): List<KaiserMove> {
        val moves = mutableListOf<KaiserMove>()
        var state = KaiserRules.initialState(config(seed))
        var dealt = 1
        var guard = 0
        while (!KaiserRules.isFinished(state) && guard++ < 4000) {
            val seat = KaiserRules.currentSeat(state)
            if (seat == null) {
                if (dealt >= hands) break
                dealt++
                state = KaiserRules.nextHand(state)
                continue
            }
            val legal = KaiserRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move in ${state.phase}", legal.contains(move))
            moves += move
            state = KaiserRules.applyMove(state, seat, move)
        }
        return moves
    }

    @Test
    fun `every difficulty and style plays hands legally`() {
        for (difficulty in AiDifficulty.entries) {
            for (seed in 1L..8L) {
                val moves = playHands(KaiserAi(AiProfiles(difficulty, seed)), seed, hands = 4)
                assertTrue(moves.isNotEmpty())
            }
        }
    }

    @Test
    fun `the default profile plays as a medium balanced seat`() {
        for (seed in 1L..3L) {
            val standard = playHands(KaiserAi(), seed, hands = 3)
            val explicit = playHands(KaiserAi(AiProfiles(AiDifficulty.MEDIUM, 99L)), seed, hands = 3)
            assertEquals(standard, explicit)
        }
    }
}
