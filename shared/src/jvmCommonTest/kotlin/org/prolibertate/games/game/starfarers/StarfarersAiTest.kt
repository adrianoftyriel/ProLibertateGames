package org.prolibertate.games.game.starfarers

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarfarersAiTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun runSelfPlay(playerCount: Int, difficulty: AiDifficulty, seed: Long, maxSteps: Int = 2500): StarfarersState {
        val options = StarfarersOptions(playerCount = playerCount, pointsToWin = 15, variableBoard = true)
        val seats = List(playerCount) { i ->
            PlayerSlot(i, "Bot${i + 1}", PlayerKind.AI, i)
        }
        val config = TableConfig("starfarers", seats, json.encodeToString(options), seed, difficulty)
        val ai = StarfarersAi(AiProfiles(config))
        var state = StarfarersRules.initialState(config)
        var steps = 0
        while (!StarfarersRules.isFinished(state) && steps < maxSteps) {
            val seat = StarfarersRules.currentSeat(state)
            assertNotNull("Unfinished game must have an active seat at step $steps (${state.phase})", seat)
            val view = StarfarersRules.viewFor(state, seat!!)
            val legal = StarfarersRules.legalMoves(view, seat)
            assertTrue("Seat $seat must have legal moves in phase ${state.phase}", legal.isNotEmpty())
            val move = ai.chooseMove(view, seat, legal)
            assertTrue("AI produced illegal move $move in ${state.phase}", StarfarersRules.isLegalMove(state, seat, move))
            state = StarfarersRules.applyMove(state, seat, move)
            steps++
        }
        assertTrue(
            "${playerCount}p $difficulty seed=$seed did not finish within $maxSteps steps " +
                "(turn=${state.turnNumber}, vps=${state.players.indices.map { state.victoryPoints(it) }})",
            StarfarersRules.isFinished(state),
        )
        return state
    }

    @Test
    fun threePlayerSelfPlayFinishesAcrossAllDifficulties() {
        for (diff in listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD)) {
            val end = runSelfPlay(playerCount = 3, difficulty = diff, seed = 100L + diff.ordinal)
            val winner = end.winner
            assertNotNull(winner)
            assertTrue(end.victoryPoints(winner!!) >= 15)
        }
    }

    @Test
    fun fourPlayerSelfPlayFinishesAcrossAllDifficulties() {
        for (diff in listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD)) {
            val end = runSelfPlay(playerCount = 4, difficulty = diff, seed = 200L + diff.ordinal)
            val winner = end.winner
            assertNotNull(winner)
            assertTrue(end.victoryPoints(winner!!) >= 15)
        }
    }

    @Test
    fun selfPlayIsDeterministicForSameSeed() {
        val a = runSelfPlay(playerCount = 3, difficulty = AiDifficulty.MEDIUM, seed = 777L)
        val b = runSelfPlay(playerCount = 3, difficulty = AiDifficulty.MEDIUM, seed = 777L)
        assertEquals(a.winner, b.winner)
        assertEquals(a.turnNumber, b.turnNumber)
        assertEquals(a.players.indices.map { a.victoryPoints(it) }, b.players.indices.map { b.victoryPoints(it) })
    }
}
