package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** The scenarios with rules of their own: cloth villages and tribe chips. */
class CatanSeaExtrasTest {

    private val json = Json { encodeDefaults = true }

    private fun start(scenario: SeaScenario, seed: Long = 5L, players: Int = 3): CatanState {
        val options = CatanOptions(
            playerCount = players,
            pointsToWin = 14,
            expansions = setOf(CatanExpansion.SEAFARERS),
            scenario = scenario,
        )
        val config = TableConfig(
            gameId = GameCatalog.CATAN,
            seats = (0 until players).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
            optionsJson = json.encodeToString(options),
            seed = seed,
        )
        return CatanRules.initialState(config).copy(phase = CatanPhase.AWAIT_ROLL, turn = 0, turnNumber = 1, setupIndex = 6)
    }

    private fun dice(total: Int): List<Int> = if (total <= 7) listOf(1, total - 1) else listOf(total - 6, 6)

    /** A cloth game with seat 0 and seat 1 both settled beside the first village, the robber elsewhere. */
    private fun clothGame(): Pair<CatanState, Int> {
        val s = start(SeaScenario.CLOTH_FOR_CATAN)
        val village = s.terrains.indexOf(Terrain.VILLAGE)
        val corners = s.topo.HEX_CORNERS[village]
        val elsewhere = s.terrains.indices.first { s.topo.land[it] && it != village && s.terrains[it] != Terrain.VILLAGE }
        val staged = s.copy(
            robber = elsewhere,
            buildings = s.buildings.toMutableList().also {
                it[corners[0]] = CatanBuilding(BuildingType.SETTLEMENT, 0)
                it[corners[3]] = CatanBuilding(BuildingType.CITY, 1)
            },
        )
        return staged to village
    }

    private fun roll(s: CatanState, number: Int) = CatanRules.applyMove(s, s.turn, RollDice(dice(number)))

    @Test
    fun `a village pays one cloth to every settlement beside it, a city no more`() {
        val (s, village) = clothGame()
        val number = s.numbers[village]
        assertTrue(number in 2..12 && number != 7)
        val after = roll(s, number)
        assertEquals(listOf(1, 1, 0), after.sea!!.cloth)
        assertEquals(SeaBoards.VILLAGE_CLOTH - 2, after.sea!!.villageCloth[village])
        assertTrue(after.log.any { "village" in it && "cloth" in it })
    }

    @Test
    fun `an empty village pays nothing and the last token goes to the seat nearest the roller`() {
        val (s, village) = clothGame()
        val low = s.copy(sea = s.sea!!.copy(villageCloth = s.sea!!.villageCloth.toMutableList().also { it[village] = 1 }))
        val after = roll(low.copy(turn = 1), low.numbers[village])
        assertEquals(listOf(0, 1, 0), after.sea!!.cloth)
        assertEquals(0, after.sea!!.villageCloth[village])
        val again = roll(after.copy(phase = CatanPhase.AWAIT_ROLL), after.numbers[village])
        assertEquals(listOf(0, 1, 0), again.sea!!.cloth)
    }

    @Test
    fun `the robber on a village stops it`() {
        val (s, village) = clothGame()
        val after = roll(s.copy(robber = village), s.numbers[village])
        assertEquals(listOf(0, 0, 0), after.sea!!.cloth)
    }

    @Test
    fun `every two cloth are a victory point, and the whole thing survives the wire format`() {
        val (s, _) = clothGame()
        val rich = s.copy(sea = s.sea!!.copy(cloth = listOf(5, 1, 0)))
        assertEquals(CatanRules.publicVictoryPoints(s)[0] + 2, CatanRules.publicVictoryPoints(rich)[0])
        assertEquals(CatanRules.publicVictoryPoints(s)[1], CatanRules.publicVictoryPoints(rich)[1])
        assertEquals(rich, CatanRules.decodeState(CatanRules.encodeState(rich)))
    }

