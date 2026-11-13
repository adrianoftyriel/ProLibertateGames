package org.prolibertate.games.game.yahtzee

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.AiStyle
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class YahtzeeAiLevelsTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: YahtzeeOptions, seed: Long) = TableConfig(
        gameId = "yahtzee",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    /** Seeds that between them give some seat every style at this difficulty. */
    private fun seedsCoveringStyles(difficulty: AiDifficulty, seats: Int): List<Long> {
        // The standard opponent is balanced by definition, so there is no style to cover.
        if (difficulty == AiDifficulty.MEDIUM) return listOf(0L, 1L, 2L)
        val missing = AiStyle.entries.toMutableSet()
        val seeds = mutableListOf<Long>()
        var seed = 0L
        while (missing.isNotEmpty() && seed < 500) {
            val styles = (0 until seats).map { AiProfiles(difficulty, seed).of(it).style }
            if (styles.any { it in missing }) {
                seeds += seed
                missing.removeAll(styles.toSet())
            }
            seed++
        }
        assertTrue("styles never covered: $missing", missing.isEmpty())
        return seeds
    }

    /** Plays a card out, returning the final state. */
    private fun play(ai: YahtzeeAi, options: YahtzeeOptions, seed: Long): YahtzeeState {
        var state = YahtzeeRules.initialState(config(options, seed))
        var guard = 0
        while (!YahtzeeRules.isFinished(state) && guard++ < 1000) {
            val legal = YahtzeeRules.legalMoves(state, state.turn)
            val move = ai.chooseMove(state, state.turn, legal)
            assertTrue("illegal move $move", legal.contains(move))
            state = YahtzeeRules.applyMove(state, state.turn, move)
        }
        assertTrue("game ran away", guard < 1000)
        assertTrue(state.cards.all { it.isComplete })
        return state
    }

    @Test
    fun `every level and style fills a card legally`() {
        val options = YahtzeeOptions(playerCount = 2)
        listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD).forEach { difficulty ->
            seedsCoveringStyles(difficulty, options.playerCount).forEach { seed ->
                play(YahtzeeAi(AiProfiles(difficulty, seed)), options, 40L + seed)
            }
        }
    }

    @Test
    fun `the default profile plays as the standard opponent`() {
        val options = YahtzeeOptions(playerCount = 2)
        repeat(3) { i ->
            val standard = play(YahtzeeAi(), options, 70L + i)
            val medium = play(YahtzeeAi(AiProfiles(AiDifficulty.MEDIUM, 3L + i)), options, 70L + i)
            assertEquals(standard.cards, medium.cards)
        }
    }

    @Test
    fun `hard scores clearly more than easy over a run of solo games`() {
        val options = YahtzeeOptions(playerCount = 1)
        fun average(difficulty: AiDifficulty): Double =
            (1..12).map { i ->
                play(YahtzeeAi(AiProfiles(difficulty, i.toLong())), options, 900L + i).totalFor(0)
            }.average()

        val easy = average(AiDifficulty.EASY)
        val hard = average(AiDifficulty.HARD)
        println("yahtzee solo average: easy $easy, hard $hard")
        assertTrue("hard $hard did not beat easy $easy", hard > easy + 20)
    }
}
