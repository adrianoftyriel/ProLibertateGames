package org.prolibertate.games.ui.game.catan

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.catan.BuildCity
import org.prolibertate.games.game.catan.BuildRoad
import org.prolibertate.games.game.catan.BuildSettlement
import org.prolibertate.games.game.catan.BuildingType
import org.prolibertate.games.game.catan.CatanBoard
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.DevCard
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.Discard
import org.prolibertate.games.game.catan.MaritimeTrade
import org.prolibertate.games.game.catan.MoveRobber
import org.prolibertate.games.game.catan.PlayKnight
import org.prolibertate.games.game.catan.PlayMonopoly
import org.prolibertate.games.game.catan.PlayYearOfPlenty
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.SetupPlace
import org.prolibertate.games.ui.game.catan.CatanFixtures.hand
import org.prolibertate.games.ui.game.catan.CatanFixtures.playing
import org.prolibertate.games.ui.game.catan.CatanFixtures.start
import org.prolibertate.games.ui.game.catan.CatanFixtures.withBuilding
import org.prolibertate.games.ui.game.catan.CatanFixtures.withHand
import org.prolibertate.games.ui.game.catan.CatanFixtures.withRoad

class CatanInteractionTest {
    @get:Rule
    val strings = EnglishStringsRule()


    private val rich = hand(
        Resource.LUMBER to 5, Resource.BRICK to 5, Resource.WOOL to 5,
        Resource.GRAIN to 5, Resource.ORE to 5,
    )

    // --- Setup ---------------------------------------------------------------

    @Test
    fun `setup first offers every settlement spot, then only the roads beside the chosen one`() {
        val state = start()
        val legal = CatanRules.legalMoves(state, 0)
        val setup = legal.filterIsInstance<SetupPlace>()

        val first = CatanInteraction.targets(state, legal, null, null)
        assertEquals(setup.map { it.vertex }.toSet(), first.vertices)
        assertTrue(first.edges.isEmpty() && first.hexes.isEmpty())

        val vertex = first.vertices.first()
        val second = CatanInteraction.targets(state, legal, null, vertex)
        assertTrue(second.vertices.isEmpty())
        assertEquals(setup.filter { it.vertex == vertex }.map { it.edge }.toSet(), second.edges)
    }

    @Test
    fun `a setup placement is two taps - the settlement, then its road`() {
        val state = start()
        val legal = CatanRules.legalMoves(state, 0)
        val vertex = CatanInteraction.targets(state, legal, null, null).vertices.first()
        val edge = CatanInteraction.targets(state, legal, null, vertex).edges.first()

        assertEquals(TapOutcome.PickSetupVertex(vertex), CatanInteraction.onVertexTap(vertex, legal, null, null))
        assertEquals(TapOutcome.Submit(SetupPlace(vertex, edge)), CatanInteraction.onEdgeTap(edge, legal, null, vertex))
        // A road tapped before any settlement is chosen means nothing.
        assertEquals(TapOutcome.Ignored, CatanInteraction.onEdgeTap(edge, legal, null, null))
    }

    @Test
    fun `a road that does not touch the chosen settlement is refused`() {
        val state = start()
        val legal = CatanRules.legalMoves(state, 0)
        val vertex = CatanInteraction.targets(state, legal, null, null).vertices.first()
        val beside = CatanBoard.VERTEX_EDGES[vertex].toSet()
        val far = (0 until CatanBoard.EDGE_COUNT).first { it !in beside }
        assertEquals(TapOutcome.Ignored, CatanInteraction.onEdgeTap(far, legal, null, vertex))
    }

    // --- Building -------------------------------------------------------------

    /** Seat 0 owns a settlement at vertex 0 and a road two edges long leading away from it. */
    private fun established(): Triple<org.prolibertate.games.game.catan.CatanState, Int, Int> {
        val e1 = CatanBoard.VERTEX_EDGES[0][0]
        val w = CatanBoard.otherEnd(e1, 0)
        val e2 = CatanBoard.VERTEX_EDGES[w].first { it != e1 }
        val x = CatanBoard.otherEnd(e2, w)
        val state = playing {
            withHand(0, rich).withBuilding(0, BuildingType.SETTLEMENT, 0).withRoad(e1, 0).withRoad(e2, 0)
        }
        return Triple(state, x, e2)
    }

    @Test
    fun `nothing on the board is tappable until a build mode is chosen`() {
        val (state, _, _) = established()
        val legal = CatanRules.legalMoves(state, 0)
        assertTrue(CatanInteraction.targets(state, legal, null, null).isEmpty)
    }