    @Test
    fun `villages pay cloth with Cities and Knights too`() {
        val options = CatanOptions(
            playerCount = 3,
            pointsToWin = 14,
            expansions = setOf(CatanExpansion.SEAFARERS, CatanExpansion.CITIES_AND_KNIGHTS),
            scenario = SeaScenario.CLOTH_FOR_CATAN,
        )
        val config = TableConfig(
            gameId = GameCatalog.CATAN,
            seats = (0 until 3).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
            optionsJson = json.encodeToString(options),
            seed = 5L,
        )
        val s = CatanRules.initialState(config)
            .copy(phase = CatanPhase.AWAIT_ROLL, turn = 0, turnNumber = 1, setupIndex = 6)
        val village = s.terrains.indexOf(Terrain.VILLAGE)
        val elsewhere = s.terrains.indices.first { s.topo.land[it] && it != village && s.terrains[it] != Terrain.VILLAGE }
        val staged = s.copy(
            robber = elsewhere,
            buildings = s.buildings.toMutableList().also {
                it[s.topo.HEX_CORNERS[village][0]] = CatanBuilding(BuildingType.SETTLEMENT, 2)
            },
        )
        val after = roll(staged, staged.numbers[village])
        assertEquals(1, after.sea!!.cloth[2])
    }

    // ---- The Forgotten Tribe ----

    /** A tribe game, seat 0 with a road reaching a settlement site beside [chipHex], and plenty of cards. */
    private fun tribeGame(chip: TribeChip): Triple<CatanState, Int, Int> {
        val s = start(SeaScenario.FORGOTTEN_TRIBE)
        val hex = s.sea!!.chips.indexOfFirst { it != TribeChip.NONE }
        val chips = s.sea!!.chips.toMutableList().also { it[hex] = chip }
        val topo = s.topo
        val vertex = topo.HEX_CORNERS[hex].first { v -> topo.VERTEX_NEIGHBORS[v].all { s.buildings[it] == null } }
        val edge = topo.VERTEX_EDGES[vertex].first { topo.edgeLand[it] }
        val staged = s.copy(
            phase = CatanPhase.PLAYING,
            roads = s.roads.toMutableList().also { it[edge] = 0 },
            resources = List(3) { Resource.entries.associateWith { 4 } },
            sea = s.sea!!.copy(chips = chips),
        )
        return Triple(staged, hex, vertex)
    }

    @Test
    fun `the first settler beside a point chip takes the point`() {
        val (s, hex, vertex) = tribeGame(TribeChip.POINT)
        val after = CatanRules.applyMove(s, 0, BuildSettlement(vertex))
        assertEquals(1, after.sea!!.chipPoints[0])
        assertEquals(TribeChip.NONE, after.sea!!.chips[hex])
        assertEquals(CatanRules.publicVictoryPoints(s)[0] + 1 + 1 + 2, CatanRules.publicVictoryPoints(after)[0])
    }

    @Test
    fun `a harbour chip trades three to one anywhere`() {
        val (s, _, vertex) = tribeGame(TribeChip.HARBOUR)
        assertEquals(4, CatanRules.bestPortRatio(s, 0, Resource.WOOL))
        val after = CatanRules.applyMove(s, 0, BuildSettlement(vertex))
        assertEquals(listOf(0), after.sea!!.harbourSeats)
        assertEquals(3, CatanRules.bestPortRatio(after, 0, Resource.WOOL))
        assertEquals(4, CatanRules.bestPortRatio(after, 1, Resource.WOOL))
        assertTrue(CatanRules.legalMoves(after, 0).any { it is MaritimeTrade })
    }

    @Test
    fun `a gold chip asks for two resources of the settler's choice`() {
        val (s, _, vertex) = tribeGame(TribeChip.GOLD)
        val after = CatanRules.applyMove(s, 0, BuildSettlement(vertex))
        assertEquals(CatanPhase.GOLD, after.phase)
        assertEquals(listOf(GoldOwed(0, 2)), after.sea!!.gold)
        val done = CatanRules.applyMove(after, 0, CatanRules.legalMoves(after, 0).first())
        assertEquals(CatanPhase.PLAYING, done.phase)
    }

    // ---- Pirate Islands ----

    private fun fortGame(): Triple<CatanState, Int, Int> {
        val s = start(SeaScenario.PIRATE_ISLANDS).copy(
            phase = CatanPhase.PLAYING,
            resources = List(3) { Resource.entries.associateWith { 6 } },
        )
        val fort = s.terrains.indexOf(Terrain.FORTRESS)
        val edge = (0 until s.topo.EDGE_COUNT).first { s.topo.edgeSea[it] && fort in s.topo.EDGE_HEXES[it] }
        return Triple(s, fort, edge)
    }

