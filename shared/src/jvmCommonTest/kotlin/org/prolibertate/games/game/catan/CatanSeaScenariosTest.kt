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
        assertEquals(listOf(2, 13, 14), sizes(SeaScenario.FOG_ISLANDS))
        assertEquals(listOf(1, 3, 4, 15), sizes(SeaScenario.TREASURE_ISLANDS))
        assertEquals(listOf(37), sizes(SeaScenario.OASES))
        assertEquals(listOf(2, 25), sizes(SeaScenario.GREAT_CANAL))
        assertEquals(listOf(4, 5, 18), sizes(SeaScenario.PIRATE_ISLANDS))
        assertEquals(listOf(1, 3, 12, 13), sizes(SeaScenario.WONDERS_OF_CATAN))
        assertEquals(listOf(2, 3, 6, 17), sizes(SeaScenario.CLOTH_FOR_CATAN))
        assertEquals(listOf(2, 3, 5, 17), sizes(SeaScenario.FORGOTTEN_TRIBE))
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
                    val unnumbered = s.terrains[h] == Terrain.DESERT || s.terrains[h] == Terrain.FOG ||
                        s.terrains[h] == Terrain.FORTRESS
                    assertEquals("$scenario hex $h", land && !unnumbered, s.numbers[h] != 0)
                }
                val deserted = scenario != SeaScenario.FOUR_ISLANDS && scenario != SeaScenario.CLOTH_FOR_CATAN &&
                    scenario != SeaScenario.FORGOTTEN_TRIBE && scenario != SeaScenario.PIRATE_ISLANDS &&
                    scenario != SeaScenario.TREASURE_ISLANDS
                assertTrue("$scenario has no desert", deserts > 0 || !deserted)
                // Under fog every hex is face down with no number; the tiles are in the pile.
                val fog = s.terrains.indices.filter { s.terrains[it] == Terrain.FOG }
                assertEquals(fog.size, s.sea!!.fogDeck.size)
                fog.forEach { assertEquals(0, s.numbers[it]) }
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

    private fun fogGame(seed: Long = 5L) = CatanRules.initialState(config(options(SeaScenario.FOG_ISLANDS), seed)).let {
        it.copy(phase = CatanPhase.PLAYING, turn = 0, turnNumber = 1, setupIndex = 6)
    }

    /** A town site on the home island, ships already laid toward the fog, and the one edge that will reach it. */
    private data class FogRoute(val town: Int, val laid: List<Int>, val last: Int)

    private fun CatanState.fogRoute(): FogRoute {
        val topo = topo
        fun touchesFog(v: Int) = topo.VERTEX_HEXES[v].any { terrains[it] == Terrain.FOG }
        val seen = mutableSetOf<Int>()
        for (start in 0 until topo.VERTEX_COUNT) {
            if (topo.vertexIsland[start] != sea!!.home || touchesFog(start)) continue
            if (topo.VERTEX_EDGES[start].none { topo.edgeSea[it] && !topo.edgeLand[it] }) continue
            val queue = ArrayDeque<Pair<Int, List<Int>>>().apply { add(start to emptyList()) }
            seen.clear()
            while (queue.isNotEmpty()) {
                val (v, path) = queue.removeFirst()
                if (!seen.add(v)) continue
                for (e in topo.VERTEX_EDGES[v]) {
                    if (!topo.edgeSea[e] || topo.edgeLand[e]) continue
                    val far = topo.otherEnd(e, v)
                    if (touchesFog(far)) return FogRoute(start, path, e)
                    if (path.size < 6) queue.add(far to path + e)
                }
            }
        }
        error("no ship route from home reaches the fog")
    }

    /** [fogRoute] laid on the board: the town and all but the last ship. */
    private fun CatanState.onTheShore(route: FogRoute): CatanState = copy(
        buildings = buildings.toMutableList().also { it[route.town] = CatanBuilding(BuildingType.SETTLEMENT, 0) },
        sea = sea!!.copy(ships = sea!!.ships.toMutableList().also { l -> route.laid.forEach { l[it] = 0 } }),
        resources = List(3) { Resource.entries.associateWith { 3 } },
    )

    @Test
    fun `fog is hidden at the start, never a place to begin, and keeps the robber off`() {
        val s = CatanRules.initialState(config(options(SeaScenario.FOG_ISLANDS), 5L))
        assertFalse(s.sea!!.isStart(s.topo.islandOf.indices.first { s.terrains[it] == Terrain.FOG }.let { s.topo.islandOf[it] }))
        val moves = CatanRules.legalMoves(s, s.firstSeat).filterIsInstance<SetupPlace>()
        assertTrue(moves.all { m -> s.topo.VERTEX_HEXES[m.vertex].none { s.terrains[it] == Terrain.FOG } })
        val robbing = fogGame().copy(phase = CatanPhase.ROBBER)
        val targets = CatanRules.legalMoves(robbing, 0).filterIsInstance<MoveRobber>()
        assertTrue(targets.isNotEmpty())
        assertTrue(targets.none { robbing.terrains[robbing.topo.hexIndex.getValue(it.hex)] == Terrain.FOG })
    }

    @Test
    fun `a ship that reaches the fog turns the hex over and the finder takes a card`() {
        val base = fogGame()
        val route = base.fogRoute()
        val edge = route.last
        val s = base.onTheShore(route)
        val tile = s.sea!!.fogDeck.first()
        val after = CatanRules.applyMove(s, 0, BuildShip(edge))
        val found = s.topo.EDGE_VERTICES[edge].toList().flatMap { s.topo.VERTEX_HEXES[it] }
            .filter { s.terrains[it] == Terrain.FOG }.distinct().sorted()
        val hex = found.first()
        assertEquals(tile.terrain, after.terrains[hex])
        assertEquals(tile.number, after.numbers[hex])
        assertEquals(s.sea!!.fogDeck.size - found.size, after.sea!!.fogDeck.size)
        val produced = tile.terrain.produces
        if (produced != null) assertEquals(s.resources[0].getValue(produced) - (if (produced in SeaRules.SHIP_COST) 1 else 0) + 1,
            after.resources[0].getValue(produced) - (found.drop(1).count { after.terrains[it].produces == produced }))
        if (tile.terrain == Terrain.GOLD) assertEquals(CatanPhase.GOLD, after.phase)
        // The find is public: the log names it.
        assertTrue(after.log.last { "uncovers" in it }.isNotBlank())
    }

    @Test
    fun `a gold find during road building asks for the choice and then goes back to the free roads`() {
        val base = fogGame()
        val route = base.fogRoute()
        val edge = route.last
        val gold = FogTile(Terrain.GOLD, 6)
        val shore = base.onTheShore(route)
        val s = shore.copy(
            phase = CatanPhase.FREE_ROADS,
            pendingFreeRoads = 2,
            sea = shore.sea!!.copy(fogDeck = List(shore.sea!!.fogDeck.size) { gold }),
        )
        val after = CatanRules.applyMove(s, 0, BuildShip(edge))
        assertEquals(CatanPhase.GOLD, after.phase)
        val pick = CatanRules.legalMoves(after, 0).filterIsInstance<PickGold>().first()
        val resumed = CatanRules.applyMove(after, 0, pick)
        assertEquals(CatanPhase.FREE_ROADS, resumed.phase)
        assertEquals(1, resumed.pendingFreeRoads)
    }

    @Test
    fun `other seats do not see the face-down tiles and the state survives its wire format`() {
        val s = fogGame()
        assertTrue(s.sea!!.fogDeck.isNotEmpty())
        assertTrue(CatanRules.viewFor(s, 1).sea!!.fogDeck.isEmpty())
        assertEquals(s, CatanRules.decodeState(CatanRules.encodeState(s)))
    }

    @Test
    fun `engines finish a game on every map at three and four players`() {
        var fogFound = 0
        var clothPaid = 0
        var chipsTaken = 0
        var fortsTaken = 0
        var wonderStages = 0
        var chestsOpened = 0
        var canalDug = 0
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
                if (scenario == SeaScenario.FOG_ISLANDS) fogFound += 14 - state.sea!!.fogDeck.size
                if (scenario == SeaScenario.CLOTH_FOR_CATAN) clothPaid += state.sea!!.cloth.sum()
                if (scenario == SeaScenario.PIRATE_ISLANDS) fortsTaken += state.sea!!.raidPoints.sum() / 2
                if (scenario == SeaScenario.TREASURE_ISLANDS || scenario == SeaScenario.OASES) {
                    chestsOpened += state.log.count { "treasure chest" in it }
                }
                if (scenario == SeaScenario.GREAT_CANAL) canalDug += state.sea!!.canalDug.sum()
                if (scenario == SeaScenario.WONDERS_OF_CATAN) wonderStages += state.sea!!.wonders.sum()
                if (scenario == SeaScenario.FORGOTTEN_TRIBE) {
                    chipsTaken += 4 - state.sea!!.chips.count { it != TribeChip.NONE }
                }
                assertEquals(state, CatanRules.decodeState(CatanRules.encodeState(state)))
            }
        }
        assertTrue("no engine ever uncovered a fog hex", fogFound > 0)
        assertTrue("no village ever paid cloth", clothPaid > 0)
        assertTrue("no tribe chip was ever taken", chipsTaken > 0)
        assertTrue("no fortress ever fell", fortsTaken > 0)
        assertTrue("no chest was ever opened", chestsOpened > 0)
        assertTrue("no canal unit was ever dug", canalDug > 0)
        assertTrue("no wonder stage was ever built", wonderStages > 0)
    }
}