    @Test
    fun `build modes target exactly what the engine allows`() {
        val (state, x, _) = established()
        val legal = CatanRules.legalMoves(state, 0)

        assertEquals(
            legal.filterIsInstance<BuildRoad>().map { it.edge }.toSet(),
            CatanInteraction.targets(state, legal, BuildKind.ROAD, null).edges,
        )
        assertTrue(x in CatanInteraction.targets(state, legal, BuildKind.SETTLEMENT, null).vertices)
        assertEquals(setOf(0), CatanInteraction.targets(state, legal, BuildKind.CITY, null).vertices)
        assertEquals(setOf(BuildKind.ROAD, BuildKind.SETTLEMENT, BuildKind.CITY), CatanInteraction.canBuild(legal))
    }

    @Test
    fun `tapping a spot lists every build the engine allows there`() {
        val (state, x, _) = established()
        val legal = CatanRules.legalMoves(state, 0)
        val road = legal.filterIsInstance<BuildRoad>().first().edge

        val spots = CatanInteraction.menuSpots(legal)
        assertTrue(0 in spots.vertices && x in spots.vertices && road in spots.edges)

        assertEquals(
            listOf(CatanText.CITY),
            CatanInteraction.spotOptions(legal, CatanInteraction.Spot(vertex = 0)).map { it.label },
        )
        assertEquals(
            listOf(BuildSettlement(x)),
            CatanInteraction.spotOptions(legal, CatanInteraction.Spot(vertex = x)).map { it.move },
        )
        assertEquals(
            listOf(BuildRoad(road)),
            CatanInteraction.spotOptions(legal, CatanInteraction.Spot(edge = road)).map { it.move },
        )
    }

    @Test
    fun `there is no context menu outside free play`() {
        val setup = CatanRules.legalMoves(start(), 0)
        assertEquals(CatanInteraction.MenuSpots(), CatanInteraction.menuSpots(setup))
        assertTrue(CatanInteraction.spotOptions(setup, CatanInteraction.Spot(vertex = 0)).isEmpty())
        assertEquals(CatanInteraction.MenuSpots(), CatanInteraction.menuSpots(emptyList()))
    }

    @Test
    fun `a tap builds only when the matching mode is armed and the spot is legal`() {
        val (state, x, _) = established()
        val legal = CatanRules.legalMoves(state, 0)
        val road = legal.filterIsInstance<BuildRoad>().first().edge

        assertEquals(TapOutcome.Submit(BuildSettlement(x)), CatanInteraction.onVertexTap(x, legal, BuildKind.SETTLEMENT, null))
        assertEquals(TapOutcome.Submit(BuildCity(0)), CatanInteraction.onVertexTap(0, legal, BuildKind.CITY, null))
        assertEquals(TapOutcome.Submit(BuildRoad(road)), CatanInteraction.onEdgeTap(road, legal, BuildKind.ROAD, null))

        // No mode armed: nothing happens.
        assertEquals(TapOutcome.Ignored, CatanInteraction.onVertexTap(x, legal, null, null))
        assertEquals(TapOutcome.Ignored, CatanInteraction.onEdgeTap(road, legal, null, null))
        // A settlement on an occupied crossing is not offered.
        assertEquals(TapOutcome.Ignored, CatanInteraction.onVertexTap(0, legal, BuildKind.SETTLEMENT, null))
        // The wrong mode for the spot.
        assertEquals(TapOutcome.Ignored, CatanInteraction.onVertexTap(x, legal, BuildKind.CITY, null))
    }

    @Test
    fun `without the cards, nothing can be built`() {
        val (state, _, _) = established()
        val broke = state.withHand(0, hand())
        val legal = CatanRules.legalMoves(broke, 0)
        assertTrue(CatanInteraction.canBuild(legal).isEmpty())
        assertFalse(CatanInteraction.canBuyDevCard(legal))
        assertTrue(CatanInteraction.canEndTurn(legal))
    }

    @Test
    fun `free roads from a road building card need no build mode`() {
        val (state, _, _) = established()
        val free = state.copy(phase = CatanPhase.FREE_ROADS, pendingFreeRoads = 2)
        val legal = CatanRules.legalMoves(free, 0)
        val targets = CatanInteraction.targets(free, legal, null, null)
        assertTrue(targets.edges.isNotEmpty())
        val edge = targets.edges.first()
        assertEquals(TapOutcome.Submit(BuildRoad(edge)), CatanInteraction.onEdgeTap(edge, legal, null, null))
        assertTrue(CatanInteraction.canEndFreeRoads(legal))
    }

    // --- The robber ---------------------------------------------------------------