    @Test
    fun `nobody settles a fortress island until the fortress falls`() {
        val (s, fort, _) = fortGame()
        val corner = s.topo.HEX_CORNERS[fort].first()
        assertTrue(SeaRules.fortressHolds(s, corner))
        assertTrue(!CatanRules.vertexOpenForSettlement(s, corner))
        val fort2 = s.terrains.indices.first { s.terrains[it] == Terrain.FORTRESS && it != fort }
        assertTrue(s.topo.islandOf[fort] != s.topo.islandOf[fort2])
    }

    @Test
    fun `a raid needs a ship beside the fortress and three cards, and three raids take it`() {
        val (s, fort, edge) = fortGame()
        val coord = s.topo.HEXES[fort]
        assertTrue(CatanRules.legalMoves(s, 0).none { it is RaidFortress })
        var state = s.copy(sea = s.sea!!.copy(ships = s.sea!!.ships.toMutableList().also { it[edge] = 0 }))
        assertTrue(RaidFortress(coord) in CatanRules.legalMoves(state, 0))
        val before = state.resources[0].getValue(Resource.ORE)
        repeat(3) { state = CatanRules.applyMove(state, 0, RaidFortress(coord)) }
        assertEquals(before - 3, state.resources[0].getValue(Resource.ORE))
        assertEquals(Terrain.DESERT, state.terrains[fort])
        assertEquals(2, state.sea!!.raidPoints[0])
        assertTrue(!SeaRules.fortressHolds(state, s.topo.HEX_CORNERS[fort].first()))
        assertTrue(CatanRules.legalMoves(state, 0).none { it is RaidFortress })
        // Seat 1 has no ship there and cannot raid.
        assertTrue(CatanRules.legalMoves(state.copy(turn = 1), 1).none { it is RaidFortress })
    }

    // ---- Wonders of Catan ----

    private fun wonderGame(city: Boolean = true): CatanState {
        val s = start(SeaScenario.WONDERS_OF_CATAN).copy(
            phase = CatanPhase.PLAYING,
            resources = List(3) { Resource.entries.associateWith { 9 } },
        )
        return if (!city) s else s.copy(
            buildings = s.buildings.toMutableList().also { it[0] = CatanBuilding(BuildingType.CITY, 0) },
        )
    }

    @Test
    fun `a wonder needs a city, each stage is a point, and the fourth stage wins`() {
        assertTrue(CatanRules.legalMoves(wonderGame(city = false), 0).none { it is BuildWonder })
        var s = wonderGame()
        val base = CatanRules.publicVictoryPoints(s)[0]
        for (stage in 1..3) {
            assertTrue(BuildWonder in CatanRules.legalMoves(s, 0))
            s = CatanRules.applyMove(s, 0, BuildWonder)
            assertEquals(stage, s.sea!!.wonders[0])
            assertEquals(base + stage, CatanRules.publicVictoryPoints(s)[0])
            assertEquals(CatanPhase.PLAYING, s.phase)
        }
        s = CatanRules.applyMove(s, 0, BuildWonder)
        assertEquals(CatanPhase.GAME_OVER, s.phase)
        assertEquals(0, s.winner)
        assertEquals(s, CatanRules.decodeState(CatanRules.encodeState(s)))
    }

    @Test
    fun `a wonder stage is not offered without the cards`() {
        val s = wonderGame().copy(resources = List(3) { Resource.entries.associateWith { 0 } })
        assertTrue(CatanRules.legalMoves(s, 0).none { it is BuildWonder })
    }

    // ---- Treasure Islands, Oases ----

    @Test
    fun `chests lie under the fog and are hidden from other views`() {
        for (scenario in listOf(SeaScenario.TREASURE_ISLANDS, SeaScenario.OASES)) {
            val s = start(scenario)
            val chests = s.sea!!.treasures.indices.filter { s.sea!!.treasures[it] != Treasure.NONE }
            assertEquals(minOf(5, s.terrains.count { it == Terrain.FOG }), chests.size)
            assertTrue(chests.all { s.terrains[it] == Terrain.FOG })
            assertTrue(CatanRules.viewFor(s, 1).sea!!.treasures.isEmpty())
        }
    }

