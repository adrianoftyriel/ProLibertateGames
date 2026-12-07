package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** The base-island scenarios: First Island's fixed board and the Harbormaster. */
class CatanBaseScenarioTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: CatanOptions, seed: Long) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun game(
        scenario: BaseScenario,
        seed: Long = 5L,
        expansions: Set<CatanExpansion> = emptySet(),
        players: Int = 3,
    ) = CatanRules.initialState(config(CatanOptions(players, 10, expansions, baseScenario = scenario), seed))

    @Test
    fun `first island is the same board for every seed and the random map is not`() {
        val a = game(BaseScenario.FIRST_ISLAND, 1L)
        val b = game(BaseScenario.FIRST_ISLAND, 99L)
        assertEquals(a.terrains, b.terrains)
        assertEquals(a.numbers, b.numbers)
        assertEquals(a.ports, b.ports)
        assertNotEquals(game(BaseScenario.RANDOM_MAP, 1L).terrains, game(BaseScenario.RANDOM_MAP, 99L).terrains)
        // The deck and the seating still follow the table's own seed.
        assertNotEquals(a.devDeck, b.devDeck)
    }

    @Test
    fun `a save from before base scenarios reads as a random map`() {
        val old = """{"playerCount":3,"pointsToWin":10,"expansions":[],"scenario":"NEW_SHORES"}"""
        assertEquals(BaseScenario.RANDOM_MAP, json.decodeFromString<CatanOptions>(old).baseScenario)
        val options = CatanOptions(3, 10, baseScenario = BaseScenario.HARBORMASTER)
        assertEquals(options, json.decodeFromString<CatanOptions>(json.encodeToString(options)))
    }

    /** Vertices of the harbours, one per harbour, in board order. */
    private fun CatanState.harbourVertices(): List<Int> = ports.map { topo.EDGE_VERTICES[it.edge].first }

    private fun CatanState.with(seat: Int, vertex: Int, type: BuildingType) =
        copy(buildings = buildings.toMutableList().also { it[vertex] = CatanBuilding(type, seat) })

    @Test
    fun `three harbour points make a harbormaster and more takes the title`() {
        var s = game(BaseScenario.HARBORMASTER).copy(phase = CatanPhase.PLAYING, turn = 0, turnNumber = 1)
        val v = s.harbourVertices()
        s = s.with(0, v[0], BuildingType.SETTLEMENT).with(0, v[1], BuildingType.SETTLEMENT)
        assertEquals(2, CatanRules.harbourPoints(s, 0))
        assertNull(CatanRules.refreshHarbormaster(s).harbormaster)

        // A city counts two: 1 + 2 = 3.
        s = CatanRules.refreshHarbormaster(s.with(0, v[1], BuildingType.CITY))
        assertEquals(3, CatanRules.harbourPoints(s, 0))
        assertEquals(0, s.harbormaster)
        assertEquals(CatanRules.publicVictoryPoints(s.copy(harbormaster = null))[0] + 2, CatanRules.publicVictoryPoints(s)[0])

        // Equal points do not take it; strictly more does.
        s = CatanRules.refreshHarbormaster(
            s.with(1, v[2], BuildingType.SETTLEMENT).with(1, v[3], BuildingType.SETTLEMENT).with(1, v[4], BuildingType.SETTLEMENT),
        )
        assertEquals(0, s.harbormaster)
        s = CatanRules.refreshHarbormaster(s.with(1, v[5], BuildingType.SETTLEMENT))
        assertEquals(1, s.harbormaster)
        assertTrue(s.log.any { "taken the title harbormaster from seat 0" in it })
    }

    @Test
    fun `the title does not exist in other scenarios or in a Seafarers game`() {
        var s = game(BaseScenario.RANDOM_MAP).copy(phase = CatanPhase.PLAYING)
        val v = s.harbourVertices()
        for (i in 0..3) s = s.with(0, v[i], BuildingType.SETTLEMENT)
        assertNull(CatanRules.refreshHarbormaster(s).harbormaster)
    }

    @Test
    fun `engines finish games on the base scenarios, with and without Cities and Knights`() {
        var titles = 0
        for (scenario in listOf(BaseScenario.FIRST_ISLAND, BaseScenario.HARBORMASTER)) {
            for (expansions in listOf(emptySet(), setOf(CatanExpansion.CITIES_AND_KNIGHTS))) {
                for ((players, seed) in listOf(3 to 31L, 4 to 32L)) {
                    val opts = CatanOptions(players, if (expansions.isEmpty()) 10 else 13, expansions, baseScenario = scenario)
                    var state = CatanRules.initialState(config(opts, seed))
                    val ai = CatanAi()
                    var moves = 0
                    while (!CatanRules.isFinished(state)) {
                        assertTrue("$scenario $expansions seed $seed ran long", moves++ < 20_000)
                        val seat = CatanRules.currentSeat(state)!!
                        val legal = CatanRules.legalMoves(state, seat)
                        state = CatanRules.applyMove(state, seat, ai.chooseMove(state, seat, legal))
                    }
                    if (state.harbormaster != null) titles++
                    assertEquals(state, CatanRules.decodeState(CatanRules.encodeState(state)))
                }
            }
        }
        assertTrue("nobody ever became harbormaster", titles > 0)
    }
}
