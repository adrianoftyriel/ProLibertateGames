package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** Complete AI-vs-AI self-play games across all 5 T&B scenarios and 4 variants. */
class CatanTbSelfPlayTest {

    private val json = Json { encodeDefaults = true }

    private fun playToCompletion(
        scenario: TbScenario,
        variants: Set<TbVariant>,
        players: Int,
        points: Int,
        seed: Long,
    ) {
        val opts = CatanOptions(
            playerCount = players,
            pointsToWin = points,
            expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
            tbScenario = scenario,
            tbVariants = variants,
        )
        val cfg = TableConfig(
            gameId = GameCatalog.CATAN,
            seats = (0 until players).map { PlayerSlot(it, "AI$it", PlayerKind.AI, it) },
            optionsJson = json.encodeToString(opts),
            seed = seed,
        )
        var state = CatanRules.initialState(cfg)
        val ai = CatanAi()
        var moves = 0
        while (!CatanRules.isFinished(state)) {
            assertTrue(
                "Game stalled: scenario=$scenario variants=$variants phase=${state.phase} turn=${state.turnNumber}",
                moves++ < 20_000,
            )
            val seat = CatanRules.currentSeat(state)!!
            val legal = CatanRules.legalMoves(state, seat)
            assertTrue("Empty legalMoves in phase ${state.phase}", legal.isNotEmpty())
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("AI chose illegal move $move in phase ${state.phase}", CatanRules.isLegalMove(state, seat, move))
            state = CatanRules.applyMove(state, seat, move)
        }
        assertNotNull(state.winner)
        assertEquals(state, CatanRules.decodeState(CatanRules.encodeState(state)))
    }

    @Test
    fun `all five TB scenarios play to completion`() {
        playToCompletion(TbScenario.FISHERMEN, emptySet(), 3, 10, 101L)
        playToCompletion(TbScenario.RIVERS, emptySet(), 3, 10, 102L)
        playToCompletion(TbScenario.CARAVANS, emptySet(), 3, 12, 103L)
        playToCompletion(TbScenario.BARBARIAN_ATTACK, emptySet(), 3, 12, 104L)
        playToCompletion(TbScenario.TRADERS_AND_BARBARIANS, emptySet(), 3, 13, 105L)
    }

    @Test
    fun `all four TB variants including 2-player mode play to completion`() {
        playToCompletion(
            TbScenario.NONE,
            setOf(TbVariant.FRIENDLY_ROBBER, TbVariant.EVENT_CARDS, TbVariant.HARBORMASTER),
            players = 3,
            points = 10,
            seed = 201L,
        )
        playToCompletion(
            TbScenario.NONE,
            setOf(TbVariant.TWO_PLAYER, TbVariant.FRIENDLY_ROBBER, TbVariant.EVENT_CARDS),
            players = 2,
            points = 10,
            seed = 202L,
        )
    }
}
