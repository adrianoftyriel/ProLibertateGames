package org.prolibertate.games.game.starfarers

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarfarersRulesTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun config(
        playerCount: Int = 3,
        pointsToWin: Int = 15,
        variableBoard: Boolean = true,
        seed: Long = 42L,
    ): TableConfig {
        val options = StarfarersOptions(playerCount, pointsToWin, variableBoard)
        val seats = List(playerCount) { i ->
            PlayerSlot(i, "P${i + 1}", PlayerKind.HUMAN_LOCAL, i)
        }
        return TableConfig("starfarers", seats, json.encodeToString(options), seed)
    }

    @Test
    fun initialStateMatches2019Rules() {
        val s3 = StarfarersRules.initialState(config(playerCount = 3))
        assertEquals(3, s3.players.size)
        assertEquals("3p must block the 4th dummy home system", 3, s3.dummySites.size)
        assertEquals(2, s3.options.maxColoniesPerSystem)
        for (seat in 0 until 3) {
            assertEquals("Every player starts at 4 VP", 4, s3.victoryPoints(seat))
            assertEquals(2, s3.players[seat].colonies.size)
            assertEquals(1, s3.players[seat].spaceports.size)
            assertEquals(1, s3.shipsOf(seat).size)
            assertEquals(ShipKind.COLONY, s3.shipsOf(seat).first().kind)
        }
        assertEquals(60, s3.supply.values.sum())
        assertEquals(40, s3.reserveDeck.size)
        assertEquals(100, s3.supply.values.sum() + s3.reserveDeck.size)
        assertEquals(32, s3.encounterDeck.size)
        assertEquals(5, s3.reserveDiscs.size)
        assertEquals(20, s3.friendshipDecks.values.sumOf { it.size })
        val deepPlanets = s3.board.planets.filter { s3.board.systems[it.systemId].kind == SystemKind.DEEP_SPACE }
        assertEquals(3, deepPlanets.count { it.hiddenTrigger == PlanetTokenKind.PIRATE_BASE })
        assertEquals(2, deepPlanets.count { it.hiddenTrigger == PlanetTokenKind.ICE_PLANET })

        val s4 = StarfarersRules.initialState(config(playerCount = 4, variableBoard = false))
        assertEquals(4, s4.players.size)
        assertTrue("4p has no dummy sites", s4.dummySites.isEmpty())
        assertEquals(3, s4.options.maxColoniesPerSystem)
    }

    @Test
    fun galaxyGraphIsFullyConnectedAndAllTargetsReachable() {
        for (variable in listOf(false, true)) {
            for (seed in listOf(1L, 7L, 99L)) {
                val gen = StarfarersBoard.generate(seed, variable)
                val board = gen.board
                val allNodes = board.nodes.indices.toSet()
                for (seat in 0 until 4) {
                    val start = gen.homeStartingSpaceports[seat]
                    val dists = board.bfsDistances(start)
                    assertEquals("All nodes must be reachable from seat $seat (var=$variable, seed=$seed)", allNodes, dists.keys)
                    for (outpost in board.outposts) {
                        assertTrue("Outpost ${outpost.civ} reachable", outpost.dockNodeId in dists)
                    }
                    for (sys in board.systems) {
                        assertTrue(sys.planetIds.all { board.planets[it].siteNodeId in dists })
                    }
                }
            }
        }
    }

    @Test
    fun suppliesFromEarthScaleWithVictoryPoints() {
        val base = StarfarersRules.initialState(config(playerCount = 3))
        assertEquals("4 VP -> 2 reserve cards", 2, base.earthSupplyCount(0))

        // Give seat 0 four extra fame medals -> 8 VP -> 1 reserve card
        val p8 = base.players[0].copy(fameMedals = 4)
        val s8 = base.copy(players = listOf(p8, base.players[1], base.players[2]))
        assertEquals(8, s8.victoryPoints(0))
        assertEquals("8 VP -> 1 reserve card", 1, s8.earthSupplyCount(0))

        // Give seat 0 six extra fame medals -> 10 VP -> 0 reserve cards
        val p10 = base.players[0].copy(fameMedals = 6)
        val s10 = base.copy(players = listOf(p10, base.players[1], base.players[2]))
        assertEquals(10, s10.victoryPoints(0))
        assertEquals("10+ VP -> 0 reserve cards", 0, s10.earthSupplyCount(0))
    }

    @Test
    fun bankTradeUsesDefaultAndMerchantRatios() {
        var s = StarfarersRules.initialState(config(playerCount = 3))
        s = s.copy(phase = SfPhase.TRADE_BUILD, turn = 0)
        // Standard resource defaults to 3:1, Trade Goods to 2:1
        assertEquals(3, s.players[0].bankTradeRatio(SfResource.FUEL))
        assertEquals(2, s.players[0].bankTradeRatio(SfResource.GOODS))

        val richP0 = s.players[0].copy(
            hand = mapOf(SfResource.FUEL to 3, SfResource.GOODS to 2),
            handCount = 5,
        )
        s = s.copy(players = listOf(richP0, s.players[1], s.players[2]))
        s = StarfarersRules.applyMove(s, 0, SfMove.BankTrade(SfResource.FUEL, SfResource.ORE))
        assertEquals(0, s.players[0].countOf(SfResource.FUEL))
        assertEquals(1, s.players[0].countOf(SfResource.ORE))

        s = StarfarersRules.applyMove(s, 0, SfMove.BankTrade(SfResource.GOODS, SfResource.CARBON))
        assertEquals(0, s.players[0].countOf(SfResource.GOODS))
        assertEquals(1, s.players[0].countOf(SfResource.CARBON))

        // Merchant Friendship Cards improve Fuel to 2:1 and Goods to 1:1
        val merchP0 = s.players[0].copy(
            friendshipCards = listOf(FriendshipCard.MERCH_FUEL, FriendshipCard.MERCH_GOODS),
            hand = mapOf(SfResource.FUEL to 2, SfResource.GOODS to 1),
            handCount = 3,
        )
        s = s.copy(players = listOf(merchP0, s.players[1], s.players[2]))
        assertEquals(2, s.players[0].bankTradeRatio(SfResource.FUEL))
        assertEquals(1, s.players[0].bankTradeRatio(SfResource.GOODS))
        s = StarfarersRules.applyMove(s, 0, SfMove.BankTrade(SfResource.GOODS, SfResource.FOOD))
        assertEquals(1, s.players[0].countOf(SfResource.FOOD))
    }

    @Test
    fun domesticTradeOfferAndAcceptSwapResources() {
        var s = StarfarersRules.initialState(config(playerCount = 3))
        val p0 = s.players[0].copy(hand = mapOf(SfResource.FUEL to 2), handCount = 2)
        val p1 = s.players[1].copy(hand = mapOf(SfResource.ORE to 2), handCount = 2)
        s = s.copy(phase = SfPhase.TRADE_BUILD, turn = 0, players = listOf(p0, p1, s.players[2]))

        val offer = SfMove.OfferTrade(
            give = mapOf(SfResource.FUEL to 1),
            want = mapOf(SfResource.ORE to 1),
            targetSeat = 1,
        )
        assertTrue(StarfarersRules.isLegalMove(s, 0, offer))
        s = StarfarersRules.applyMove(s, 0, offer)
        assertEquals(SfPhase.TRADE_PENDING, s.phase)
        assertEquals(1, StarfarersRules.currentSeat(s))

        s = StarfarersRules.applyMove(s, 1, SfMove.AcceptTrade)
        assertEquals(SfPhase.TRADE_BUILD, s.phase)
        assertEquals(1, s.players[0].countOf(SfResource.FUEL))
        assertEquals(1, s.players[0].countOf(SfResource.ORE))
        assertEquals(1, s.players[1].countOf(SfResource.FUEL))
        assertEquals(1, s.players[1].countOf(SfResource.ORE))
    }

    @Test
    fun buildCostsAndUpgradeCapsEnforced() {
        var s = StarfarersRules.initialState(config(playerCount = 3))
        val loaded = s.players[0].copy(
            hand = SfResource.entries.associateWith { 10 },
            handCount = 50,
            boosters = SF_MAX_BOOSTERS,
            cannons = SF_MAX_CANNONS - 1,
            freightPods = SF_MAX_FREIGHT_PODS,
        )
        s = s.copy(phase = SfPhase.TRADE_BUILD, turn = 0, players = listOf(loaded, s.players[1], s.players[2]))
        val legal = StarfarersRules.legalMoves(s, 0)
        assertFalse("Booster capped at 6", SfMove.BuildUpgrade(UpgradeKind.BOOSTER) in legal)
        assertFalse("Freight pod capped at 5", SfMove.BuildUpgrade(UpgradeKind.FREIGHT_POD) in legal)
        assertTrue("Cannon under cap 6 allowed", SfMove.BuildUpgrade(UpgradeKind.CANNON) in legal)

        s = StarfarersRules.applyMove(s, 0, SfMove.BuildUpgrade(UpgradeKind.CANNON))
        assertEquals(SF_MAX_CANNONS, s.players[0].cannons)
        assertEquals(SF_BOX_CANNONS - 1, s.boxCannonsLeft)
    }

    @Test
    fun outpostDockingRequiresFreightPodsAndTransfersMarkerOnlyOnStrictlyMore() {
        var s = StarfarersRules.initialState(config(playerCount = 3))
        val dockNode = s.board.outpost(AlienCiv.MERCHANTS).dockNodeId
        // Put Seat 0 trade ship at dock with 0 freight pods -> cannot dock
        val ship0 = SfShip(99, 0, ShipKind.TRADE, dockNode, mpLeft = 0)
        s = s.copy(phase = SfPhase.FLIGHT, turn = 0, ships = listOf(ship0))
        assertFalse(SfMove.LandTradeShip(99, AlienCiv.MERCHANTS) in StarfarersRules.legalMoves(s, 0))

        // Give Seat 0 1 freight pod -> can dock as 1st station
        val p0 = s.players[0].copy(freightPods = 1)
        s = s.copy(players = listOf(p0, s.players[1], s.players[2]))
        s = StarfarersRules.applyMove(s, 0, SfMove.LandTradeShip(99, AlienCiv.MERCHANTS))
        assertEquals("First station claims 2 VP marker", 0, s.friendshipMarkers[AlienCiv.MERCHANTS])
        assertEquals(1, s.players[0].friendshipCards.size)
        assertEquals(6, s.victoryPoints(0))

        // Put Seat 1 trade ship at dock with 1 freight pod -> cannot dock (need > 1 existing!)
        val ship1 = SfShip(100, 1, ShipKind.TRADE, dockNode, mpLeft = 0)
        val p1Low = s.players[1].copy(freightPods = 1)
        s = s.copy(phase = SfPhase.FLIGHT, turn = 1, ships = listOf(ship1), players = listOf(s.players[0], p1Low, s.players[2]))
        assertFalse(SfMove.LandTradeShip(100, AlienCiv.MERCHANTS) in StarfarersRules.legalMoves(s, 1))

        // Give Seat 1 2 freight pods -> docks, ties 1–1, marker stays with Seat 0!
        val p1 = s.players[1].copy(freightPods = 2)
        s = s.copy(players = listOf(s.players[0], p1, s.players[2]))
        s = StarfarersRules.applyMove(s, 1, SfMove.LandTradeShip(100, AlienCiv.MERCHANTS))
        assertEquals("Tie does not steal Friendship Marker", 0, s.friendshipMarkers[AlienCiv.MERCHANTS])

        // Seat 1 docks a 2nd station (needs 3 freight pods) -> strictly more (2 > 1), steals marker!
        val ship2 = SfShip(101, 1, ShipKind.TRADE, dockNode, mpLeft = 0)
        val p1Up = s.players[1].copy(freightPods = 3)
        s = s.copy(phase = SfPhase.FLIGHT, turn = 1, ships = listOf(ship2), players = listOf(s.players[0], p1Up, s.players[2]))
        s = StarfarersRules.applyMove(s, 1, SfMove.LandTradeShip(101, AlienCiv.MERCHANTS))
        assertEquals("Strictly more stations steals marker", 1, s.friendshipMarkers[AlienCiv.MERCHANTS])
        assertEquals(4, s.victoryPoints(0))
        assertEquals(6, s.victoryPoints(1))
    }

    @Test
    fun clearingIcePlanetAndPirateBaseAwardsPermanentFameMedal() {
        var s = StarfarersRules.initialState(config(playerCount = 3))
        val icePlanet = s.board.planets.first { it.hiddenTrigger == PlanetTokenKind.ICE_PLANET }
        val piratePlanet = s.board.planets.first { it.hiddenTrigger == PlanetTokenKind.PIRATE_BASE }

        // Reveal both planets
        val revealedPlanets = s.board.planets.map {
            when (it.id) {
                icePlanet.id -> it.copy(faceDown = false, tokenKind = PlanetTokenKind.ICE_PLANET)
                piratePlanet.id -> it.copy(faceDown = false, tokenKind = PlanetTokenKind.PIRATE_BASE)
                else -> it
            }
        }
        val p0 = s.players[0].copy(freightPods = 5, cannons = 6)
        val shipIce = SfShip(50, 0, ShipKind.COLONY, icePlanet.siteNodeId, mpLeft = 1)
        s = s.copy(
            phase = SfPhase.FLIGHT,
            turn = 0,
            board = s.board.copy(planets = revealedPlanets),
            players = listOf(p0, s.players[1], s.players[2]),
            ships = listOf(shipIce),
        )
        // Cannot land colony on uncleared Ice Planet
        assertFalse(SfMove.LandColonyShip(50, icePlanet.siteNodeId) in StarfarersRules.legalMoves(s, 0))
        // Clear Ice Planet -> +1 VP Fame Medal + reserve disc placed
        s = StarfarersRules.applyMove(s, 0, SfMove.ResolveHazard(50, icePlanet.id))
        assertEquals(1, s.players[0].fameMedals)
        assertEquals(PlanetTokenKind.CLEARED_NUMBER, s.board.planets[icePlanet.id].tokenKind)
        assertTrue(s.board.planets[icePlanet.id].number in 2..12)

        // Move ship to Pirate Base and defeat it with 6 cannons
        val shipPir = SfShip(51, 0, ShipKind.COLONY, piratePlanet.siteNodeId, mpLeft = 1)
        s = s.copy(ships = listOf(shipPir))
        s = StarfarersRules.applyMove(s, 0, SfMove.ResolveHazard(51, piratePlanet.id))
        assertEquals(2, s.players[0].fameMedals)
        assertEquals(PlanetTokenKind.CLEARED_NUMBER, s.board.planets[piratePlanet.id].tokenKind)
        assertEquals(3, s.reserveDiscs.size)
    }

    @Test
    fun coloniesSitBetweenTwoDistinctPlanetsAndNeverOnTopOfThem() {
        val board = StarfarersBoard.generate(seed = 42L, variableBoard = false).board
        val siteNodes = board.nodes.filter { it.kind == NodeKind.HOME_SITE || it.kind == NodeKind.PLANET_SITE }
        assertEquals("10 systems × 3 colony sites", 30, siteNodes.size)
        for (site in siteNodes) {
            val adj = board.planetsAdjacentToSite(site.id)
            assertEquals("Each colony site sits between exactly 2 planets", 2, adj.size)
            for (planet in adj) {
                val dx = site.x - planet.cx
                val dy = site.y - planet.cy
                val dist = kotlin.math.hypot(dx, dy)
                assertTrue("Colony site ${site.id} must be separated from planet ${planet.id} (dist=$dist)", dist > 0.035f)
            }
        }
    }

    @Test
    fun all32EncounterCardsResolveCleanlyEvenUnderEdgeConditions() {
        val base = StarfarersRules.initialState(config(playerCount = 3))
        // Edge state: empty supply, empty reserve, empty hand, no ships
        val emptyState = base.copy(
            supply = SfResource.entries.associateWith { 0 },
            reserveDeck = emptyList(),
            reserveCount = 0,
            ships = emptyList(),
            players = base.players.map { it.copy(hand = emptyMap(), handCount = 0, famePieces = 0) },
        )
        for (card in StarfarersEncounters.DECK) {
            for (choiceIdx in card.choices.indices) {
                val res = StarfarersEncounters.resolve(emptyState, 0, card.id, choiceIdx, Random(card.id * 31 + choiceIdx))
                assertTrue("Card ${card.id} choice $choiceIdx returned blank message", res.message.isNotBlank())
                assertTrue(res.state.players[0].famePieces >= 0)
            }
        }
        // Rich state too
        val richState = base.copy(
            players = base.players.map { it.copy(hand = SfResource.entries.associateWith { 3 }, handCount = 15, famePieces = 2) },
        )
        for (card in StarfarersEncounters.DECK) {
            for (choiceIdx in card.choices.indices) {
                val res = StarfarersEncounters.resolve(richState, 0, card.id, choiceIdx, Random(card.id * 97 + choiceIdx))
                assertTrue(res.message.isNotBlank())
                assertTrue(res.state.players[0].famePieces >= 0)
                assertTrue(res.state.players[0].totalHand >= 0)
            }
        }
    }

    @Test
    fun mothershipShakerMatchesExactBallDistribution() {
        var enc = 0
        var s3 = 0
        var s4 = 0
        var s5 = 0
        val trials = 2000
        val base = StarfarersRules.initialState(config(playerCount = 3)).copy(phase = SfPhase.TRADE_BUILD)
        for (i in 0 until trials) {
            val st = base.copy(seed = i.toLong() + 1000L, turn = 0)
            val after = StarfarersRules.applyMove(st, 0, SfMove.StartFlight)
            if (after.phase == SfPhase.ENCOUNTER) {
                enc++
                assertEquals("Encounter always fixes base speed to 3", 3, after.lastBaseSpeed)
            } else {
                when (after.lastBaseSpeed) {
                    3 -> s3++
                    4 -> s4++
                    5 -> s5++
                    else -> error("Unexpected base speed ${after.lastBaseSpeed}")
                }
            }
        }
        // Expected: enc ~ 40%, s3 ~ 20%, s4 ~ 20%, s5 ~ 20%
        assertTrue("Encounter count $enc should be ~800 (40%)", enc in 700..900)
        assertTrue("Speed 3 count $s3 should be ~400 (20%)", s3 in 320..480)
        assertTrue("Speed 4 count $s4 should be ~400 (20%)", s4 in 320..480)
        assertTrue("Speed 5 count $s5 should be ~400 (20%)", s5 in 320..480)
    }

    @Test
    fun viewForRedactsAllHiddenInformation() {
        val s = StarfarersRules.initialState(config(playerCount = 3))
        val p1 = s.players[1].copy(hand = mapOf(SfResource.FUEL to 3), handCount = 3)
        val withHand = s.copy(players = listOf(s.players[0], p1, s.players[2]))
        val view0 = StarfarersRules.viewFor(withHand, 0)

        assertTrue(view0.redacted)
        assertTrue(view0.reserveDeck.isEmpty())
        assertEquals(withHand.reserveDeck.size, view0.reserveCount)
        assertTrue(view0.encounterDeck.isEmpty())
        assertEquals(withHand.encounterDeck.size, view0.encounterDeckCount)
        assertTrue(view0.reserveDiscs.isEmpty())
        assertEquals(withHand.reserveDiscs.size, view0.reserveDiscCount)
        assertTrue(view0.friendshipDecks.isEmpty())
        assertEquals(withHand.friendshipDecks.mapValues { it.value.size }, view0.friendshipDeckCounts)
        assertTrue("Opponent hand must be redacted", view0.players[1].hand.isEmpty())
        assertEquals("Opponent hand count stays public", 3, view0.players[1].handCount)
        val faceDown = view0.board.planets.filter { it.faceDown }
        assertTrue(faceDown.isNotEmpty())
        assertTrue(faceDown.all { it.hiddenTrigger == PlanetTokenKind.FACE_DOWN && it.hiddenNumber == 0 && it.challengeThreshold == 0 })
    }

    @Test
    fun serializationRoundTripPreservesStateMoveAndOptions() {
        val s = StarfarersRules.initialState(config(playerCount = 4))
        val encoded = StarfarersRules.encodeState(s)
        val decoded = StarfarersRules.decodeState(encoded)
        assertEquals(s, decoded)

        val moves = listOf(
            SfMove.RollProduction,
            SfMove.BankTrade(SfResource.FUEL, SfResource.ORE),
            SfMove.OfferTrade(mapOf(SfResource.FUEL to 1), mapOf(SfResource.CARBON to 1), targetSeat = 2),
            SfMove.BuildUpgrade(UpgradeKind.FREIGHT_POD),
            SfMove.MoveShip(1, 5),
            SfMove.EndTurn,
        )
        for (m in moves) {
            assertEquals(m, StarfarersRules.decodeMove(StarfarersRules.encodeMove(m)))
        }

        // Default-safe options deserialization from empty JSON
        val defaultOpts = json.decodeFromString<StarfarersOptions>("{}")
        assertEquals(StarfarersOptions(), defaultOpts)
        assertNotNull(defaultOpts.maxColoniesPerSystem)
    }

    @Test
    fun victoryTriggersImmediatelyAtTargetPoints() {
        var s = StarfarersRules.initialState(config(playerCount = 3, pointsToWin = 15))
        // Start at 4 VP; give 10 fame medals (14 VP) + resources for a Spaceport upgrade (+1 VP -> 15 VP!)
        val almost = s.players[0].copy(
            fameMedals = 10,
            hand = mapOf(SfResource.CARBON to 3, SfResource.FOOD to 2),
            handCount = 5,
        )
        s = s.copy(phase = SfPhase.TRADE_BUILD, turn = 0, players = listOf(almost, s.players[1], s.players[2]))
        assertEquals(14, s.victoryPoints(0))
        val after = StarfarersRules.applyMove(s, 0, SfMove.BuildSpaceport(almost.colonies.first()))
        assertTrue(StarfarersRules.isFinished(after))
        assertEquals(SfPhase.GAME_OVER, after.phase)
        assertEquals(0, after.winner)
        assertEquals(15, after.victoryPoints(0))
    }
}