    @Test
    fun `an oasis map starts everyone on the desert island, never beside an oasis`() {
        val s = start(SeaScenario.OASES)
        assertEquals(37, s.topo.islandOf.count { it == s.sea!!.home })
        val moves = CatanRules.legalMoves(s.copy(phase = CatanPhase.SETUP_FIRST), s.firstSeat).filterIsInstance<SetupPlace>()
        assertTrue(moves.isNotEmpty())
        assertTrue(moves.all { m -> s.topo.VERTEX_HEXES[m.vertex].none { s.terrains[it] == Terrain.FOG } })
    }

    /** A chest of [kind] under the first fog hex, with a road of seat 0's laid up to the edge that will reveal it. */
    private fun chestGame(kind: Treasure): Triple<CatanState, Int, Int> {
        val s = start(SeaScenario.OASES).copy(phase = CatanPhase.PLAYING)
        val topo = s.topo
        val hex = s.terrains.indexOf(Terrain.FOG)
        val chests = List(topo.HEX_COUNT) { if (it == hex) kind else Treasure.NONE }
        // Seat 0 owns the town beside a road that reaches the oasis; building the road finds it.
        val edge = topo.EDGE_VERTICES.indices.first { e -> hex in topo.EDGE_HEXES[e] && topo.edgeLand[e] }
        val staged = s.copy(
            resources = List(3) { Resource.entries.associateWith { 5 } },
            sea = s.sea!!.copy(treasures = chests),
        )
        return Triple(staged, hex, edge)
    }

    @Test
    fun `opening a chest pays its reward`() {
        val kinds = listOf(Treasure.BRICK_WOOL_GRAIN, Treasure.ROADS, Treasure.DEV_CARD, Treasure.CHOICE)
        for (kind in kinds) {
            val (s, _, _) = chestGame(kind)
            // Stage the find directly: reveal as if a road had just reached the hex.
            val topo = s.topo
            val hex = s.terrains.indexOf(Terrain.FOG)
            val edge = (0 until topo.EDGE_COUNT).first { hex in topo.EDGE_HEXES[it] && topo.edgeLand[it] }
            val after = SeaRules.reveal(s, 0, edge)
            assertTrue("$kind: the chest is announced", after.log.any { "treasure chest" in it })
            when (kind) {
                Treasure.DEV_CARD -> assertEquals(1, after.devHands[0].size)
                Treasure.CHOICE -> assertTrue(after.phase == CatanPhase.GOLD || after.log.any { "uncovers" in it })
                Treasure.ROADS -> assertTrue(after.resources[0].getValue(Resource.LUMBER) >= 7)
                else -> assertTrue(after.resources[0].getValue(Resource.WOOL) >= 6)
            }
        }
    }

    // ---- The Great Canal ----

    private fun canalGame(): Triple<CatanState, Int, CatanState> {
        val s = start(SeaScenario.GREAT_CANAL).copy(
            phase = CatanPhase.PLAYING,
            resources = List(3) { Resource.entries.associateWith { 9 } },
        )
        val tile = s.sea!!.canalNumbers.indexOfFirst { it != 0 }
        val staged = s.copy(
            buildings = s.buildings.toMutableList().also {
                it[s.topo.HEX_CORNERS[tile][0]] = CatanBuilding(BuildingType.SETTLEMENT, 0)
            },
        )
        return Triple(staged, tile, s)
    }

    @Test
    fun `a canal tile hides its number, and three digs turn it into fields`() {
        var (s, tile, _) = canalGame()
        assertEquals(0, s.numbers[tile])
        assertEquals(Terrain.DESERT, s.terrains[tile])
        val number = s.sea!!.canalNumbers[tile]
        val dig = DigCanal(s.topo.HEXES[tile])
        assertTrue(dig in CatanRules.legalMoves(s, 0))
        assertTrue(CatanRules.legalMoves(s.copy(turn = 1), 1).none { it is DigCanal })
        val before = CatanRules.publicVictoryPoints(s)[0]
        repeat(2) { s = CatanRules.applyMove(s, 0, dig) }
        assertEquals(Terrain.DESERT, s.terrains[tile])
        assertEquals(before + 1, CatanRules.publicVictoryPoints(s)[0])
        s = CatanRules.applyMove(s, 0, dig)
        assertEquals(Terrain.FIELDS, s.terrains[tile])
        assertEquals(number, s.numbers[tile])
        assertTrue(CatanRules.legalMoves(s, 0).none { it is DigCanal && it.hex == dig.hex })
    }
}