    @Test
    fun `the robber may go to any hex but the one it is on`() {
        val state = playing { copy(phase = CatanPhase.ROBBER) }
        val legal = CatanRules.legalMoves(state, 0)
        val targets = CatanInteraction.targets(state, legal, null, null)
        assertEquals((0 until CatanBoard.HEX_COUNT).filter { it != state.robber }.toSet(), targets.hexes)

        val hex = targets.hexes.first()
        // Nobody has built anything, so there is nobody to rob: the move goes straight through.
        assertEquals(
            TapOutcome.Submit(MoveRobber(CatanBoard.HEXES[hex], null)),
            CatanInteraction.onHexTap(hex, legal),
        )
        assertEquals(TapOutcome.Ignored, CatanInteraction.onHexTap(state.robber, legal))
    }

    @Test
    fun `a hex with two possible victims asks which`() {
        val base = playing { copy(phase = CatanPhase.ROBBER) }
        val hex = (0 until CatanBoard.HEX_COUNT).first { it != base.robber }
        val corners = CatanBoard.HEX_CORNERS[hex]
        val state = base
            .withBuilding(corners[0], BuildingType.SETTLEMENT, 1)
            .withBuilding(corners[3], BuildingType.SETTLEMENT, 2)
            .withHand(1, hand(Resource.ORE to 1))
            .withHand(2, hand(Resource.GRAIN to 1))
        val legal = CatanRules.legalMoves(state, 0)

        val outcome = CatanInteraction.onHexTap(hex, legal)
        assertTrue(outcome is TapOutcome.PickRobberVictim)
        outcome as TapOutcome.PickRobberVictim
        assertEquals(CatanBoard.HEXES[hex], outcome.hex)
        assertEquals(setOf(1, 2), outcome.victims.toSet())
    }

    // --- Discarding -----------------------------------------------------------------

    @Test
    fun `a seven costs half the hand, rounded down`() {
        assertEquals(4, CatanInteraction.discardQuota(9))
        assertEquals(4, CatanInteraction.discardQuota(8))
        assertEquals(3, CatanInteraction.discardQuota(7))
    }

    @Test
    fun `a discard is found only when it names exactly an allowed set of cards`() {
        val state = playing {
            copy(phase = CatanPhase.DISCARDING, discardSeat = 0)
                .withHand(0, hand(Resource.LUMBER to 3, Resource.BRICK to 3, Resource.WOOL to 3))
        }
        val legal = CatanRules.legalMoves(state, 0)
        assertTrue(legal.all { it is Discard })

        val good = listOf(Resource.LUMBER, Resource.LUMBER, Resource.BRICK, Resource.WOOL)
        assertNotNull(CatanInteraction.discardMove(legal, good))
        // Order does not matter.
        assertNotNull(CatanInteraction.discardMove(legal, good.reversed()))
        // Too few, and more than are held.
        assertNull(CatanInteraction.discardMove(legal, good.take(3)))
        assertNull(CatanInteraction.discardMove(legal, List(4) { Resource.LUMBER }))
    }

    // --- Trading ---------------------------------------------------------------------

    @Test
    fun `bank trades list what can be given and what it can buy`() {
        val state = playing { withHand(0, hand(Resource.GRAIN to 4)) }
        val legal = CatanRules.legalMoves(state, 0)
        assertTrue(legal.any { it is MaritimeTrade })

        val trades = CatanInteraction.bankTrades(legal)
        assertEquals(setOf(Resource.GRAIN), trades.keys)
        assertEquals(Resource.entries.filter { it != Resource.GRAIN }, trades.getValue(Resource.GRAIN))
        assertEquals(4, CatanInteraction.bankRatio(state, 0, Resource.GRAIN))
    }

    @Test
    fun `an offer is allowed only to another player, for something different, from cards held`() {
        val state = playing { withHand(0, hand(Resource.LUMBER to 2)) }
        val lumber = listOf(Resource.LUMBER)
        val grain = listOf(Resource.GRAIN)

        assertTrue(CatanInteraction.offerAllowed(state, 0, 1, lumber, grain))
        assertFalse("to oneself", CatanInteraction.offerAllowed(state, 0, 0, lumber, grain))
        assertFalse("nothing offered", CatanInteraction.offerAllowed(state, 0, 1, emptyList(), grain))
        assertFalse("nothing asked", CatanInteraction.offerAllowed(state, 0, 1, lumber, emptyList()))
        assertFalse("like for like", CatanInteraction.offerAllowed(state, 0, 1, lumber, lumber))
        assertFalse("more than held", CatanInteraction.offerAllowed(state, 0, 1, List(3) { Resource.LUMBER }, grain))
        assertFalse("not their turn", CatanInteraction.offerAllowed(state, 1, 0, lumber, grain))
    }

    // --- Development cards -------------------------------------------------------------

