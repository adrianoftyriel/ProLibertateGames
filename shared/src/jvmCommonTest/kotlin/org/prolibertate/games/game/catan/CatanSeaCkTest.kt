package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** Cities & Knights played on a Seafarers map. */
class CatanSeaCkTest {

    private val json = Json { encodeDefaults = true }

    private fun options(scenario: SeaScenario = SeaScenario.NEW_SHORES, players: Int = 3) = CatanOptions(
        playerCount = players,
        pointsToWin = 14,
        expansions = setOf(CatanExpansion.CITIES_AND_KNIGHTS, CatanExpansion.SEAFARERS),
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

    private fun start(scenario: SeaScenario = SeaScenario.NEW_SHORES, seed: Long = 7L) =
        CatanRules.initialState(config(options(scenario), seed))

    private fun CatanState.city(vertex: Int, seat: Int) =
        copy(buildings = buildings.toMutableList().also { it[vertex] = CatanBuilding(BuildingType.CITY, seat) })

    @Test
    fun `both expansions switch on together and the state carries both`() {
        val s = start()
        assertNotNull(s.ck)
        assertNotNull(s.sea)
        assertTrue(s.devDeck.isEmpty())
        assertEquals(setOf(CatanExpansion.CITIES_AND_KNIGHTS, CatanExpansion.SEAFARERS), s.options.expansions)
        assertEquals(s, CatanRules.decodeState(CatanRules.encodeState(s)))
    }

    @Test
    fun `a ship is on offer in play, and a knight can stand at the end of a ship route on land`() {
        val s0 = start()
        val topo = s0.topo
        // A coastal home town with a sea edge leaving it.
        val town = (0 until topo.VERTEX_COUNT).first { v ->
            topo.vertexIsland[v] == s0.sea!!.home &&
                topo.VERTEX_EDGES[v].any { topo.edgeSea[it] && !topo.edgeLand[it] }
        }
        val s = s0.city(town, 0).copy(
            phase = CatanPhase.PLAYING, turn = 0, turnNumber = 3,
            resources = List(3) { Resource.entries.associateWith { 5 } },
        )
        val moves = CatanRules.legalMoves(s, 0)
        assertTrue("no ship on offer", moves.any { it is BuildShip })
        assertTrue("sea vertices are never knight posts", moves.filterIsInstance<HireKnight>().all { topo.vertexLand[it.vertex] })
    }

    @Test
    fun `a gold field pays its owner a choice after the roll, then play goes on`() {
        val s0 = start()
        val topo = s0.topo
        val gold = s0.terrains.indexOf(Terrain.GOLD)
        val number = s0.numbers[gold]
        val vertex = topo.HEX_CORNERS[gold].first { topo.vertexLand[it] }
        val dice = (1..6).flatMap { a -> (1..6).map { b -> listOf(a, b) } }.first { it.sum() == number }
        val s = s0.city(vertex, 0).copy(phase = CatanPhase.AWAIT_ROLL, turn = 0, turnNumber = 3, robber = 0)
        val rolled = CatanRules.applyMove(s, 0, RollDice(forced = dice, event = EventFace.TRADE))
        assertEquals(CatanPhase.GOLD, rolled.phase)
        assertEquals(listOf(GoldOwed(0, 2)), rolled.sea!!.gold)
        val pick = CatanRules.legalMoves(rolled, 0).filterIsInstance<PickGold>().first { it.cards == listOf(Resource.ORE, Resource.ORE) }
        val after = CatanRules.applyMove(rolled, 0, pick)
        assertEquals(CatanPhase.PLAYING, after.phase)
        assertEquals(2, after.resources[0].getValue(Resource.ORE) - s.resources[0].getValue(Resource.ORE))
    }

    @Test
    fun `once the barbarians have landed a seven may send the pirate, which robs goods`() {
        val s0 = start()
        val topo = s0.topo
        val seaHex = (0 until topo.HEX_COUNT).first { !topo.land[it] && it != s0.sea!!.pirate &&
            (0 until topo.EDGE_COUNT).any { e -> it in topo.EDGE_HEXES[e] && topo.edgeLand[e] } }
        val edge = (0 until topo.EDGE_COUNT).first { seaHex in topo.EDGE_HEXES[it] }
        val s = s0.copy(
            phase = CatanPhase.ROBBER, turn = 0, turnNumber = 3,
            ck = s0.ck!!.copy(attacked = true),
            sea = s0.sea!!.copy(ships = s0.sea!!.ships.toMutableList().also { it[edge] = 1 }),
            resources = s0.resources.toMutableList().also { it[1] = it[1] + (Resource.GRAIN to 2) },
        )
        val pirate = CatanRules.legalMoves(s, 0).filterIsInstance<MovePirate>()
            .first { it.hex == topo.HEXES[seaHex] && it.victim == 1 }
        val after = CatanRules.applyMove(s, 0, pirate)
        assertEquals(seaHex, after.sea!!.pirate)
        assertEquals(CatanPhase.PLAYING, after.phase)
        assertEquals(CatanCk.goodsCount(s, 0) + 1, CatanCk.goodsCount(after, 0))
        assertEquals(CatanCk.goodsCount(s, 1) - 1, CatanCk.goodsCount(after, 1))
        // The robber itself is kept off the sea and the fog.
        val robber = CatanRules.legalMoves(s, 0).filterIsInstance<MoveRobber>()
        assertTrue(robber.all { topo.land[topo.hexIndex.getValue(it.hex)] })
    }

    @Test
    fun `first landings count toward the target`() {
        val s0 = start()
        val sea = s0.sea!!
        val islet = (0 until s0.topo.islandCount).first { !sea.isStart(it) }
        val withBonus = s0.copy(sea = sea.copy(islandBonus = sea.islandBonus.toMutableList().also { it[islet] = 2 }))
        assertEquals(CatanCk.publicVictoryPoints(s0)[2] + SeaRules.ISLAND_BONUS, CatanCk.publicVictoryPoints(withBonus)[2])
    }

    @Test
    fun `engines finish a Cities and Knights game on three maps`() {
        var ships = 0
        var knights = 0
        var barbarianAttacks = 0
        for ((scenario, players, seed) in listOf(
            Triple(SeaScenario.NEW_SHORES, 3, 21L),
            Triple(SeaScenario.FOUR_ISLANDS, 4, 22L),
            Triple(SeaScenario.FOG_ISLANDS, 3, 23L),
        )) {
            val ai = CatanAi()
            var state = CatanRules.initialState(config(options(scenario, players), seed))
            var moves = 0
            while (!CatanRules.isFinished(state)) {
                assertTrue("$scenario seed $seed ran past the cap; log: ${state.log.takeLast(6)}", moves++ < 40_000)
                val seat = CatanRules.currentSeat(state) ?: error("$scenario: nobody to move in ${state.phase}; ${state.log.takeLast(4)}")
                val legal = CatanRules.legalMoves(state, seat)
                assertTrue("$scenario: no legal move for $seat in ${state.phase}", legal.isNotEmpty())
                val move = ai.chooseMove(state, seat, legal)
                assertTrue("$scenario: illegal $move in ${state.phase}", CatanRules.isLegalMove(state, seat, move))
                state = CatanRules.applyMove(state, seat, move)
                if (moves % 40 == 0) assertEquals(state, CatanRules.decodeState(CatanRules.encodeState(state)))
            }
            assertFalse(state.winner == null)
            ships += state.sea!!.ships.count { it != NO_PLAYER }
            knights += state.ck!!.knights.size
            if (state.ck!!.attacked) barbarianAttacks++
        }
        assertTrue("no ships were built", ships > 0)
        assertTrue("no knights were hired", knights > 0)
        assertTrue("the barbarians never landed", barbarianAttacks > 0)
    }
}
