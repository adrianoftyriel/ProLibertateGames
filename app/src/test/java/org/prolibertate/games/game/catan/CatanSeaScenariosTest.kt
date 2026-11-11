package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** What every Seafarers map owes the engine, and the shape of each one. */
class CatanSeaScenariosTest {

    private val json = Json { encodeDefaults = true }

    private fun options(scenario: SeaScenario, players: Int = 3) = CatanOptions(
        playerCount = players,
        pointsToWin = 12,
        expansions = setOf(CatanExpansion.SEAFARERS),
        scenario = scenario,
    )

    private fun config(options: CatanOptions, seed: Long) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun sizes(scenario: SeaScenario): List<Int> {
        val topo = SeaBoards.topology(scenario)
        return (0 until topo.islandCount).map { i -> topo.islandOf.count { it == i } }.sorted()
    }

    @Test
    fun `each map has the islands it is named for`() {
        assertEquals(listOf(2, 3, 3, 21), sizes(SeaScenario.NEW_SHORES))
        assertEquals(listOf(1, 1, 6, 6, 6, 6), sizes(SeaScenario.FOUR_ISLANDS))
        assertEquals(listOf(1, 1, 1, 2, 25), sizes(SeaScenario.THROUGH_THE_DESERT))
    }

    @Test
    fun `every map deals numbers, harbours and a pirate at sea, with the reds apart`() {
        for (scenario in SeaScenario.entries) {
            repeat(5) { i ->
                val s = CatanRules.initialState(config(options(scenario), 300L + i))
                val topo = s.topo
                val deserts = s.terrains.count { it == Terrain.DESERT }
                for (h in 0 until topo.HEX_COUNT) {
                    val land = s.terrains[h] != Terrain.SEA
                    assertEquals("$scenario hex $h", topo.land[h], land)
                    assertEquals("$scenario hex $h", land && s.terrains[h] != Terrain.DESERT, s.numbers[h] != 0)
                }
                assertTrue("$scenario has no desert", deserts > 0 || scenario == SeaScenario.FOUR_ISLANDS)
                assertEquals(Terrain.SEA, s.terrains[s.sea!!.pirate])
                assertEquals("$scenario harbours", 9, s.ports.size)
                val reds = (0 until topo.HEX_COUNT).filter { s.numbers[it] == 6 || s.numbers[it] == 8 }
                for (a in reds) for (b in reds) if (a < b) assertFalse("$scenario reds touch", topo.hexesAdjacent(a, b))
                assertEquals(scenario, s.sea!!.scenario)
            }
        }
    }

    @Test
    fun `four islands start on any main island and the islets earn the bonus`() {
        val s = CatanRules.initialState(config(options(SeaScenario.FOUR_ISLANDS), 5L))
        val sea = s.sea!!
        assertEquals(4, sea.starts.size)
        val moves = CatanRules.legalMoves(s, s.firstSeat).filterIsInstance<SetupPlace>()
        assertEquals(sea.starts.toSet(), moves.map { s.topo.vertexIsland[it.vertex] }.toSet())
        for (island in 0 until s.topo.islandCount) assertEquals(island in sea.starts, sea.isStart(island))
        // A settlement on a starting island scores no first-landing bonus.
        val onMain = (0 until s.topo.VERTEX_COUNT).first { s.topo.vertexIsland[it] == sea.starts.first() }
        assertEquals(s, SeaRules.claimIsland(s, 0, onMain))
        val islet = (0 until s.topo.VERTEX_COUNT).first { s.topo.vertexIsland[it] >= 0 && s.topo.vertexIsland[it] !in sea.starts }
        assertEquals(0, SeaRules.bonusPoints(s, 0))
        assertEquals(0, SeaRules.bonusPoints(SeaRules.claimIsland(s, 0, onMain), 0))
        assertEquals(SeaRules.ISLAND_BONUS, SeaRules.bonusPoints(SeaRules.claimIsland(s, 0, islet), 0))
    }

    @Test
    fun `through the desert starts everyone on the one big island`() {
        val s = CatanRules.initialState(config(options(SeaScenario.THROUGH_THE_DESERT), 5L))
        assertEquals(listOf(s.sea!!.home), s.sea!!.starts)
        assertEquals(25, s.topo.islandOf.count { it == s.sea!!.home })
        assertTrue(s.terrains.count { it == Terrain.DESERT } >= 5)
    }

    @Test
    fun `a save from before there were several starts still starts on the home island`() {
        val s = CatanRules.initialState(config(options(SeaScenario.NEW_SHORES), 5L))
        val old = s.copy(sea = s.sea!!.copy(starts = emptyList()))
        assertTrue(old.sea!!.isStart(old.sea!!.home))
        val moves = CatanRules.legalMoves(old, old.firstSeat).filterIsInstance<SetupPlace>()
        assertTrue(moves.all { old.topo.vertexIsland[it.vertex] == old.sea!!.home })
    }

    @Test
    fun `engines finish a game on every map at three and four players`() {
        for (scenario in SeaScenario.entries) {
            for ((players, seed) in listOf(3 to 11L, 4 to 12L, 3 to 13L)) {
                val opts = options(scenario, players)
                val ai = CatanAi()
                var state = CatanRules.initialState(config(opts, seed))
                var moves = 0
                while (!CatanRules.isFinished(state)) {
                    assertTrue("$scenario seed $seed ran past the cap; log: ${state.log.takeLast(6)}", moves++ < 20_000)
                    val seat = CatanRules.currentSeat(state) ?: error("$scenario seed $seed: nobody to move in ${state.phase}")
                    val legal = CatanRules.legalMoves(state, seat)
                    assertTrue("$scenario seed $seed: no legal move for $seat in ${state.phase}", legal.isNotEmpty())
                    val move = ai.chooseMove(state, seat, legal)
                    assertTrue("$scenario seed $seed: illegal $move", CatanRules.isLegalMove(state, seat, move))
                    state = CatanRules.applyMove(state, seat, move)
                }
                assertEquals("$scenario seed $seed", CatanPhase.GAME_OVER, state.phase)
                assertEquals(state, CatanRules.decodeState(CatanRules.encodeState(state)))
            }
        }
    }
}
