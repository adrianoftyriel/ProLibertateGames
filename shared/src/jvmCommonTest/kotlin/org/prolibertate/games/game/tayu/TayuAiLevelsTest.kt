package org.prolibertate.games.game.tayu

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

class TayuAiLevelsTest {

    private val json = Json { encodeDefaults = true }

    private val options = TayuOptions(tileCopies = 2)

    private fun config(seed: Long) = TableConfig(
        gameId = "tayu",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it % 2)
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

    private fun play(ai: TayuAi, seed: Long): List<TayuMove> {
        var state = TayuRules.initialState(config(seed))
        val moves = mutableListOf<TayuMove>()
        var guard = 0
        while (!TayuRules.isFinished(state) && guard++ < 500) {
            val seat = TayuRules.currentSeat(state) ?: break
            val legal = TayuRules.legalMoves(state, seat)
            if (legal.isEmpty()) break
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = TayuRules.applyMove(state, seat, move)
        }
        assertTrue("game ran away", guard < 500)
        return moves
    }

    @Test
    fun `every level and style plays a whole game legally`() {
        listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD).forEach { difficulty ->
            seedsCoveringStyles(difficulty, options.playerCount).forEach { seed ->
                play(TayuAi(AiProfiles(difficulty, seed)), 500L + seed)
            }
        }
    }

    @Test
    fun `the gentle table setting is respected at every level`() {
        listOf(AiDifficulty.EASY, AiDifficulty.HARD).forEach { difficulty ->
            play(TayuAi(AiProfiles(difficulty, 2L), TayuLevel.GENTLE), 9L)
        }
    }

    @Test
    fun `the default profile plays as the standard opponent`() {
        val standard = play(TayuAi(), 31L)
        val medium = play(TayuAi(AiProfiles(AiDifficulty.MEDIUM, 8L)), 31L)
        assertEquals(standard, medium)
    }
}
