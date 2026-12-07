package org.prolibertate.games.game.cribbage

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

class CribbageAiLevelsTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: CribbageOptions, seed: Long) = TableConfig(
        gameId = "cribbage",
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = options.teamOf(it))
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

    /** Plays a whole game with [ai] in every seat; returns the moves chosen. */
    private fun play(ai: CribbageAi, options: CribbageOptions, seed: Long): List<CribbageMove> {
        var state = CribbageRules.initialState(config(options, seed))
        val moves = mutableListOf<CribbageMove>()
        var guard = 0
        while (!CribbageRules.isFinished(state) && guard++ < 20000) {
            val seat = CribbageRules.currentSeat(state)
            if (seat == null) {
                state = CribbageRules.nextHand(state)
                continue
            }
            val legal = CribbageRules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal move $move", legal.contains(move))
            moves += move
            state = CribbageRules.applyMove(state, seat, move)
        }
        assertTrue("game ran away", guard < 20000)
        return moves
    }

    @Test
    fun `every level and style plays a whole game legally`() {
        val options = CribbageOptions(pointsToWin = 61)
        listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD).forEach { difficulty ->
            seedsCoveringStyles(difficulty, options.playerCount).forEach { seed ->
                play(CribbageAi(AiProfiles(difficulty, seed)), options, 100L + seed)
            }
        }
    }

    @Test
    fun `a four handed table plays legally at every level`() {
        val options = CribbageOptions(playerCount = 4, pointsToWin = 61)
        listOf(AiDifficulty.EASY, AiDifficulty.HARD, AiDifficulty.MIXED).forEach { difficulty ->
            play(CribbageAi(AiProfiles(difficulty, 3L)), options, 7L)
        }
    }

    @Test
    fun `the default profile plays as the standard opponent`() {
        val options = CribbageOptions(pointsToWin = 61)
        val standard = play(CribbageAi(), options, 55L)
        val medium = play(CribbageAi(AiProfiles(AiDifficulty.MEDIUM, 9L)), options, 55L)
        assertEquals(standard, medium)
    }

    @Test
    fun `easy does not always play the best card`() {
        val options = CribbageOptions(pointsToWin = 61)
        val standard = play(CribbageAi(), options, 55L)
        val easy = play(CribbageAi(AiProfiles(AiDifficulty.EASY, 9L)), options, 55L)
        assertTrue("easy played exactly like medium", standard != easy)
    }
}
