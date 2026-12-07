package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class CatanRulesTest {

    private val json = Json { encodeDefaults = true }

    private fun config(
        options: CatanOptions = CatanOptions(),
        seed: Long = 7L,
    ) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    /**
     * A mid-game state on some seat's turn, built from a real island so the
     * terrain, tokens, robber and harbours are a genuine layout. What a test
     * bends with [adjust] is its own business; the moves it then asks about
     * are checked against the rules like any other.
     */
    private fun craft(
        options: CatanOptions = CatanOptions(),
        seed: Long = 7L,
        turn: Int = 0,
        adjust: CatanState.() -> CatanState = { this },
    ): CatanState = CatanRules.initialState(config(options, seed))
        .copy(phase = CatanPhase.PLAYING, turn = turn, turnNumber = 1)
        .adjust()

    private fun hand(vararg cards: Pair<Resource, Int>): Map<Resource, Int> =
        Resource.entries.associateWith { cards.toMap()[it] ?: 0 }

    private fun hands(vararg perSeat: Map<Resource, Int>, players: Int = 3): List<Map<Resource, Int>> =
        (0 until players).map { perSeat.getOrNull(it) ?: hand() }

    private fun CatanState.withBuilding(
        vertex: Int,
        type: BuildingType,
        owner: Int,
    ): CatanState = copy(buildings = buildings.toMutableList().also { it[vertex] = CatanBuilding(type, owner) })

    private fun CatanState.withRoad(edge: Int, owner: Int): CatanState =
        copy(roads = roads.toMutableList().also { it[edge] = owner })

    /** A roll whose dice add up to [total]. */
    private fun rollFor(total: Int): RollDice {
        val first = (total - 1).coerceAtMost(6)
        return RollDice(forced = listOf(first, total - first))
    }

    /** A producing hex corner whose other hexes bear a different number. */
    private data class Spot(val resource: Resource, val number: Int, val vertex: Int)

    private fun CatanState.pickSpot(): Spot {
        for (h in 0 until CatanBoard.HEX_COUNT) {
            val resource = terrains[h].produces ?: continue
            val number = numbers[h]
            val vertex = CatanBoard.HEX_CORNERS[h].firstOrNull { corner ->
                CatanBoard.VERTEX_HEXES[corner].all { it == h || numbers[it] != number }
            }
            if (vertex != null) return Spot(resource, number, vertex)
        }
        error("no clean producing corner on this island")
    }

    /** The six edges of hex [h], in walking order around it. */
    private fun hexRing(h: Int): List<Int> {
        val corners = CatanBoard.HEX_CORNERS[h]
        return (0..5).map { k ->
            val a = corners[k]
            val b = corners[(k + 1) % 6]
            CatanBoard.EDGE_VERTICES.indices.first { e ->
                val (x, y) = CatanBoard.EDGE_VERTICES[e]
                (x == a && y == b) || (x == b && y == a)
            }
        }
    }

    private fun sharedVertex(a: Int, b: Int): Int =
        ends(a).intersect(ends(b)).single()

    /** The two vertices of [edge], as a set. */
    private fun ends(edge: Int): Set<Int> {
        val (x, y) = CatanBoard.EDGE_VERTICES[edge]
        return setOf(x, y)
    }

    /** [count] vertices at least two edges apart, for standing buildings on. */
    private fun scattered(count: Int): List<Int> {
        val picked = mutableListOf<Int>()
        var v = 0
        while (picked.size < count) {
            if (CatanBoard.VERTEX_NEIGHBORS[v].none { it in picked }) picked += v
            v++
        }
        return picked
    }

    // -- Setup ---------------------------------------------------------------

    @Test
    fun `setup runs in snake order from the first seat and then that seat leads`() {
        var state = CatanRules.initialState(config())
        val first = state.firstSeat
        val order = mutableListOf<Int>()
        while (state.phase == CatanPhase.SETUP_FIRST || state.phase == CatanPhase.SETUP_SECOND) {
            val seat = CatanRules.currentSeat(state)!!
            order += seat
            state = CatanRules.applyMove(
                state, seat,
                CatanRules.legalMoves(state, seat).filterIsInstance<SetupPlace>().first(),
            )
        }
        val forward = (0 until 3).map { (first + it) % 3 }
        assertEquals(forward + forward.reversed(), order)
        assertEquals(CatanPhase.AWAIT_ROLL, state.phase)
        assertEquals(first, state.turn)
        assertEquals(1, state.turnNumber)
    }

    @Test
    fun `the first seat comes from the seed and varies between tables`() {
        val firsts = (1L..40L).map { CatanRules.initialState(config(seed = it)).firstSeat }
        assertEquals(firsts, (1L..40L).map { CatanRules.initialState(config(seed = it)).firstSeat })
        assertEquals(setOf(0, 1, 2), firsts.toSet())
        assertEquals(firsts[0], CatanRules.initialState(config(seed = 1L)).turn)
    }

    @Test
    fun `the second settlement earns one card from each adjacent land`() {
        var state = CatanRules.initialState(config())
        while (state.phase == CatanPhase.SETUP_FIRST || state.phase == CatanPhase.SETUP_SECOND) {
            val seat = CatanRules.currentSeat(state)!!
            val move = CatanRules.legalMoves(state, seat).filterIsInstance<SetupPlace>().first()
            val second = state.phase == CatanPhase.SETUP_SECOND
            val before = state.resources[seat]
            state = CatanRules.applyMove(state, seat, move)
            if (second) {
                val expected = CatanBoard.VERTEX_HEXES[move.vertex]
                    .mapNotNull { state.terrains[it].produces }
                    .groupingBy { it }.eachCount()
                    .let { earned ->
                        before.toMutableMap().also { hand ->
                            earned.forEach { (res, n) -> hand[res] = (hand[res] ?: 0) + n }
                        }
                    }
                assertEquals("seat $seat's second income", expected, state.resources[seat])
            } else {
                assertEquals("no income during the first pass", before, state.resources[seat])
            }
        }
    }

    @Test
    fun `setup leaves every settlement two edges from its neighbour`() {
        var state = CatanRules.initialState(config())
        while (state.phase == CatanPhase.SETUP_FIRST || state.phase == CatanPhase.SETUP_SECOND) {
            val seat = CatanRules.currentSeat(state)!!
            state = CatanRules.applyMove(
                state, seat,
                CatanRules.legalMoves(state, seat).filterIsInstance<SetupPlace>().first(),
            )
        }
        val placed = state.buildings.withIndex().filter { it.value != null }.map { it.index }
        assertEquals(6, placed.size)
        placed.forEach { v ->
            assertTrue(
                "a settlement stands beside $v",
                CatanBoard.VERTEX_NEIGHBORS[v].none { state.buildings[it] != null },
            )
        }
        // Every road laid in setup touches the settlement it was laid with.
        state.roads.withIndex().filter { it.value != NO_PLAYER }.forEach { (edge, _) ->
            val (a, b) = CatanBoard.EDGE_VERTICES[edge]
            assertTrue(
                "road $edge touches no settlement",
                state.buildings[a] != null || state.buildings[b] != null,
            )
        }
    }

    @Test
    fun `the island seats three or four`() {
        assertThrows { CatanOptions(playerCount = 2) }
        assertThrows { CatanOptions(playerCount = 5) }
        val fourSeats = config(CatanOptions(playerCount = 3))
            .let { it.copy(seats = it.seats.drop(1)) }
        assertThrows { CatanRules.initialState(fourSeats) }
    }

    // -- Production ----------------------------------------------------------

    @Test
    fun `a roll pays settlements singly and cities double`() {
        val base = craft()
        val spot = base.pickSpot()

        val settled = base.withBuilding(spot.vertex, BuildingType.SETTLEMENT, 0)
            .copy(phase = CatanPhase.AWAIT_ROLL, resources = hands(hand()))
        val afterSettlement = CatanRules.applyMove(settled, 0, rollFor(spot.number))
        assertEquals(1, afterSettlement.resources[0][spot.resource])
        assertEquals(CatanPhase.PLAYING, afterSettlement.phase)

        val raised = base.withBuilding(spot.vertex, BuildingType.CITY, 0)
            .copy(phase = CatanPhase.AWAIT_ROLL, resources = hands(hand()))
        val afterCity = CatanRules.applyMove(raised, 0, rollFor(spot.number))
        assertEquals(2, afterCity.resources[0][spot.resource])
    }

    @Test
    fun `the robber's hex produces nothing`() {
        val base = craft()
        val spot = base.pickSpot()
        val hex = CatanBoard.VERTEX_HEXES[spot.vertex].first { base.numbers[it] == spot.number }
        val state = base.withBuilding(spot.vertex, BuildingType.CITY, 0)
            .copy(phase = CatanPhase.AWAIT_ROLL, robber = hex, resources = hands(hand()))
        val after = CatanRules.applyMove(state, 0, rollFor(spot.number))
        assertEquals("the blocked city takes nothing", 0, after.resources[0][spot.resource])
    }

    @Test
    fun `a bank-short resource pays nobody`() {
        val base = craft()
        val spot = base.pickSpot()
        // A city wants two; the bank holds one, because seat 1 hoards the rest.
        val state = base.withBuilding(spot.vertex, BuildingType.CITY, 0)
            .copy(phase = CatanPhase.AWAIT_ROLL, resources = hands(hand(), hand(spot.resource to 18)))
        val after = CatanRules.applyMove(state, 0, rollFor(spot.number))
        assertEquals("the city takes nothing while the bank is short", 0, after.resources[0][spot.resource])
        assertEquals(18, after.resources[1][spot.resource])
    }

    // -- The robber ----------------------------------------------------------

    @Test
    fun `a seven with no overfull hand rides the robber directly`() {
        val state = craft().copy(
            phase = CatanPhase.AWAIT_ROLL,
            resources = hands(hand(), hand(Resource.LUMBER to 7), hand(Resource.BRICK to 7)),
        )
        val after = CatanRules.applyMove(state, 0, RollDice(forced = listOf(6, 1)))
        assertEquals(CatanPhase.ROBBER, after.phase)
        assertNull(after.discardSeat)
        assertTrue(after.log.any { it.startsWith("Seat 0 rolls 7") })
    }

    @Test
    fun `a seven makes overfull hands discard half in seat order`() {
        var state = craft().copy(
            phase = CatanPhase.AWAIT_ROLL,
            resources = hands(
                hand(),
                hand(Resource.LUMBER to 2, Resource.BRICK to 3, Resource.WOOL to 4), // 9 cards
                hand(Resource.GRAIN to 8), // 8 cards
            ),
        )
        state = CatanRules.applyMove(state, 0, RollDice(forced = listOf(3, 4)))
        assertEquals(CatanPhase.DISCARDING, state.phase)
        assertEquals(1, state.discardSeat)
        assertEquals(1, CatanRules.currentSeat(state))

        // Nine cards means four gone, exactly, and no other number of them.
        assertTrue(CatanRules.isLegalMove(state, 1, Discard(listOf(Resource.LUMBER, Resource.LUMBER, Resource.BRICK, Resource.BRICK))))
        assertFalse(CatanRules.isLegalMove(state, 1, Discard(listOf(Resource.LUMBER))))
        assertFalse(CatanRules.isLegalMove(state, 1, Discard(List(5) { Resource.WOOL })))
        state = CatanRules.applyMove(
            state, 1,
            Discard(listOf(Resource.LUMBER, Resource.LUMBER, Resource.BRICK, Resource.BRICK)),
        )
        assertEquals("seat 2 still owes the robber", CatanPhase.DISCARDING, state.phase)
        assertEquals(2, state.discardSeat)

        state = CatanRules.applyMove(state, 2, Discard(List(4) { Resource.GRAIN }))
        assertEquals(CatanPhase.ROBBER, state.phase)
        assertEquals("the roller moves the robber", 0, CatanRules.currentSeat(state))
        assertEquals(5, state.resourceCount(1))
        assertEquals(4, state.resourceCount(2))
    }

    @Test
    fun `the robber must move and steals one card from a built-up hex`() {
        val base = craft()
        val spot = base.pickSpot()
        val hex = CatanBoard.VERTEX_HEXES[spot.vertex].first { base.numbers[it] == spot.number }
        val elsewhere = (0 until CatanBoard.HEX_COUNT)
            .first { it != base.robber && it != hex }
        val state = base.withBuilding(spot.vertex, BuildingType.SETTLEMENT, 1)
            .copy(
                phase = CatanPhase.ROBBER,
                robber = elsewhere,
                resources = hands(hand(), hand(Resource.WOOL to 3)),
            )

        val moves = CatanRules.legalMoves(state, 0).filterIsInstance<MoveRobber>()
        assertTrue(
            "the robber may not stay put",
            moves.all { it.hex != CatanBoard.HEXES[state.robber] },
        )
        assertEquals("every other hex is reachable", 18, moves.map { it.hex }.distinct().size)

        val steal = moves.first { it.hex == CatanBoard.HEXES[hex] && it.victim == 1 }
        val after = CatanRules.applyMove(state, 0, steal)
        assertEquals(hex, after.robber)
        assertEquals(CatanPhase.PLAYING, after.phase)
        assertEquals(2, after.resources[1][Resource.WOOL])
        assertEquals(1, after.resourceCount(0))
    }

    @Test
    fun `a forced roll must be two honest dice, and only tests may send it`() {
        val state = craft().copy(phase = CatanPhase.AWAIT_ROLL)
        assertTrue(CatanRules.isLegalMove(state, 0, RollDice(forced = listOf(3, 4))))
        assertFalse(CatanRules.isLegalMove(state, 0, RollDice(forced = listOf(7, 0))))
        assertFalse(CatanRules.isLegalMove(state, 0, RollDice(forced = listOf(3))))
        // The derived roll is the enumerated move; a forced one is structural only.
        assertTrue(RollDice() in CatanRules.legalMoves(state, 0))
        assertFalse(RollDice(forced = listOf(3, 4)) in CatanRules.legalMoves(state, 0))
    }

    // -- Building ------------------------------------------------------------

    @Test
    fun `a road must attach to the builder's own network`() {
        val state = craft().copy(resources = hands(hand(Resource.LUMBER to 1, Resource.BRICK to 1)))
        assertTrue("nothing to attach to", CatanRules.legalMoves(state, 0).none { it is BuildRoad })

        val e0 = CatanBoard.VERTEX_EDGES[0][0]
        val attached = state.withRoad(e0, 0)
        val roads = CatanRules.legalMoves(attached, 0).filterIsInstance<BuildRoad>()
        assertEquals(
            "roads may only fan out from the network",
            CatanBoard.EDGE_NEIGHBORS[e0].map { BuildRoad(it) }.toSet(),
            roads.toSet(),
        )
    }

    /** Seat 0 owns a settlement at vertex 0 and a two-road chain v0 - w - x; `beyond` continues past x. */
    private data class Chain(val state: CatanState, val x: Int, val beyond: Int, val spur: Int?)

    private fun chain(): Chain {
        val e1 = CatanBoard.VERTEX_EDGES[0][0]
        val w = CatanBoard.otherEnd(e1, 0)
        val e2 = CatanBoard.VERTEX_EDGES[w].first { it != e1 }
        val x = CatanBoard.otherEnd(e2, w)
        val beyond = CatanBoard.VERTEX_EDGES[x].first { it != e2 }
        val spur = CatanBoard.VERTEX_EDGES[w].firstOrNull { it != e1 && it != e2 }
        val state = craft()
            .copy(resources = hands(hand(Resource.LUMBER to 5, Resource.BRICK to 5)))
            .withBuilding(0, BuildingType.SETTLEMENT, 0)
            .withRoad(e1, 0)
            .withRoad(e2, 0)
        return Chain(state, x, beyond, spur)
    }

    @Test
    fun `a road cannot be built past an opponent's settlement`() {
        val (open, x, beyond, spur) = chain()
        assertTrue("open crossing: the road continues", BuildRoad(beyond) in CatanRules.legalMoves(open, 0))

        val blocked = open.withBuilding(x, BuildingType.SETTLEMENT, 1)
        assertFalse(
            "an opponent's settlement on the crossing breaks the network",
            BuildRoad(beyond) in CatanRules.legalMoves(blocked, 0),
        )
        // The same through a city, and while laying free roads from Road Building.
        val city = open.withBuilding(x, BuildingType.CITY, 1)
        assertFalse(BuildRoad(beyond) in CatanRules.legalMoves(city, 0))
        val free = blocked.copy(phase = CatanPhase.FREE_ROADS, pendingFreeRoads = 2)
        assertFalse(BuildRoad(beyond) in CatanRules.legalMoves(free, 0))
        // The rest of the network is untouched: the spur at the other crossing still works.
        if (spur != null) assertTrue(BuildRoad(spur) in CatanRules.legalMoves(blocked, 0))
    }

    @Test
    fun `your own settlement on the crossing does not block your road`() {
        val (open, x, beyond, _) = chain()
        val own = open.withBuilding(x, BuildingType.SETTLEMENT, 0)
        assertTrue(BuildRoad(beyond) in CatanRules.legalMoves(own, 0))
    }

    @Test
    fun `a player runs out of pieces`() {
        val rich = hands(
            hand(
                Resource.LUMBER to 9, Resource.BRICK to 9, Resource.WOOL to 9,
                Resource.GRAIN to 9, Resource.ORE to 9,
            ),
        )

        // Roads: fifteen, and no sixteenth - in the main phase or from Road Building.
        var roads = craft().copy(resources = rich).withBuilding(0, BuildingType.SETTLEMENT, 0)
        repeat(14) {
            roads = roads.withRoad(CatanRules.legalMoves(roads, 0).filterIsInstance<BuildRoad>().first().edge, 0)
        }
        assertTrue("fourteen laid: one more is allowed", CatanRules.legalMoves(roads, 0).any { it is BuildRoad })
        roads = roads.withRoad(CatanRules.legalMoves(roads, 0).filterIsInstance<BuildRoad>().first().edge, 0)
        assertEquals(15, roads.roads.count { it == 0 })
        assertTrue("fifteen laid: none left", CatanRules.legalMoves(roads, 0).none { it is BuildRoad })
        val free = roads.copy(phase = CatanPhase.FREE_ROADS, pendingFreeRoads = 2)
        assertEquals(listOf<CatanMove>(EndFreeRoads), CatanRules.legalMoves(free, 0))

        // Settlements: five.
        val homes = scattered(7)
        var settled = craft().copy(resources = rich)
        for (i in 0 until 4) settled = settled.withBuilding(homes[i], BuildingType.SETTLEMENT, 0)
        settled = settled.withRoad(CatanBoard.VERTEX_EDGES[homes[5]][0], 0)
        assertTrue("four standing: a fifth is allowed", BuildSettlement(homes[5]) in CatanRules.legalMoves(settled, 0))
        settled = settled.withBuilding(homes[4], BuildingType.SETTLEMENT, 0)
        assertFalse("five standing: no sixth", BuildSettlement(homes[5]) in CatanRules.legalMoves(settled, 0))

        // Cities: four. A raised settlement returns to the supply, so five settlements stays possible.
        var raised = craft().copy(resources = rich)
        for (i in 0 until 3) raised = raised.withBuilding(homes[i], BuildingType.CITY, 0)
        raised = raised.withBuilding(homes[3], BuildingType.SETTLEMENT, 0)
        assertTrue("three cities: a fourth is allowed", BuildCity(homes[3]) in CatanRules.legalMoves(raised, 0))
        raised = raised.withBuilding(homes[3], BuildingType.CITY, 0).withBuilding(homes[4], BuildingType.SETTLEMENT, 0)
        assertFalse("four cities: no fifth", BuildCity(homes[4]) in CatanRules.legalMoves(raised, 0))
    }

    @Test
    fun `a settlement needs an open vertex on the network, a city one of yours`() {
        val base = craft()
        val homes = scattered(3)
        val state = base.withBuilding(homes[0], BuildingType.SETTLEMENT, 0)
            .withRoad(CatanBoard.VERTEX_EDGES[homes[1]][0], 0)
            .copy(resources = hands(hand(Resource.LUMBER to 1, Resource.BRICK to 1, Resource.WOOL to 1, Resource.GRAIN to 2, Resource.ORE to 3)))

        // Reachable: open, two edges from anything standing, on seat 0's road.
        assertTrue(BuildSettlement(homes[1]) in CatanRules.legalMoves(state, 0))
        // One edge from a standing settlement is too close, network or not.
        val tooClose = CatanBoard.VERTEX_NEIGHBORS[homes[0]].first()
        assertTrue(BuildSettlement(tooClose) !in CatanRules.legalMoves(state, 0))
        // Open but off the network is out of reach.
        assertTrue(BuildSettlement(homes[2]) !in CatanRules.legalMoves(state, 0))

        // Raising costs two grain and three ore.
        val raised = CatanRules.applyMove(state, 0, BuildCity(homes[0]))
        assertEquals(BuildingType.CITY, raised.buildings[homes[0]]?.type)
        assertEquals(hand(Resource.LUMBER to 1, Resource.BRICK to 1, Resource.WOOL to 1, Resource.GRAIN to 0, Resource.ORE to 0), raised.resources[0])
    }

    // -- Trade ---------------------------------------------------------------

    @Test
    fun `a domestic offer names any two multisets and waits on the table`() {
        val state = craft().copy(
            resources = hands(
                hand(Resource.LUMBER to 3),
                hand(Resource.BRICK to 2),
                hand(),
            ),
        )
        val offer = OfferTrade(to = 1, give = listOf(Resource.LUMBER, Resource.LUMBER), get = listOf(Resource.BRICK))
        assertTrue(CatanRules.isLegalMove(state, 0, offer))
        assertFalse("not the addressee's turn", CatanRules.isLegalMove(state, 1, offer))
        assertFalse("never to oneself", CatanRules.isLegalMove(state, 0, offer.copy(to = 0)))
        assertFalse(
            "like for like is not a trade",
            CatanRules.isLegalMove(state, 0, OfferTrade(1, listOf(Resource.LUMBER, Resource.BRICK), listOf(Resource.BRICK, Resource.LUMBER))),
        )
        assertFalse(
            "an empty leg is not a trade",
            CatanRules.isLegalMove(state, 0, OfferTrade(1, listOf(Resource.LUMBER), emptyList())),
        )
        assertFalse(
            "cards the offerer does not hold cannot be promised",
            CatanRules.isLegalMove(state, 0, OfferTrade(1, listOf(Resource.ORE), listOf(Resource.BRICK))),
        )

        val table = CatanRules.applyMove(state, 0, offer)
        assertEquals(CatanPhase.TRADE_PENDING, table.phase)
        assertEquals(1, CatanRules.currentSeat(table))
        assertEquals(TradeOffer(by = 0, to = 1, give = listOf(Resource.LUMBER, Resource.LUMBER), get = listOf(Resource.BRICK)), table.pendingTrade)
    }

    @Test
    fun `an accepted offer crosses the cards and a declined one clears the table`() {
        val offered = craft().copy(
            phase = CatanPhase.TRADE_PENDING,
            pendingTrade = TradeOffer(
                by = 0, to = 1,
                give = listOf(Resource.LUMBER, Resource.LUMBER),
                get = listOf(Resource.BRICK),
            ),
            resources = hands(
                hand(Resource.LUMBER to 3),
                hand(Resource.BRICK to 2),
                hand(),
            ),
        )
        val accepted = CatanRules.applyMove(offered, 1, AcceptTrade)
        assertEquals(CatanPhase.PLAYING, accepted.phase)
        assertNull(accepted.pendingTrade)
        assertEquals(hand(Resource.LUMBER to 1, Resource.BRICK to 1), accepted.resources[0])
        assertEquals(hand(Resource.LUMBER to 2, Resource.BRICK to 1), accepted.resources[1])

        val declined = CatanRules.applyMove(offered, 1, DeclineTrade)
        assertEquals(CatanPhase.PLAYING, declined.phase)
        assertNull(declined.pendingTrade)
        assertEquals("a refusal leaves the cards where they were", offered.resources, declined.resources)
    }

    @Test
    fun `an offer the addressee cannot honour can only be declined`() {
        val offered = craft().copy(
            phase = CatanPhase.TRADE_PENDING,
            pendingTrade = TradeOffer(
                by = 0, to = 1,
                give = listOf(Resource.LUMBER, Resource.LUMBER),
                get = listOf(Resource.BRICK),
            ),
            resources = hands(hand(Resource.LUMBER to 3), hand(), hand()),
        )
        assertEquals(listOf<CatanMove>(DeclineTrade), CatanRules.legalMoves(offered, 1))
    }

    private val twoLumberForBrick =
        OfferTrade(to = null, give = listOf(Resource.LUMBER, Resource.LUMBER), get = listOf(Resource.BRICK))

    private fun openTable() = craft().copy(
        resources = hands(
            hand(Resource.LUMBER to 3),
            hand(Resource.BRICK to 2),
            hand(Resource.BRICK to 1, Resource.WOOL to 1),
        ),
    )

    @Test
    fun `an open offer asks each other seat in turn until one accepts`() {
        val state = openTable()
        assertTrue(CatanRules.isLegalMove(state, 0, twoLumberForBrick))
        val asked1 = CatanRules.applyMove(state, 0, twoLumberForBrick)
        assertEquals(CatanPhase.TRADE_PENDING, asked1.phase)
        assertEquals(1, CatanRules.currentSeat(asked1))

        val asked2 = CatanRules.applyMove(asked1, 1, DeclineTrade)
        assertEquals("a decline passes the offer on", 2, CatanRules.currentSeat(asked2))
        assertEquals(CatanPhase.TRADE_PENDING, asked2.phase)

        val done = CatanRules.applyMove(asked2, 2, AcceptTrade)
        assertEquals(CatanPhase.PLAYING, done.phase)
        assertNull(done.pendingTrade)
        assertEquals(hand(Resource.LUMBER to 1, Resource.BRICK to 1), done.resources[0])
        assertEquals(hand(Resource.LUMBER to 2, Resource.WOOL to 1), done.resources[2])
        assertEquals("seat 1 never took part", state.resources[1], done.resources[1])
    }

    @Test
    fun `an open offer nobody wants lapses back to the offerer`() {
        var table = CatanRules.applyMove(openTable(), 0, twoLumberForBrick)
        table = CatanRules.applyMove(table, 1, DeclineTrade)
        table = CatanRules.applyMove(table, 2, DeclineTrade)
        assertEquals(CatanPhase.PLAYING, table.phase)
        assertNull(table.pendingTrade)
        assertEquals(0, CatanRules.currentSeat(table))
    }

    @Test
    fun `seats with no cards are not asked`() {
        val state = openTable().copy(resources = hands(hand(Resource.LUMBER to 3), hand(), hand(Resource.BRICK to 1)))
        val table = CatanRules.applyMove(state, 0, twoLumberForBrick)
        assertEquals(2, CatanRules.currentSeat(table))
    }

    @Test
    fun `a counter is kept and the offerer chooses once everyone has answered`() {
        var table = CatanRules.applyMove(openTable(), 0, twoLumberForBrick)
        // Seat 1 will not give a brick for two lumber but would for three.
        val counter = CounterTrade(give = listOf(Resource.BRICK), get = listOf(Resource.LUMBER, Resource.LUMBER, Resource.LUMBER))
        assertTrue(CatanRules.isLegalMove(table, 1, counter))
        table = CatanRules.applyMove(table, 1, counter)
        assertEquals(2, CatanRules.currentSeat(table))
        table = CatanRules.applyMove(table, 2, DeclineTrade)

        assertEquals(CatanPhase.TRADE_COUNTERS, table.phase)
        assertEquals("the offerer chooses", 0, CatanRules.currentSeat(table))
        assertEquals(
            listOf<CatanMove>(AcceptCounter(1), DismissCounters),
            CatanRules.legalMoves(table, 0),
        )

        val taken = CatanRules.applyMove(table, 0, AcceptCounter(1))
        assertEquals(CatanPhase.PLAYING, taken.phase)
        assertNull(taken.pendingTrade)
        assertEquals(hand(Resource.BRICK to 1), taken.resources[0])
        assertEquals(hand(Resource.LUMBER to 3, Resource.BRICK to 1), taken.resources[1])
    }

    @Test
    fun `counters can all be turned down`() {
        var table = CatanRules.applyMove(openTable(), 0, twoLumberForBrick)
        table = CatanRules.applyMove(
            table, 1,
            CounterTrade(listOf(Resource.BRICK), listOf(Resource.LUMBER, Resource.LUMBER, Resource.LUMBER)),
        )
        table = CatanRules.applyMove(table, 2, DeclineTrade)
        val after = CatanRules.applyMove(table, 0, DismissCounters)
        assertEquals(CatanPhase.PLAYING, after.phase)
        assertNull(after.pendingTrade)
        assertEquals(openTable().resources, after.resources)
    }

    @Test
    fun `a counter must differ from the offer and be affordable`() {
        val table = CatanRules.applyMove(openTable(), 0, twoLumberForBrick)
        assertFalse(
            "the offer as made is an accept, not a counter",
            CatanRules.isLegalMove(table, 1, CounterTrade(listOf(Resource.BRICK), listOf(Resource.LUMBER, Resource.LUMBER))),
        )
        assertFalse(
            "cannot promise cards not held",
            CatanRules.isLegalMove(table, 1, CounterTrade(listOf(Resource.ORE), listOf(Resource.LUMBER))),
        )
        assertFalse(
            "cannot ask for cards the offerer lacks",
            CatanRules.isLegalMove(table, 1, CounterTrade(listOf(Resource.BRICK), listOf(Resource.ORE))),
        )
        assertFalse(
            "only the seat being asked may counter",
            CatanRules.isLegalMove(table, 2, CounterTrade(listOf(Resource.WOOL), listOf(Resource.LUMBER))),
        )
    }

    @Test
    fun `the bank trades four for one and harbours do better`() {
        val base = craft()
        val lumberPort = base.ports.first { it.resource == Resource.LUMBER }
        val genericPort = base.ports.first { it.resource == null }
        val portSide = { port: Port -> CatanBoard.EDGE_VERTICES[port.edge].first }

        val plain = base.copy(resources = hands(hand(Resource.LUMBER to 4)))
        assertEquals(4, CatanRules.bestPortRatio(plain, 0, Resource.LUMBER))
        val viaBank = CatanRules.applyMove(plain, 0, MaritimeTrade(Resource.LUMBER, Resource.BRICK))
        assertEquals(hand(Resource.BRICK to 1), viaBank.resources[0])

        val special = base.withBuilding(portSide(lumberPort), BuildingType.SETTLEMENT, 0)
            .copy(resources = hands(hand(Resource.LUMBER to 2)))
        assertEquals(2, CatanRules.bestPortRatio(special, 0, Resource.LUMBER))
        assertEquals(4, CatanRules.bestPortRatio(special, 0, Resource.BRICK))
        val viaPort = CatanRules.applyMove(special, 0, MaritimeTrade(Resource.LUMBER, Resource.BRICK))
        assertEquals(hand(Resource.BRICK to 1), viaPort.resources[0])

        val generic = base.withBuilding(portSide(genericPort), BuildingType.SETTLEMENT, 0)
            .copy(resources = hands(hand(Resource.LUMBER to 3)))
        assertEquals(3, CatanRules.bestPortRatio(generic, 0, Resource.LUMBER))
        val viaGeneric = CatanRules.applyMove(generic, 0, MaritimeTrade(Resource.LUMBER, Resource.BRICK))
        assertEquals(hand(Resource.BRICK to 1), viaGeneric.resources[0])
    }

    @Test
    fun `a bank trade needs the cards and a bank with something to give`() {
        val base = craft()
        assertFalse(
            "three is one short of the bank's four",
            CatanRules.isLegalMove(
                base.copy(resources = hands(hand(Resource.LUMBER to 3))),
                0,
                MaritimeTrade(Resource.LUMBER, Resource.BRICK),
            ),
        )
        assertFalse(
            "the bank holds no brick to give",
            CatanRules.isLegalMove(
                base.copy(resources = hands(hand(Resource.LUMBER to 4), hand(Resource.BRICK to 19))),
                0,
                MaritimeTrade(Resource.LUMBER, Resource.BRICK),
            ),
        )
        assertFalse(
            "no resource trades for itself",
            CatanRules.isLegalMove(
                base.copy(resources = hands(hand(Resource.LUMBER to 4))),
                0,
                MaritimeTrade(Resource.LUMBER, Resource.LUMBER),
            ),
        )
        assertTrue(
            CatanRules.isLegalMove(
                base.copy(resources = hands(hand(Resource.LUMBER to 4))),
                0,
                MaritimeTrade(Resource.LUMBER, Resource.BRICK),
            ),
        )
    }

    // -- Development cards ---------------------------------------------------

    @Test
    fun `buying a card costs wool, grain and ore and hides it until next turn`() {
        val base = craft().copy(resources = hands(hand(Resource.WOOL to 1, Resource.GRAIN to 1, Resource.ORE to 1)))
        val top = base.devDeck.first()
        val state = CatanRules.applyMove(base, 0, BuyDevCard)
        assertEquals(hand(), state.resources[0])
        assertEquals(listOf(top.copy(boughtTurn = 1)), state.devHands[0])
        assertEquals(listOf(1, 0, 0), state.devHandCounts)
        assertEquals(base.devDeck.drop(1), state.devDeck)
        assertTrue("bought this turn, playable next", CatanRules.legalMoves(state, 0).none { it is PlayKnight })
    }

    @Test
    fun `a knight may not be played before the roll`() {
        val state = craft().copy(
            phase = CatanPhase.AWAIT_ROLL,
            devHands = listOf(listOf(DevCard(90, DevCardType.KNIGHT, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
        )
        assertEquals(listOf<CatanMove>(RollDice()), CatanRules.legalMoves(state, 0))
    }

    @Test
    fun `a card bought on an earlier turn is playable, one per turn`() {
        val knight = DevCard(90, DevCardType.KNIGHT, 0)
        val roadBuilding = DevCard(91, DevCardType.ROAD_BUILDING, 0)
        val state = craft().copy(
            devHands = listOf(listOf(knight, roadBuilding), emptyList(), emptyList()),
            devHandCounts = listOf(2, 0, 0),
        )
        val moves = CatanRules.legalMoves(state, 0)
        assertTrue(PlayKnight(90) in moves)
        assertTrue(PlayRoadBuilding(91) in moves)

        val after = CatanRules.applyMove(state, 0, PlayKnight(90))
        assertEquals(CatanPhase.ROBBER, after.phase)
        assertEquals(1, after.knightsPlayed[0])
        assertEquals(listOf(roadBuilding), after.devHands[0])
        assertTrue(after.devCardPlayedThisTurn)

        // The robber rides first, then the turn owner may build and trade —
        // but not play a second card.
        val robberMove = CatanRules.legalMoves(after, 0).filterIsInstance<MoveRobber>().first()
        val playing = CatanRules.applyMove(after, 0, robberMove)
        assertEquals(CatanPhase.PLAYING, playing.phase)
        assertTrue(
            "one development card a turn",
            CatanRules.legalMoves(playing, 0).none { it is PlayRoadBuilding },
        )
    }

    @Test
    fun `three knights take Largest Army, and only a strictly larger army steals it`() {
        val firstToThree = craft().copy(
            devHands = listOf(listOf(DevCard(90, DevCardType.KNIGHT, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
            knightsPlayed = listOf(2, 0, 0),
        )
        val took = CatanRules.applyMove(firstToThree, 0, PlayKnight(90))
        assertEquals(0, took.largestArmyOwner)
        assertEquals(5, CatanRules.publicVictoryPoints(took)[0])

        // A tie does not steal it.
        val tied = craft().copy(
            devHands = listOf(listOf(DevCard(91, DevCardType.KNIGHT, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
            knightsPlayed = listOf(2, 3, 0),
            largestArmyOwner = 1,
        )
        val kept = CatanRules.applyMove(tied, 0, PlayKnight(91))
        assertEquals("the incumbent keeps a tie", 1, kept.largestArmyOwner)

        // A fourth knight does.
        val stronger = craft().copy(
            devHands = listOf(listOf(DevCard(92, DevCardType.KNIGHT, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
            knightsPlayed = listOf(3, 3, 0),
            largestArmyOwner = 1,
        )
        val stolen = CatanRules.applyMove(stronger, 0, PlayKnight(92))
        assertEquals(0, stolen.largestArmyOwner)
        assertEquals(5, CatanRules.publicVictoryPoints(stolen)[0])
        assertEquals(0, CatanRules.publicVictoryPoints(stolen)[1])
    }

    @Test
    fun `Road Building lays two free segments and may be forfeited`() {
        val centre = CatanBoard.hexIndex.getValue(HexCoord(0, 0))
        val ring = hexRing(centre)
        val base = craft()
            .copy(
                resources = hands(hand(Resource.LUMBER to 9, Resource.BRICK to 9)),
                devHands = listOf(listOf(DevCard(93, DevCardType.ROAD_BUILDING, 0)), emptyList(), emptyList()),
                devHandCounts = listOf(1, 0, 0),
            )
            .withRoad(ring[0], 0)

        val opened = CatanRules.applyMove(base, 0, PlayRoadBuilding(93))
        assertEquals(CatanPhase.FREE_ROADS, opened.phase)
        assertEquals(2, opened.pendingFreeRoads)
        assertTrue(EndFreeRoads in CatanRules.legalMoves(opened, 0))

        val first = CatanRules.applyMove(opened, 0, BuildRoad(ring[1]))
        assertEquals(CatanPhase.FREE_ROADS, first.phase)
        assertEquals(1, first.pendingFreeRoads)
        assertEquals("free roads cost nothing", base.resources[0], first.resources[0])

        val forfeited = CatanRules.applyMove(first, 0, EndFreeRoads)
        assertEquals(CatanPhase.PLAYING, forfeited.phase)
        assertEquals(0, forfeited.pendingFreeRoads)
        assertEquals(base.resources[0], forfeited.resources[0])
        assertEquals(2, forfeited.roads.count { it == 0 })
    }

    @Test
    fun `Monopoly seizes every card of the named resource`() {
        val state = craft().copy(
            resources = hands(
                hand(Resource.WOOL to 2, Resource.GRAIN to 1),
                hand(Resource.WOOL to 3, Resource.BRICK to 1),
                hand(Resource.WOOL to 1),
            ),
            devHands = listOf(listOf(DevCard(94, DevCardType.MONOPOLY, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
        )
        val after = CatanRules.applyMove(state, 0, PlayMonopoly(94, Resource.WOOL))
        assertEquals(hand(Resource.WOOL to 6, Resource.GRAIN to 1), after.resources[0])
        assertEquals(hand(Resource.BRICK to 1), after.resources[1])
        assertEquals(hand(), after.resources[2])
        assertTrue(after.devHands[0].isEmpty())
        assertTrue(after.devCardPlayedThisTurn)
        assertEquals(CatanPhase.PLAYING, after.phase)
    }

    @Test
    fun `Year of Plenty takes two cards the bank can pay`() {
        val base = craft().copy(
            devHands = listOf(listOf(DevCard(95, DevCardType.YEAR_OF_PLENTY, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
        )
        val took = CatanRules.applyMove(base, 0, PlayYearOfPlenty(95, listOf(Resource.GRAIN, Resource.ORE)))
        assertEquals(hand(Resource.GRAIN to 1, Resource.ORE to 1), took.resources[0])

        // The bank holds a single grain, seat 1 keeping the other eighteen:
        // two grain cannot be taken.
        val shortBank = base.copy(resources = hands(hand(), hand(Resource.GRAIN to 18), hand()))
        assertTrue(
            "two of a kind needs a bank that can pay both",
            PlayYearOfPlenty(95, listOf(Resource.GRAIN, Resource.GRAIN)) !in CatanRules.legalMoves(shortBank, 0),
        )
        assertTrue(
            PlayYearOfPlenty(95, listOf(Resource.GRAIN, Resource.ORE)) in CatanRules.legalMoves(shortBank, 0),
        )
    }

    // -- Longest Road --------------------------------------------------------

    @Test
    fun `a closed ring counts as a simple path, not as two loops`() {
        val centre = CatanBoard.hexIndex.getValue(HexCoord(0, 0))
        val ring = hexRing(centre)
        var state = craft()
        ring.forEach { state = state.withRoad(it, 0) }
        assertEquals("six segments around one hex count five", 5, CatanRules.longestRoadFor(state, 0))
    }

    @Test
    fun `five segments take Longest Road, a tie keeps it, a settlement breaks it`() {
        val centre = CatanBoard.hexIndex.getValue(HexCoord(0, 0))
        val ring = hexRing(centre)
        // A challenger's path on a hex that touches neither the centre nor its ring.
        val far = (0 until CatanBoard.HEX_COUNT).first { h ->
            h != centre && CatanBoard.HEX_NEIGHBORS[h].none { it == centre }
        }.let { hexRing(it) }

        var state = craft().copy(resources = hands(hand(Resource.LUMBER to 1, Resource.BRICK to 1)))
        ring.take(4).forEach { state = state.withRoad(it, 0) }
        state = CatanRules.applyMove(state, 0, BuildRoad(ring[4]))
        assertEquals("the fifth segment takes the award", 0, state.longestRoadOwner)
        assertEquals(5, CatanRules.longestRoadFor(state, 0))

        // An equal five does not steal it.
        var challenger = state.copy(turn = 1, resources = hands(hand(), hand(Resource.LUMBER to 1, Resource.BRICK to 1)))
        far.take(4).forEach { challenger = challenger.withRoad(it, 1) }
        challenger = CatanRules.applyMove(challenger, 1, BuildRoad(far[4]))
        assertEquals("the incumbent keeps a tie", 0, challenger.longestRoadOwner)
        assertEquals(5, CatanRules.longestRoadFor(challenger, 1))

        // An opponent's settlement in the middle breaks the holder's road in
        // two, and the award falls to the challenger.
        val breakAt = sharedVertex(ring[2], ring[3])
        val spoke = CatanBoard.VERTEX_EDGES[breakAt].first { it != ring[2] && it != ring[3] }
        val breaker = challenger
            .copy(
                resources = hands(
                    hand(),
                    hand(Resource.LUMBER to 1, Resource.BRICK to 1, Resource.WOOL to 1, Resource.GRAIN to 1),
                ),
            )
            .withRoad(spoke, 1)
        val broken = CatanRules.applyMove(breaker, 1, BuildSettlement(breakAt))
        assertEquals("the broken road loses the award", 1, broken.longestRoadOwner)
        assertEquals(3, CatanRules.longestRoadFor(broken, 0))
        assertEquals(5, CatanRules.longestRoadFor(broken, 1))
        assertEquals(6, CatanRules.publicVictoryPoints(broken)[1])
        assertEquals(0, CatanRules.publicVictoryPoints(broken)[0])
    }

    // -- Winning -------------------------------------------------------------

    @Test
    fun `a tenth point on the builder's own move wins`() {
        val homes = scattered(7)
        var state = craft()
            .withBuilding(homes[0], BuildingType.CITY, 0)
            .withBuilding(homes[1], BuildingType.CITY, 0)
        homes.drop(2).forEach { state = state.withBuilding(it, BuildingType.SETTLEMENT, 0) }
        state = state.copy(resources = hands(hand(Resource.GRAIN to 2, Resource.ORE to 3)))

        val won = CatanRules.applyMove(state, 0, BuildCity(homes[2]))
        assertEquals(CatanPhase.GAME_OVER, won.phase)
        assertEquals(0, won.winner)
        assertTrue(won.log.any { it.contains("Seat 0 reveals 10 victory points and wins") })
    }

    @Test
    fun `hidden victory-point cards count and are revealed by winning`() {
        val homes = scattered(7)
        var state = craft()
            .withBuilding(homes[0], BuildingType.CITY, 0)
            .withBuilding(homes[1], BuildingType.CITY, 0)
        homes.drop(2).forEach { state = state.withBuilding(it, BuildingType.SETTLEMENT, 0) }
        state = state.copy(
            devHands = listOf(listOf(DevCard(96, DevCardType.VICTORY_POINT, 0)), emptyList(), emptyList()),
            devHandCounts = listOf(1, 0, 0),
        )

        // Nine points stand in public, the tenth hides in hand: ending the
        // turn wins before the turn passes.
        val won = CatanRules.applyMove(state, 0, EndTurn)
        assertEquals(CatanPhase.GAME_OVER, won.phase)
        assertEquals(0, won.winner)
        assertTrue(won.log.any { it.contains("Seat 0 reveals 10 victory points and wins") })
    }

    @Test
    fun `a seat already at the target wins when its own turn arrives`() {
        val homes = scattered(5)
        // Seat 2 ends its turn, so seat 0 is next in the three-seat rotation.
        var state = craft(turn = 2)
        homes.forEach { state = state.withBuilding(it, BuildingType.CITY, 0) }

        val won = CatanRules.applyMove(state, 2, EndTurn)
        assertEquals(CatanPhase.GAME_OVER, won.phase)
        assertEquals(0, won.winner)
        assertTrue("seat 0 never had to roll", won.log.none { it.startsWith("Seat 0 rolls") })
    }

    // -- Redaction and wire format -------------------------------------------

    @Test
    fun `a seat view hides the deck and other hands but not the counts`() {
        val state = craft().copy(
            devDeck = listOf(
                DevCard(1, DevCardType.KNIGHT),
                DevCard(2, DevCardType.VICTORY_POINT),
            ),
            devHands = listOf(
                listOf(DevCard(3, DevCardType.KNIGHT, 1)),
                listOf(DevCard(4, DevCardType.MONOPOLY, 1)),
                listOf(DevCard(5, DevCardType.YEAR_OF_PLENTY, 1)),
            ),
            devHandCounts = listOf(1, 1, 1),
        )
        val view = CatanRules.viewFor(state, seat = 1)
        assertTrue("the deck order is hidden", view.devDeck.isEmpty())
        assertEquals(state.devHands[1], view.devHands[1])
        assertTrue(view.devHands.filterIndexed { i, _ -> i != 1 }.all { it.isEmpty() })
        assertEquals(state.devHandCounts, view.devHandCounts)
        // Public information travels whole.
        assertEquals(state.resources, view.resources)
        assertEquals(state.buildings, view.buildings)
        assertEquals(state.log, view.log)
    }

    @Test
    fun `state and every move survive a wire round trip`() {
        val homes = scattered(3)
        val state = craft(
            options = CatanOptions(playerCount = 4),
            seed = 99L,
        )
            .withBuilding(homes[0], BuildingType.CITY, 2)
            .withRoad(CatanBoard.VERTEX_EDGES[homes[1]][0], 3)
            .copy(
                resources = hands(
                    hand(Resource.LUMBER to 2),
                    hand(Resource.BRICK to 1),
                    hand(Resource.WOOL to 1, Resource.GRAIN to 1),
                    hand(Resource.ORE to 4),
                    players = 4,
                ),
                pendingTrade = TradeOffer(
                    by = 0, to = 1,
                    give = listOf(Resource.LUMBER),
                    get = listOf(Resource.BRICK, Resource.WOOL),
                ),
            )
        assertEquals(state, CatanRules.decodeState(CatanRules.encodeState(state)))

        val moves = listOf<CatanMove>(
            SetupPlace(3, 5),
            RollDice(),
            RollDice(listOf(3, 4)),
            Discard(listOf(Resource.LUMBER, Resource.LUMBER, Resource.BRICK)),
            MoveRobber(HexCoord(1, -1), 2),
            MoveRobber(HexCoord(-2, 0)),
            BuildRoad(11),
            BuildSettlement(13),
            BuildCity(13),
            BuyDevCard,
            PlayKnight(21),
            PlayRoadBuilding(22),
            PlayMonopoly(23, Resource.ORE),
            PlayYearOfPlenty(24, listOf(Resource.GRAIN, Resource.GRAIN)),
            OfferTrade(1, listOf(Resource.LUMBER, Resource.LUMBER), listOf(Resource.ORE)),
            AcceptTrade,
            DeclineTrade,
            OfferTrade(null, listOf(Resource.LUMBER), listOf(Resource.ORE)),
            CounterTrade(listOf(Resource.WOOL), listOf(Resource.GRAIN, Resource.GRAIN)),
            AcceptCounter(2),
            DismissCounters,
            MaritimeTrade(Resource.WOOL, Resource.GRAIN),
            EndTurn,
            EndFreeRoads,
        )
        moves.forEach { assertEquals(it, CatanRules.decodeMove(CatanRules.encodeMove(it))) }
    }

    @Test
    fun `summary reports the standing points until somebody wins`() {
        val state = craft()
        assertTrue(CatanRules.summary(state).contains("S0 0"))
        val homes = scattered(5)
        // Seat 2 ends, seat 0 is next and wins on arrival.
        var won = craft(turn = 2)
        homes.forEach { won = won.withBuilding(it, BuildingType.CITY, 0) }
        won = CatanRules.applyMove(won, 2, EndTurn)
        assertEquals("Seat 0 wins", CatanRules.summary(won))
    }

    // -- Helpers -------------------------------------------------------------

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
            throw AssertionError("expected the rules to reject that")
        } catch (expected: IllegalArgumentException) {
            // Rejected, which is the point.
        }
    }
}
