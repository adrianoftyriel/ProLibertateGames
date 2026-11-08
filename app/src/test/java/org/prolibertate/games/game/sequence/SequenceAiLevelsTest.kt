package org.prolibertate.games.game.sequence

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

class SequenceAiLevelsTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: SequenceOptions, seed: Long) = TableConfig(
        gameId = "sequence",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it % options.teamCount)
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

    private fun play(ai: SequenceAi, options: SequenceOptions, seed: Long): List<SequenceMove> {
        var state = SequenceRules.initialState(config(options, seed))
        val moves = mutableListOf<SequenceMove>()
        var guard = 0
        while (!SequenceRules.isFinished(state) && guard++ < 4000) {
            val seat = SequenceRules.currentSeat(state) ?: break
            val legal = SequenceRules.legalMoves(state, seat)
            if (legal.isEmpty()) break
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = SequenceRules.applyMove(state, seat, move)
        }
        assertTrue("game ran away", guard < 4000)
        return moves
    }

    @Test
    fun `every level and style plays a whole game legally`() {
        val options = SequenceOptions(teamCount = 2, playersPerTeam = 1)
        listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD).forEach { difficulty ->
            seedsCoveringStyles(difficulty, options.playerCount).forEach { seed ->
                play(SequenceAi(AiProfiles(difficulty, seed)), options, 300L + seed)
            }
        }
    }

    @Test
    fun `three teams play legally at every level`() {
        val options = SequenceOptions(teamCount = 3, playersPerTeam = 1, sequencesToWin = 1)
        listOf(AiDifficulty.EASY, AiDifficulty.HARD, AiDifficulty.MIXED).forEach { difficulty ->
            play(SequenceAi(AiProfiles(difficulty, 4L)), options, 11L)
        }
    }

    @Test
    fun `the default profile plays as the standard opponent`() {
        val options = SequenceOptions()
        val standard = play(SequenceAi(), options, 21L)
        val medium = play(SequenceAi(AiProfiles(AiDifficulty.MEDIUM, 6L)), options, 21L)
        assertEquals(standard, medium)
    }
}