    @Test
    fun `a development card is playable unless it was bought this turn or is a victory point`() {
        val state = playing {
            copy(
                devHands = listOf(
                    listOf(
                        DevCard(1, DevCardType.KNIGHT, boughtTurn = 0),
                        DevCard(2, DevCardType.VICTORY_POINT, boughtTurn = 0),
                        DevCard(3, DevCardType.KNIGHT, boughtTurn = 1),
                    ),
                    emptyList(),
                    emptyList(),
                ),
            )
        }
        val legal = CatanRules.legalMoves(state, 0)
        val hand = CatanInteraction.devHand(state, 0, legal)

        // Sorted by type then id: the two knights, then the victory point.
        assertEquals(listOf(1, 3, 2), hand.map { it.card.id })
        assertEquals(listOf(true, false, false), hand.map { it.playable })
        assertEquals(listOf<Any>(PlayKnight(1)), hand.first().plays)
    }

    @Test
    fun `monopoly offers one play per resource`() {
        val plays = Resource.entries.map { PlayMonopoly(9, it) }
        val choices = CatanInteraction.monopolyChoices(plays)
        assertEquals(Resource.entries.toSet(), choices.keys)
        assertEquals(PlayMonopoly(9, Resource.ORE), choices.getValue(Resource.ORE))
    }

    @Test
    fun `year of plenty narrows to the cards that still complete a take`() {
        val plays = listOf(
            PlayYearOfPlenty(4, listOf(Resource.LUMBER, Resource.BRICK)),
            PlayYearOfPlenty(4, listOf(Resource.LUMBER, Resource.LUMBER)),
            PlayYearOfPlenty(4, listOf(Resource.ORE)),
        )
        assertEquals(
            setOf(Resource.LUMBER, Resource.BRICK, Resource.ORE),
            CatanInteraction.plentyAvailable(plays, emptyList()),
        )
        assertEquals(
            setOf(Resource.LUMBER, Resource.BRICK),
            CatanInteraction.plentyAvailable(plays, listOf(Resource.LUMBER)),
        )
        assertEquals(setOf(Resource.LUMBER), CatanInteraction.plentyAvailable(plays, listOf(Resource.BRICK)))
        assertTrue(CatanInteraction.plentyAvailable(plays, listOf(Resource.LUMBER, Resource.LUMBER)).isEmpty())

        assertEquals(plays[0], CatanInteraction.plentyMove(plays, listOf(Resource.BRICK, Resource.LUMBER)))
        assertEquals(plays[2], CatanInteraction.plentyMove(plays, listOf(Resource.ORE)))
        assertNull(CatanInteraction.plentyMove(plays, listOf(Resource.GRAIN)))
    }

    // --- Trade replies ------------------------------------------------------------------

    @Test
    fun `the addressee of an offer is given accept and decline`() {
        val base = playing {
            withHand(0, hand(Resource.LUMBER to 1)).withHand(1, hand(Resource.GRAIN to 1))
        }
        val offer = org.prolibertate.games.game.catan.TradeOffer(
            by = 0, to = 1, give = listOf(Resource.LUMBER), get = listOf(Resource.GRAIN),
        )
        val pending = base.copy(phase = CatanPhase.TRADE_PENDING, pendingTrade = offer)
        val legal = CatanRules.legalMoves(pending, 1)
        assertEquals(true to true, CatanInteraction.tradeResponses(legal))

        // If the addressee no longer holds what was asked, only decline remains.
        val short = pending.withHand(1, hand())
        assertEquals(false to true, CatanInteraction.tradeResponses(CatanRules.legalMoves(short, 1)))
    }

    // --- Rolled-hex highlight --------------------------------------------------

    @Test
    fun `rolled hexes are those carrying the number, minus the robber's`() {
        val base = playing(turn = 0)
        val number = base.numbers.first { it != 0 && it != 7 }
        val state = base.copy(lastDice = if (number <= 7) listOf(number - 1, 1) else listOf(6, number - 6))
        val all = (0 until CatanBoard.HEX_COUNT).filter { state.numbers[it] == number }
        assertTrue(all.isNotEmpty())
        assertEquals(all.filter { it != state.robber }.toSet(), CatanInteraction.rolledHexes(state))
        val blocked = state.copy(robber = all.first())
        assertFalse(all.first() in CatanInteraction.rolledHexes(blocked))
    }

    @Test
    fun `nothing is highlighted before this turn's roll, on a seven, or in setup`() {
        val rolled = playing(turn = 0).copy(lastDice = listOf(3, 3))
        assertTrue(CatanInteraction.rolledHexes(rolled.copy(phase = CatanPhase.AWAIT_ROLL)).isEmpty())
        assertTrue(CatanInteraction.rolledHexes(rolled.copy(lastDice = listOf(3, 4))).isEmpty())
        assertTrue(CatanInteraction.rolledHexes(rolled.copy(phase = CatanPhase.SETUP_FIRST)).isEmpty())
        assertTrue(CatanInteraction.rolledHexes(rolled.copy(lastDice = emptyList())).isEmpty())
    }
}
