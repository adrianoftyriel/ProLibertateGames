package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class CatanTbRulesTest {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    private fun config(options: CatanOptions, seed: Long = 7L) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map { PlayerSlot(it, "P$it", PlayerKind.AI, it) },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun startGame(
        scenario: TbScenario = TbScenario.NONE,
        variants: Set<TbVariant> = emptySet(),
        players: Int = if (TbVariant.TWO_PLAYER in variants) 2 else 3,
        seed: Long = 7L,
    ): CatanState {
        val opts = CatanOptions(
            playerCount = players,
            pointsToWin = if (scenario == TbScenario.NONE) 10 else scenario.defaultPoints,
            expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
            tbScenario = scenario,
            tbVariants = variants,
        )
        return CatanRules.initialState(config(opts, seed))
    }

    @Test
    fun `old saves without TB fields deserialize cleanly`() {
        val old = """{"playerCount":3,"pointsToWin":10,"expansions":[],"scenario":"NEW_SHORES","baseScenario":"RANDOM_MAP"}"""
        val decoded = json.decodeFromString<CatanOptions>(old)
        assertEquals(TbScenario.FISHERMEN, decoded.tbScenario)
        assertTrue(decoded.tbVariants.isEmpty())
        assertFalse(decoded.tutorial)
    }

    @Test
    fun `friendly robber blocks targeting players with 2 or fewer VP`() {
        val base = startGame(TbScenario.NONE, setOf(TbVariant.FRIENDLY_ROBBER))
        val ai = CatanAi()
        var s = base
        while (s.phase == CatanPhase.SETUP_FIRST || s.phase == CatanPhase.SETUP_SECOND) {
            val seat = CatanRules.currentSeat(s)!!
            s = CatanRules.applyMove(s, seat, ai.chooseMove(s, seat, CatanRules.legalMoves(s, seat)))
        }
        // All players have 2 VP right after setup, so Friendly Robber must fall back without stealing.
        val robberState = s.copy(phase = CatanPhase.ROBBER)
        val moves = CatanRules.legalMoves(robberState, robberState.turn).filterIsInstance<MoveRobber>()
        assertTrue(moves.isNotEmpty())
        assertTrue("No stealing allowed when everyone has <= 2 VP", moves.all { it.victim == null })
    }

    @Test
    fun `event cards deck has 36 production cards plus New Year and replaces dice`() {
        val s = startGame(TbScenario.NONE, setOf(TbVariant.EVENT_CARDS))
        val deck = s.tb!!.eventDeck
        assertEquals(37, deck.size)
        assertEquals(1, deck.count { it.isNewYear })
        assertTrue(deck.indexOfFirst { it.isNewYear } >= 31)

        var playing = s
        val ai = CatanAi()
        while (playing.phase != CatanPhase.AWAIT_ROLL) {
            val seat = CatanRules.currentSeat(playing)!!
            playing = CatanRules.applyMove(playing, seat, ai.chooseMove(playing, seat, CatanRules.legalMoves(playing, seat)))
        }
        val afterDraw = CatanRules.applyMove(playing, playing.turn, RollDice())
        assertNotNull(afterDraw.tb!!.lastEvent)
    }

    @Test
    fun `harbormaster variant awards 2 VP at 3 harbour points`() {
        var s = startGame(TbScenario.NONE, setOf(TbVariant.HARBORMASTER))
            .copy(phase = CatanPhase.PLAYING, turn = 0, turnNumber = 1)
        val portVertices = s.ports.map { s.topo.EDGE_VERTICES[it.edge].first }
        val buildings = s.buildings.toMutableList()
        buildings[portVertices[0]] = CatanBuilding(BuildingType.SETTLEMENT, 0)
        buildings[portVertices[1]] = CatanBuilding(BuildingType.CITY, 0)
        s = CatanRules.refreshHarbormaster(s.copy(buildings = buildings))
        assertEquals(0, s.harbormaster)
        assertEquals(CatanRules.publicVictoryPoints(s.copy(harbormaster = null))[0] + 2, CatanRules.publicVictoryPoints(s)[0])
    }

    @Test
    fun `two player variant gives double rolls and trade token actions`() {
        var s = startGame(TbScenario.NONE, setOf(TbVariant.TWO_PLAYER), players = 2)
        assertEquals(2, s.tb!!.twoPlayerRollsLeft)
        assertEquals(listOf(5, 5), s.tb!!.tradeTokens)
        assertTrue(s.tb!!.neutralBuildings.any { it != null })

        val ai = CatanAi()
        while (s.phase != CatanPhase.AWAIT_ROLL) {
            val seat = CatanRules.currentSeat(s)!!
            s = CatanRules.applyMove(s, seat, ai.chooseMove(s, seat, CatanRules.legalMoves(s, seat)))
        }
        val roll1 = CatanRules.applyMove(s, s.turn, RollDice(forced = listOf(3, 3)))
        assertEquals(CatanPhase.AWAIT_ROLL, roll1.phase)
        assertEquals(1, roll1.tb!!.twoPlayerRollsLeft)
        assertEquals(6, roll1.tb!!.firstRollNumber)

        val roll2 = CatanRules.applyMove(roll1, roll1.turn, RollDice(forced = listOf(4, 4)))
        assertEquals(CatanPhase.PLAYING, roll2.phase)
        assertEquals(0, roll2.tb!!.twoPlayerRollsLeft)
    }

    @Test
    fun `fishermen lake, fishing grounds, spending, and old boot rules`() {
        val s = startGame(TbScenario.FISHERMEN)
        val tb = s.tb!!
        assertTrue(Terrain.LAKE in s.terrains)
        assertEquals(6, tb.fishingGrounds.size)
        assertEquals(30, tb.fishPool.size)
        assertEquals(1, tb.fishPool.count { it.isBoot })

        val seat0 = 0
        val withBoot = s.copy(
            phase = CatanPhase.PLAYING,
            turn = seat0,
            turnNumber = 1,
            tb = tb.copy(
                oldBootOwner = seat0,
                fishHands = listOf(
                    listOf(FishToken(1, 2), FishToken(2, 2)),
                    emptyList(),
                    emptyList(),
                ),
                fishHandCounts = listOf(2, 0, 0),
            ),
        )
        // Old Boot requires +1 extra VP to win
        assertEquals(11, CatanTbRules.pointsRequiredToWin(withBoot, seat0))
        val legal = CatanRules.legalMoves(withBoot, seat0)
        assertTrue(legal.any { it is SpendFish && it.action == FishAction.TAKE_RESOURCE })
        assertTrue(legal.any { it is PassOldBoot })
    }

    @Test
    fun `rivers bridges award 3 gold and wealthiest vs poor settler score correctly`() {
        var s = startGame(TbScenario.RIVERS).copy(phase = CatanPhase.PLAYING, turn = 0, turnNumber = 1)
        val tb = s.tb!!
        assertEquals(2, s.terrains.count { it == Terrain.SWAMP })
        assertEquals(5, tb.bridgeEdges.size)

        // Place a settlement at an endpoint of a bridge edge so seat 0 can build a bridge
        val bridgeEdge = tb.bridgeEdges.first()
        val endV = s.topo.EDGE_VERTICES[bridgeEdge].first
        val b = s.buildings.toMutableList().also { it[endV] = CatanBuilding(BuildingType.SETTLEMENT, 0) }
        val res = s.resources.toMutableList().also {
            it[0] = it[0] + mapOf(Resource.LUMBER to 1, Resource.BRICK to 2)
        }
        s = s.copy(buildings = b, resources = res)
        assertTrue(BuildBridge(bridgeEdge) in CatanRules.legalMoves(s, 0))
        val after = CatanRules.applyMove(s, 0, BuildBridge(bridgeEdge))
        assertEquals(3, after.tb!!.gold[0])
        assertEquals(0, after.tb!!.wealthiestSettler)
        assertEquals(setOf(1, 2), after.tb!!.poorSettlers)
    }

    @Test
    fun `caravans auction and camel placement double road length`() {
        var s = startGame(TbScenario.CARAVANS)
        assertEquals(Terrain.OASIS, s.terrains[CatanBoard.hexIndex.getValue(HexCoord(0, 0))])
        val oasisIdx = s.terrains.indexOf(Terrain.OASIS)
        val origin0 = s.topo.HEX_CORNERS[oasisIdx][0]
        val edge = s.topo.VERTEX_EDGES[origin0].first()
        val roads = s.roads.toMutableList().also { it[edge] = 0 }
        s = s.copy(
            phase = CatanPhase.TB_CARAVAN_PLACE,
            turn = 0,
            roads = roads,
            tb = s.tb!!.copy(caravanWinner = 0, caravanPendingCount = 1),
        )
        val placeMove = PlaceCamel(0, edge)
        assertTrue(placeMove in CatanRules.legalMoves(s, 0))
        val after = CatanRules.applyMove(s, 0, placeMove)
        assertEquals(2, CatanTbRules.longestRoadFor(after, 0))
    }

    @Test
    fun `barbarian attack initializes castle, coastal barbarians, and 25 scenario cards`() {
        val s = startGame(TbScenario.BARBARIAN_ATTACK)
        assertEquals(Terrain.CASTLE, s.terrains[CatanBoard.hexIndex.getValue(HexCoord(0, 0))])
        assertEquals(25, s.tb!!.tbDevDeck.size)
        assertTrue(s.devDeck.isEmpty())
    }

    @Test
    fun `flagship traders and barbarians initializes trade hexes and wagons`() {
        val s = startGame(TbScenario.TRADERS_AND_BARBARIANS)
        assertTrue(Terrain.CASTLE in s.terrains)
        assertTrue(Terrain.GLASSWORKS in s.terrains)
        assertTrue(Terrain.QUARRY in s.terrains)
        assertEquals(3, s.tb!!.wagons.size)
        assertEquals(3, s.tb!!.barbariansOnEdge.size)
    }

    @Test
    fun `viewFor hides secret TB decks and other players fish and dev hands`() {
        val s = startGame(TbScenario.FISHERMEN, setOf(TbVariant.EVENT_CARDS))
        val withHands = s.copy(
            tb = s.tb!!.copy(
                fishHands = listOf(listOf(FishToken(1, 2)), listOf(FishToken(2, 3)), emptyList()),
                fishHandCounts = listOf(1, 1, 0),
            ),
        )
        val view = CatanRules.viewFor(withHands, 0)
        assertTrue(view.tb!!.eventDeck.isEmpty())
        assertTrue(view.tb!!.fishPool.isEmpty())
        assertEquals(1, view.tb!!.fishHands[0].size)
        assertTrue(view.tb!!.fishHands[1].isEmpty())
        assertEquals(1, view.tb!!.fishHandCounts[1])
    }
}
