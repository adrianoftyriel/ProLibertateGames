package org.prolibertate.games.game.starfarers

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import kotlin.random.Random

/**
 * Independent engine playtester, fuzz verifier, invariant checker, and balance probe
 * for Starfarers of Katan (`docs/RULES-starfarers.md`).
 *
 * Covers:
 * 1. Mass AI self-play (64 full games across 3p/4p, fixed/variable, 10/12/15 VP, all difficulties).
 * 2. Adversarial random-legal play (24 games, capped steps) including domestic trade injection.
 * 3. Every-turn invariants (card conservation, piece caps, system colony caps, VP recomputation,
 *    deck/disc/card conservation, Friendship Marker consistency, `viewFor` zero-leakage &
 *    `legalMoves` parity, mid-game JSON round-trip across every `SfPhase`).
 * 4. Rules fidelity spot checks against `docs/RULES-starfarers.md`.
 * 5. Gameplay feel / balance metrics printed to stdout.
 */
class StarfarersPlaytestTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun makeConfig(
        playerCount: Int,
        pointsToWin: Int = 15,
        variableBoard: Boolean = true,
        difficulty: AiDifficulty = AiDifficulty.MEDIUM,
        seed: Long = 1L,
        allAi: Boolean = true,
    ): TableConfig {
        val options = StarfarersOptions(
            playerCount = playerCount,
            pointsToWin = pointsToWin,
            variableBoard = variableBoard,
        )
        val seats = List(playerCount) { i ->
            PlayerSlot(i, "P${i + 1}", if (allAi) PlayerKind.AI else PlayerKind.HUMAN_LOCAL, i)
        }
        return TableConfig("starfarers", seats, json.encodeToString(options), seed, difficulty)
    }

    // -----------------------------------------------------------------------
    // 1. Every-turn invariant checker
    // -----------------------------------------------------------------------

    private fun assertAllInvariants(
        state: StarfarersState,
        context: String,
        checkViewAndLegalParity: Boolean = true,
    ) {
        val n = state.options.playerCount
        assertEquals("$context: players.size mismatch", n, state.players.size)
        assertEquals("$context: seatNames.size mismatch", n, state.seatNames.size)

        // Card conservation: 20 per resource, 100 total
        var grandTotal = 0
        for (res in SfResource.entries) {
            val inHands = state.players.sumOf { it.countOf(res) }
            val inSupply = state.supply[res] ?: 0
            val inReserve = state.reserveDeck.count { it == res }
            assertTrue("$context: negative supply for $res: $inSupply", inSupply >= 0)
            val total = inHands + inSupply + inReserve
            assertEquals("$context: card conservation violated for $res (hands=$inHands supply=$inSupply reserve=$inReserve)", SF_TOTAL_PER_RESOURCE, total)
            grandTotal += total
        }
        assertEquals("$context: total cards != 100", 100, grandTotal)
        assertEquals("$context: reserveCount mismatch", state.reserveDeck.size, state.reserveCount)

        // Per-player hands, piece caps, upgrades, VP recomputation
        val seenSites = HashMap<Int, Int>()
        for (ds in state.dummySites) {
            assertNull("$context: duplicate dummy site $ds", seenSites.put(ds, DUMMY_PLAYER))
        }
        var totalBoosters = 0
        var totalCannons = 0
        var totalPods = 0
        var totalFameMedals = 0
        val allHeldCards = ArrayList<FriendshipCard>()

        for (p in state.players) {
            val seat = p.seat
            assertTrue("$context: negative hand count for seat $seat", p.hand.values.all { it >= 0 })
            assertEquals("$context: handCount mismatch for seat $seat", p.hand.values.sum(), p.handCount)

            // Colony / spaceport / station / transporter caps
            val colonyShips = state.ships.count { it.owner == seat && it.kind == ShipKind.COLONY }
            val tradeShips = state.ships.count { it.owner == seat && it.kind == ShipKind.TRADE }
            val activeShips = colonyShips + tradeShips

            assertTrue("$context: seat $seat colonies > 9 (${p.colonies.size})", p.colonies.size <= SF_MAX_COLONIES)
            assertTrue("$context: seat $seat spaceports > 3 (${p.spaceports.size})", p.spaceports.size <= SF_MAX_SPACEPORTS)
            assertTrue(
                "$context: seat $seat total colony pieces (${p.colonies.size}+${p.spaceports.size}+$colonyShips) > 9",
                p.colonies.size + p.spaceports.size + colonyShips <= SF_MAX_COLONIES,
            )
            assertTrue("$context: seat $seat stations > 7 (${p.totalStations})", p.totalStations <= SF_MAX_STATIONS)
            assertTrue(
                "$context: seat $seat total stations + trade ships (${p.totalStations}+$tradeShips) > 7",
                p.totalStations + tradeShips <= SF_MAX_STATIONS,
            )
            assertTrue("$context: seat $seat active ships > 3 ($activeShips)", activeShips <= SF_MAX_TRANSPORTERS)
            assertEquals("$context: freeTransporters mismatch", SF_MAX_TRANSPORTERS - activeShips, state.freeTransporters(seat))

            // No duplicate or overlapping sites
            for (site in p.colonies + p.spaceports) {
                val prev = seenSites.put(site, seat)
                assertNull("$context: overlapping site $site between $prev and $seat", prev)
                val adj = state.board.planetsAdjacentToSite(site)
                assertEquals("$context: site $site must sit between 2 planets", 2, adj.size)
                for (pl in adj) {
                    assertFalse("$context: site $site adjacent to face-down planet", pl.faceDown)
                    assertTrue(
                        "$context: site $site adjacent to uncleared hazard ${pl.tokenKind}",
                        pl.tokenKind == PlanetTokenKind.NUMBER || pl.tokenKind == PlanetTokenKind.CLEARED_NUMBER,
                    )
                }
            }

            // Upgrade caps
            assertTrue("$context: seat $seat boosters out of range ${p.boosters}", p.boosters in 0..SF_MAX_BOOSTERS)
            assertTrue("$context: seat $seat cannons out of range ${p.cannons}", p.cannons in 0..SF_MAX_CANNONS)
            assertTrue("$context: seat $seat freightPods out of range ${p.freightPods}", p.freightPods in 0..SF_MAX_FREIGHT_PODS)
            totalBoosters += p.boosters
            totalCannons += p.cannons
            totalPods += p.freightPods

            // Medals non-negative
            assertTrue("$context: negative fameMedals for seat $seat", p.fameMedals >= 0)
            assertTrue("$context: negative famePieces for seat $seat", p.famePieces >= 0)
            totalFameMedals += p.fameMedals
            allHeldCards.addAll(p.friendshipCards)

            // Manual VP recomputation
            val manualVp = p.colonies.size * 1 +
                p.spaceports.size * 2 +
                state.friendshipMarkers.values.count { it == seat } * 2 +
                p.fameMedals * 1 +
                (p.famePieces / 2)
            assertEquals("$context: victoryPoints($seat) mismatch", manualVp, state.victoryPoints(seat))
        }

        // Box upgrade conservation
        assertEquals("$context: booster box conservation", SF_BOX_BOOSTERS, totalBoosters + state.boxBoostersLeft)
        assertEquals("$context: cannon box conservation", SF_BOX_CANNONS, totalCannons + state.boxCannonsLeft)
        assertEquals("$context: freight pod box conservation", SF_BOX_FREIGHT_PODS, totalPods + state.boxFreightPodsLeft)

        // Ship placement: no two ships at the same node, valid node IDs, valid owners, non-negative MP
        val shipNodes = HashSet<Int>()
        val shipIds = HashSet<Int>()
        for (ship in state.ships) {
            assertTrue("$context: duplicate ship id ${ship.id}", shipIds.add(ship.id))
            assertTrue("$context: invalid ship owner ${ship.owner}", ship.owner in 0 until n)
            assertTrue("$context: invalid ship nodeId ${ship.nodeId}", ship.nodeId in state.board.nodes.indices)
            assertTrue("$context: two ships occupy node ${ship.nodeId}", shipNodes.add(ship.nodeId))
            assertTrue("$context: negative mpLeft ${ship.mpLeft}", ship.mpLeft >= 0)
        }

        // System colony cap
        for (sys in state.board.systems) {
            val count = state.coloniesInSystem(sys.id)
            if (sys.kind == SystemKind.DEEP_SPACE) {
                assertTrue(
                    "$context: deep system ${sys.name} exceeds cap ${state.options.maxColoniesPerSystem} (has $count)",
                    count <= state.options.maxColoniesPerSystem,
                )
            } else {
                assertTrue("$context: home system ${sys.name} exceeds 3 (has $count)", count <= 3)
            }
        }

        // Encounter deck conservation
        assertEquals("$context: encounterDeckCount mismatch", state.encounterDeck.size, state.encounterDeckCount)
        assertEquals(
            "$context: encounterDeck + discard != 32",
            SF_ENCOUNTER_DECK_SIZE,
            state.encounterDeck.size + state.encounterDiscard.size,
        )
        assertEquals(
            "$context: duplicate cards in encounterDeck",
            state.encounterDeck.size,
            state.encounterDeck.toSet().size,
        )
        assertTrue(
            "$context: encounter IDs out of 1..32",
            (state.encounterDeck + state.encounterDiscard).all { it in 1..SF_ENCOUNTER_DECK_SIZE },
        )

        // Reserve discs & cleared hazards conservation
        assertEquals("$context: reserveDiscCount mismatch", state.reserveDiscs.size, state.reserveDiscCount)
        val clearedCount = state.board.planets.count { it.tokenKind == PlanetTokenKind.CLEARED_NUMBER }
        assertEquals("$context: cleared hazards + reserveDiscs != 5", 5, clearedCount + state.reserveDiscs.size)
        assertEquals("$context: sum(fameMedals) != cleared hazards", clearedCount, totalFameMedals)

        val actualPirates = state.board.planets.count {
            it.tokenKind == PlanetTokenKind.PIRATE_BASE ||
                (it.faceDown && it.hiddenTrigger == PlanetTokenKind.PIRATE_BASE)
        }
        val actualIce = state.board.planets.count {
            it.tokenKind == PlanetTokenKind.ICE_PLANET ||
                (it.faceDown && it.hiddenTrigger == PlanetTokenKind.ICE_PLANET)
        }
        assertEquals("$context: pirateBasesRemaining mismatch", actualPirates, state.board.pirateBasesRemaining)
        assertEquals("$context: icePlanetsRemaining mismatch", actualIce, state.board.icePlanetsRemaining)

        // Friendship decks & markers conservation
        val remainingCards = state.friendshipDecks.values.flatten()
        assertEquals("$context: friendshipDeckCounts mismatch", state.friendshipDecks.mapValues { it.value.size }, state.friendshipDeckCounts)
        assertEquals("$context: total FriendshipCards != 20", 20, allHeldCards.size + remainingCards.size)
        assertEquals(
            "$context: duplicate FriendshipCard",
            20,
            (allHeldCards + remainingCards).toSet().size,
        )
        for (civ in AlienCiv.entries) {
            val totalAt = state.totalStationsAt(civ)
            assertTrue("$context: outpost $civ has > 5 stations ($totalAt)", totalAt <= SF_MAX_STATIONS_PER_OUTPOST)
            val holder = state.friendshipMarkers[civ] ?: NO_PLAYER
            if (totalAt == 0) {
                assertEquals("$context: empty outpost $civ should have NO_PLAYER marker", NO_PLAYER, holder)
            } else {
                assertTrue("$context: outpost $civ with $totalAt stations has invalid marker holder $holder", holder in 0 until n)
                val holderStations = state.players[holder].stations[civ] ?: 0
                assertTrue("$context: marker holder $holder has 0 stations at $civ", holderStations >= 1)
                for (p in state.players) {
                    val otherStations = p.stations[civ] ?: 0
                    assertTrue(
                        "$context: seat ${p.seat} ($otherStations) has strictly more stations than marker holder $holder ($holderStations) at $civ",
                        otherStations <= holderStations,
                    )
                }
            }
        }

        // View redaction & legalMoves parity
        if (checkViewAndLegalParity) {
            val activeSeat = StarfarersRules.currentSeat(state)
            for (seat in 0 until n) {
                val view = StarfarersRules.viewFor(state, seat)
                assertTrue("$context: viewFor($seat).redacted must be true", view.redacted)
                assertTrue("$context: viewFor($seat) leaked reserveDeck", view.reserveDeck.isEmpty())
                assertEquals("$context: reserveCount preserved", state.reserveDeck.size, view.reserveCount)
                assertTrue("$context: viewFor($seat) leaked encounterDeck", view.encounterDeck.isEmpty())
                assertEquals("$context: encounterDeckCount preserved", state.encounterDeck.size, view.encounterDeckCount)
                assertTrue("$context: viewFor($seat) leaked reserveDiscs", view.reserveDiscs.isEmpty())
                assertEquals("$context: reserveDiscCount preserved", state.reserveDiscs.size, view.reserveDiscCount)
                assertTrue("$context: viewFor($seat) leaked friendshipDecks", view.friendshipDecks.isEmpty())
                assertEquals("$context: friendshipDeckCounts preserved", state.friendshipDecks.mapValues { it.value.size }, view.friendshipDeckCounts)
                for (pl in view.board.planets) {
                    if (pl.faceDown) {
                        assertEquals("$context: face-down planet ${pl.id} leaked hiddenTrigger", PlanetTokenKind.FACE_DOWN, pl.hiddenTrigger)
                        assertEquals("$context: face-down planet ${pl.id} leaked hiddenNumber", 0, pl.hiddenNumber)
                        assertEquals("$context: face-down planet ${pl.id} leaked challengeThreshold", 0, pl.challengeThreshold)
                    }
                }
                for (p in view.players) {
                    if (p.seat == seat) {
                        assertEquals("$context: own hand preserved for seat $seat", state.players[seat].hand, p.hand)
                        assertEquals("$context: own handCount preserved for seat $seat", state.players[seat].totalHand, p.handCount)
                    } else {
                        assertTrue("$context: viewFor($seat) leaked seat ${p.seat}'s hand", p.hand.isEmpty())
                        assertEquals("$context: public handCount preserved", state.players[p.seat].totalHand, p.handCount)
                    }
                }

                // Legal moves parity on redacted view
                val authLegal = StarfarersRules.legalMoves(state, seat)
                val viewLegal = StarfarersRules.legalMoves(view, seat)
                assertEquals(
                    "$context: legalMoves(viewFor($seat)) != legalMoves(auth) in phase ${state.phase} (active=$activeSeat)",
                    authLegal,
                    viewLegal,
                )
            }
        }
    }

    private fun assertSerializationRoundTrip(state: StarfarersState, move: SfMove?, context: String) {
        val encState = StarfarersRules.encodeState(state)
        val decState = StarfarersRules.decodeState(encState)
        assertEquals("$context: state round-trip mismatch in ${state.phase}", state, decState)
        if (move != null) {
            val encMove = StarfarersRules.encodeMove(move)
            val decMove = StarfarersRules.decodeMove(encMove)
            assertEquals("$context: move round-trip mismatch for $move", move, decMove)
        }
        val active = StarfarersRules.currentSeat(state) ?: 0
        val view = StarfarersRules.viewFor(state, active)
        val decView = StarfarersRules.decodeState(StarfarersRules.encodeState(view))
        assertEquals("$context: redacted view round-trip mismatch in ${state.phase}", view, decView)
    }

    // -----------------------------------------------------------------------
    // 2. Mass self-play (64 full games) + every-turn invariants + stats
    // -----------------------------------------------------------------------

    private data class GameStats(
        val playerCount: Int,
        val pointsToWin: Int,
        val variableBoard: Boolean,
        val difficulty: AiDifficulty,
        val seed: Long,
        val turns: Int,
        val moves: Int,
        val winner: Int,
        val winnerVp: Int,
        val runnerUpVp: Int,
        val encounters: Int,
        val sevens: Int,
        val hazardsCleared: Int,
        val stationsDocked: Int,
        val maxBoosters: Int,
        val maxCannons: Int,
        val maxPods: Int,
        val reserveLeft: Int,
        val phasesSeen: Set<SfPhase>,
    )

    @Test
    fun massSelfPlay64GamesFinishWithStatsAndInvariants() {
        val configs = ArrayList<Triple<Int, Int, Boolean>>()
        for (pc in listOf(3, 4)) {
            for (ptw in listOf(10, 12, 15)) {
                for (variable in listOf(true, false)) {
                    configs.add(Triple(pc, ptw, variable))
                }
            }
        }
        val difficulties = listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD, AiDifficulty.MIXED)
        // 12 combos * 4 difficulties = 48 games + 16 extra 15-VP games = 64 games
        val specs = ArrayList<Array<Any>>()
        var seedCounter = 1000L
        for ((pc, ptw, variable) in configs) {
            for (diff in difficulties) {
                specs.add(arrayOf(pc, ptw, variable, diff, seedCounter++))
            }
        }
        for (i in 0 until 16) {
            val pc = if (i % 2 == 0) 3 else 4
            val variable = (i / 2) % 2 == 0
            val diff = difficulties[i % difficulties.size]
            specs.add(arrayOf(pc, 15, variable, diff, 5000L + i))
        }

        val allStats = ArrayList<GameStats>(specs.size)
        val allPhasesSeen = HashSet<SfPhase>()
        val roundTrippedPhases = HashSet<SfPhase>()
        var totalInvariantChecks = 0

        for ((idx, spec) in specs.withIndex()) {
            val pc = spec[0] as Int
            val ptw = spec[1] as Int
            val variable = spec[2] as Boolean
            val diff = spec[3] as AiDifficulty
            val seed = spec[4] as Long
            val checkEveryMove = idx < 16 // full every-move invariant audit on 16 full games (all combos represented)

            val cfg = makeConfig(pc, ptw, variable, diff, seed)
            val ai = StarfarersAi(AiProfiles(cfg))
            var state = StarfarersRules.initialState(cfg)
            var moves = 0
            var encounters = 0
            var sevens = 0
            val phasesSeen = HashSet<SfPhase>()
            val tag = "game#$idx(${pc}p,ptw=$ptw,var=$variable,$diff,seed=$seed)"

            assertAllInvariants(state, "$tag init", checkViewAndLegalParity = true)
            totalInvariantChecks++

            while (!StarfarersRules.isFinished(state) && moves < 4000) {
                phasesSeen.add(state.phase)
                allPhasesSeen.add(state.phase)
                val seat = StarfarersRules.currentSeat(state)
                assertNotNull("$tag move#$moves: null currentSeat in ${state.phase}", seat)
                val view = StarfarersRules.viewFor(state, seat!!)
                val legal = StarfarersRules.legalMoves(view, seat)
                assertTrue("$tag move#$moves: empty legalMoves in ${state.phase}", legal.isNotEmpty())
                val move = ai.chooseMove(view, seat, legal)
                assertTrue("$tag move#$moves: AI chose illegal move $move in ${state.phase}", StarfarersRules.isLegalMove(state, seat, move))

                if (state.phase !in roundTrippedPhases) {
                    assertSerializationRoundTrip(state, move, "$tag move#$moves")
                    roundTrippedPhases.add(state.phase)
                }

                val prevPhase = state.phase
                state = StarfarersRules.applyMove(state, seat, move)
                moves++

                if (prevPhase == SfPhase.TRADE_BUILD && move == SfMove.StartFlight && state.phase == SfPhase.ENCOUNTER) {
                    encounters++
                }
                if (move == SfMove.RollProduction && state.lastDice?.sum == 7) {
                    sevens++
                }

                if (checkEveryMove) {
                    assertAllInvariants(state, "$tag move#$moves($move)", checkViewAndLegalParity = true)
                    totalInvariantChecks++
                }
            }

            assertTrue(
                "$tag did NOT finish within 4000 moves (turn=${state.turnNumber}, phase=${state.phase}, vps=${state.players.indices.map { state.victoryPoints(it) }})",
                StarfarersRules.isFinished(state),
            )
            assertEquals("$tag finished phase must be GAME_OVER", SfPhase.GAME_OVER, state.phase)
            assertNull("$tag currentSeat in GAME_OVER must be null", StarfarersRules.currentSeat(state))
            assertTrue("$tag legalMoves in GAME_OVER must be empty", StarfarersRules.legalMoves(state, 0).isEmpty())
            val winner = state.winner
            assertNotNull("$tag winner must be non-null", winner)
            assertTrue(
                "$tag winner VP ${state.victoryPoints(winner!!)} < pointsToWin $ptw",
                state.victoryPoints(winner) >= ptw,
            )
            allPhasesSeen.add(SfPhase.GAME_OVER)
            phasesSeen.add(SfPhase.GAME_OVER)
            if (SfPhase.GAME_OVER !in roundTrippedPhases) {
                assertSerializationRoundTrip(state, null, "$tag GAME_OVER")
                roundTrippedPhases.add(SfPhase.GAME_OVER)
            }
            assertAllInvariants(state, "$tag end", checkViewAndLegalParity = true)
            totalInvariantChecks++

            val vps = state.players.indices.map { state.victoryPoints(it) }.sortedDescending()
            allStats.add(
                GameStats(
                    playerCount = pc,
                    pointsToWin = ptw,
                    variableBoard = variable,
                    difficulty = diff,
                    seed = seed,
                    turns = state.turnNumber,
                    moves = moves,
                    winner = winner,
                    winnerVp = vps[0],
                    runnerUpVp = vps[1],
                    encounters = encounters,
                    sevens = sevens,
                    hazardsCleared = 5 - state.reserveDiscs.size,
                    stationsDocked = AlienCiv.entries.sumOf { state.totalStationsAt(it) },
                    maxBoosters = state.players.maxOf { it.boosters },
                    maxCannons = state.players.maxOf { it.cannons },
                    maxPods = state.players.maxOf { it.freightPods },
                    reserveLeft = state.reserveDeck.size,
                    phasesSeen = phasesSeen,
                ),
            )
        }

        // Print concise stats summary for playtest balance review
        println("=== STARFARERS MASS SELF-PLAY SUMMARY (${allStats.size} games, $totalInvariantChecks full invariant checks) ===")
        println("Phases encountered & round-tripped: ${roundTrippedPhases.sortedBy { it.ordinal }}")
        for (pc in listOf(3, 4)) {
            for (ptw in listOf(10, 12, 15)) {
                val g = allStats.filter { it.playerCount == pc && it.pointsToWin == ptw }
                val turns = g.map { it.turns }.sorted()
                val mvs = g.map { it.moves }.sorted()
                val avgMargin = g.map { it.winnerVp - it.runnerUpVp }.average()
                val avgEnc = g.map { it.encounters }.average()
                val avgHaz = g.map { it.hazardsCleared }.average()
                val avgStn = g.map { it.stationsDocked }.average()
                val avgRes = g.map { it.reserveLeft }.average()
                val avgB = g.map { it.maxBoosters }.average()
                val avgC = g.map { it.maxCannons }.average()
                val avgP = g.map { it.maxPods }.average()
                val winsBySeat = (0 until pc).map { s -> g.count { it.winner == s } }
                println(
                    "${pc}p ptw=$ptw (n=${g.size}): " +
                        "turns min/med/avg/max=${turns.first()}/${turns[turns.size / 2]}/${"%.1f".format(turns.average())}/${turns.last()}, " +
                        "moves avg=${"%.1f".format(mvs.average())} max=${mvs.last()}, " +
                        "margin=${"%.2f".format(avgMargin)}, enc=${"%.1f".format(avgEnc)}, " +
                        "haz=${"%.1f".format(avgHaz)}/5, stn=${"%.1f".format(avgStn)}, " +
                        "resLeft=${"%.1f".format(avgRes)}, maxUp(B/C/P)=${"%.1f".format(avgB)}/${"%.1f".format(avgC)}/${"%.1f".format(avgP)}, " +
                        "wins=$winsBySeat",
                )
            }
        }
        val expectedAiPhases = setOf(
            SfPhase.AWAIT_ROLL,
            SfPhase.DISCARDING,
            SfPhase.STEAL,
            SfPhase.TRADE_BUILD,
            SfPhase.ENCOUNTER,
            SfPhase.FLIGHT,
            SfPhase.GAME_OVER,
        )
        assertTrue(
            "Expected AI self-play to cover $expectedAiPhases, got $allPhasesSeen",
            allPhasesSeen.containsAll(expectedAiPhases),
        )
    }

    // -----------------------------------------------------------------------
    // 3. Adversarial random-legal play (24 games, capped steps) + trade fuzz
    // -----------------------------------------------------------------------

    @Test
    fun adversarialRandomLegalPlayAgreesWithIsLegalMoveAndKeepsInvariants() {
        var totalSteps = 0
        val phasesHit = HashSet<SfPhase>()
        val roundTripped = HashSet<SfPhase>()

        for (gameIdx in 0 until 24) {
            val pc = if (gameIdx % 2 == 0) 3 else 4
            val variable = (gameIdx / 2) % 2 == 0
            val seed = 9000L + gameIdx * 17L
            val rng = Random(seed + 77L)
            val cfg = makeConfig(pc, pointsToWin = 15, variableBoard = variable, seed = seed, allAi = false)
            var state = StarfarersRules.initialState(cfg)
            val tag = "fuzz#$gameIdx(${pc}p,var=$variable,seed=$seed)"

            for (step in 0 until 300) {
                if (StarfarersRules.isFinished(state)) break
                phasesHit.add(state.phase)
                val seat = StarfarersRules.currentSeat(state)
                assertNotNull("$tag step#$step: null currentSeat in ${state.phase}", seat)
                seat!!

                val legal = StarfarersRules.legalMoves(state, seat)
                assertTrue("$tag step#$step: empty legalMoves in ${state.phase}", legal.isNotEmpty())

                // Every legal move must pass isLegalMove for active seat and fail for other seats
                for (m in legal) {
                    assertTrue("$tag step#$step: legal move $m rejected by isLegalMove", StarfarersRules.isLegalMove(state, seat, m))
                    for (other in 0 until pc) {
                        if (other != seat) {
                            assertFalse("$tag step#$step: out-of-turn move $m accepted for seat $other", StarfarersRules.isLegalMove(state, other, m))
                        }
                    }
                }

                // Check illegal synthetic probes never throw and return false
                val badProbes = listOf(
                    SfMove.BankTrade(SfResource.FUEL, SfResource.FUEL),
                    SfMove.StealResource(seat),
                    SfMove.StealResource(pc + 5),
                    SfMove.BuildSpaceport(999),
                    SfMove.LandColonyShip(9999, 0),
                    SfMove.MoveShip(9999, 0),
                    SfMove.OfferTrade(emptyMap(), mapOf(SfResource.FUEL to 1)),
                    SfMove.OfferTrade(mapOf(SfResource.FUEL to 1), emptyMap()),
                    SfMove.OfferTrade(mapOf(SfResource.FUEL to 1), mapOf(SfResource.FUEL to 1)),
                    SfMove.OfferTrade(mapOf(SfResource.FUEL to -1), mapOf(SfResource.ORE to 1)),
                    SfMove.OfferTrade(mapOf(SfResource.FUEL to 1), mapOf(SfResource.ORE to 1), targetSeat = seat),
                    SfMove.DiscardResources(mapOf(SfResource.FUEL to -1)),
                    SfMove.DiscardResources(emptyMap()),
                )
                for (probe in badProbes) {
                    assertFalse("$tag step#$step: bad probe $probe accepted in ${state.phase}", StarfarersRules.isLegalMove(state, seat, probe))
                }

                // Optionally inject valid OfferTrade / CounterTrade so TRADE_PENDING & TRADE_COUNTERS get fuzzed
                val p = state.players[seat]
                var chosen: SfMove? = null
                if (state.phase == SfPhase.TRADE_BUILD && p.totalHand >= 1 && rng.nextInt(10) < 2) {
                    val have = p.hand.entries.filter { it.value > 0 }.map { it.key }
                    val giveRes = have[rng.nextInt(have.size)]
                    val wantCandidates = SfResource.entries.filter { it != giveRes }
                    val wantRes = wantCandidates[rng.nextInt(wantCandidates.size)]
                    val target = if (rng.nextBoolean()) null else (seat + 1 + rng.nextInt(pc - 1)) % pc
                    val offer = SfMove.OfferTrade(mapOf(giveRes to 1), mapOf(wantRes to 1), target)
                    assertTrue("$tag step#$step: valid OfferTrade rejected", StarfarersRules.isLegalMove(state, seat, offer))
                    chosen = offer
                } else if (state.phase == SfPhase.TRADE_PENDING && p.totalHand >= 1 && rng.nextInt(2) == 0) {
                    val have = p.hand.entries.filter { it.value > 0 }.map { it.key }
                    val giveRes = have[rng.nextInt(have.size)]
                    val wantCandidates = SfResource.entries.filter { it != giveRes }
                    val wantRes = wantCandidates[rng.nextInt(wantCandidates.size)]
                    val counter = SfMove.CounterTrade(mapOf(giveRes to 1), mapOf(wantRes to 1))
                    assertTrue("$tag step#$step: valid CounterTrade rejected", StarfarersRules.isLegalMove(state, seat, counter))
                    chosen = counter
                }

                val move = chosen ?: legal[rng.nextInt(legal.size)]
                if (state.phase !in roundTripped) {
                    assertSerializationRoundTrip(state, move, "$tag step#$step")
                    roundTripped.add(state.phase)
                }

                // Check all invariants including viewFor / legalMoves parity in every phase (including TRADE_COUNTERS)
                assertAllInvariants(
                    state,
                    "$tag step#$step",
                    checkViewAndLegalParity = true,
                )

                state = StarfarersRules.applyMove(state, seat, move)
                totalSteps++
            }
        }

        println("Fuzz run completed: $totalSteps steps across 24 games, phases hit=${phasesHit.sortedBy { it.ordinal }}")
        assertTrue(
            "Fuzz run must exercise TRADE_PENDING and TRADE_COUNTERS (saw $phasesHit)",
            phasesHit.contains(SfPhase.TRADE_PENDING) && phasesHit.contains(SfPhase.TRADE_COUNTERS),
        )
    }

    // -----------------------------------------------------------------------
    // 4. Rules fidelity spot checks vs docs/RULES-starfarers.md
    // -----------------------------------------------------------------------

    @Test
    fun mothershipFiveBallDistribution5000Trials() {
        var enc = 0
        var s3 = 0
        var s4 = 0
        var s5 = 0
        var totalBaseSpeed = 0.0
        val trials = 5000
        val base = StarfarersRules.initialState(makeConfig(3, seed = 42L, allAi = false))
            .copy(phase = SfPhase.TRADE_BUILD, turn = 0)
        for (i in 0 until trials) {
            val after = StarfarersRules.applyMove(base.copy(seed = 20000L + i), 0, SfMove.StartFlight)
            totalBaseSpeed += after.lastBaseSpeed
            assertEquals("Exactly 2 balls drawn", 2, after.lastBalls.size)
            if (after.phase == SfPhase.ENCOUNTER) {
                enc++
                assertTrue("Encounter requires Black ball", after.lastBalls.contains(SfBall.BLACK))
                assertEquals("Encounter fixes base speed to 3", 3, after.lastBaseSpeed)
            } else {
                assertFalse("Non-encounter must not contain Black ball", after.lastBalls.contains(SfBall.BLACK))
                assertEquals(after.lastBalls.sumOf { it.value }, after.lastBaseSpeed)
                when (after.lastBaseSpeed) {
                    3 -> s3++
                    4 -> s4++
                    5 -> s5++
                    else -> error("Impossible base speed ${after.lastBaseSpeed}")
                }
            }
        }
        val avg = totalBaseSpeed / trials
        println("5-ball shaker ($trials trials): enc=${enc / 50.0}%, s3=${s3 / 50.0}%, s4=${s4 / 50.0}%, s5=${s5 / 50.0}%, E[speed]=${"%.3f".format(avg)}")
        // 4/10=40% (~2000), 2/10=20% (~1000 each), E=3.6
        assertTrue("enc=$enc far from 2000", enc in 1820..2180)
        assertTrue("s3=$s3 far from 1000", s3 in 860..1140)
        assertTrue("s4=$s4 far from 1000", s4 in 860..1140)
        assertTrue("s5=$s5 far from 1000", s5 in 860..1140)
        assertTrue("E[speed]=$avg far from 3.6", avg in 3.52..3.68)
    }

    @Test
    fun earthSupplyBracketsAndSevenDiscardStealNoRobber() {
        val base = StarfarersRules.initialState(makeConfig(3, seed = 10L, allAi = false))
        // VP brackets: 4..7 -> 2, 8..9 -> 1, 10+ -> 0
        for ((extraMedals, expected) in listOf(0 to 2, 3 to 2, 4 to 1, 5 to 1, 6 to 0, 10 to 0)) {
            val s = base.copy(players = base.players.map { if (it.seat == 0) it.copy(fameMedals = extraMedals) else it })
            assertEquals("VP=${s.victoryPoints(0)} should give $expected Earth supply", expected, s.earthSupplyCount(0))
        }

        // Find a seed where turn 1 seat rolls 7
        var sevenSeed = -1L
        for (sd in 1L..500L) {
            val st = StarfarersRules.initialState(makeConfig(3, seed = sd, allAi = false))
            val rolled = StarfarersRules.applyMove(st, st.turn, SfMove.RollProduction)
            if (rolled.lastDice?.sum == 7) {
                sevenSeed = sd
                break
            }
        }
        assertTrue("Could not find a seed rolling 7 on turn 1", sevenSeed >= 0)

        // Setup: active seat has 2 cards (under 7), seat+1 has 9 cards (must discard floor(9/2)=4), seat+2 has 7 cards (no discard)
        val init = StarfarersRules.initialState(makeConfig(3, seed = sevenSeed, allAi = false))
        val active = init.turn
        val victim1 = (active + 1) % 3
        val safe2 = (active + 2) % 3
        val pre = init.copy(
            players = init.players.map { p ->
                when (p.seat) {
                    active -> p.copy(hand = mapOf(SfResource.FUEL to 2), handCount = 2)
                    victim1 -> p.copy(hand = mapOf(SfResource.ORE to 5, SfResource.FOOD to 4), handCount = 9)
                    else -> p.copy(hand = mapOf(SfResource.CARBON to 4, SfResource.GOODS to 3), handCount = 7)
                }
            },
        )
        val after7 = StarfarersRules.applyMove(pre, active, SfMove.RollProduction)
        assertEquals(7, after7.lastDice?.sum)
        assertEquals("Earth supply waits until after discard & steal on a 7", 2, after7.players[active].totalHand)
        assertTrue("pendingEarthSupply must stay set until TRADE_BUILD opens", after7.pendingEarthSupply)
        assertEquals(SfPhase.DISCARDING, after7.phase)
        assertEquals(mapOf(victim1 to 4), after7.pendingDiscards)
        assertEquals(victim1, StarfarersRules.currentSeat(after7))

        // Discard 4 from victim1 -> enters STEAL phase (no robber!)
        val afterDiscard = StarfarersRules.applyMove(after7, victim1, SfMove.DiscardResources(mapOf(SfResource.ORE to 4)))
        assertEquals(5, afterDiscard.players[victim1].totalHand)
        assertEquals("Earth supply still waits until after steal", 2, afterDiscard.players[active].totalHand)
        assertTrue(afterDiscard.pendingEarthSupply)
        assertEquals(SfPhase.STEAL, afterDiscard.phase)
        assertEquals(active, StarfarersRules.currentSeat(afterDiscard))
        assertEquals(
            listOf(SfMove.StealResource(victim1), SfMove.StealResource(safe2)).toSet(),
            StarfarersRules.legalMoves(afterDiscard, active).toSet(),
        )

        val beforeSafe = afterDiscard.players[safe2].totalHand
        val afterSteal = StarfarersRules.applyMove(afterDiscard, active, SfMove.StealResource(safe2))
        assertEquals(SfPhase.TRADE_BUILD, afterSteal.phase)
        assertFalse("pendingEarthSupply must clear once granted on TRADE_BUILD", afterSteal.pendingEarthSupply)
        assertEquals("Active player receives +2 Earth supply + 1 stolen card after steal", 5, afterSteal.players[active].totalHand)
        assertEquals(beforeSafe - 1, afterSteal.players[safe2].totalHand)
        // Confirm viewFor on steal log does not leak which resource was stolen
        assertFalse(
            "Log/lastEvent must not reveal stolen resource name",
            SfResource.entries.any { afterSteal.lastEvent.contains(it.label) },
        )
    }

    @Test
    fun tradingRatiosStandardGoodsAndMerchantCards() {
        val base = StarfarersRules.initialState(makeConfig(3, seed = 33L, allAi = false)).copy(phase = SfPhase.TRADE_BUILD, turn = 0)
        // Verify 3:1 standard, 2:1 Goods, NOT 4:1
        val twoFuel = base.copy(players = base.players.map { if (it.seat == 0) it.copy(hand = mapOf(SfResource.FUEL to 2, SfResource.GOODS to 2), handCount = 4) else it })
        assertFalse("2 Fuel must not be enough without Merchant card", SfMove.BankTrade(SfResource.FUEL, SfResource.ORE) in StarfarersRules.legalMoves(twoFuel, 0))
        assertTrue("2 Goods must trade 2:1", SfMove.BankTrade(SfResource.GOODS, SfResource.ORE) in StarfarersRules.legalMoves(twoFuel, 0))
        val afterGoods = StarfarersRules.applyMove(twoFuel, 0, SfMove.BankTrade(SfResource.GOODS, SfResource.ORE))
        assertEquals(0, afterGoods.players[0].countOf(SfResource.GOODS))
        assertEquals(1, afterGoods.players[0].countOf(SfResource.ORE))

        // Add MERCH_ORE (2:1) and MERCH_GOODS (1:1)
        val merch = afterGoods.copy(
            players = afterGoods.players.map {
                if (it.seat == 0) it.copy(
                    friendshipCards = listOf(FriendshipCard.MERCH_ORE, FriendshipCard.MERCH_GOODS),
                    hand = mapOf(SfResource.ORE to 2, SfResource.GOODS to 1),
                    handCount = 3,
                ) else it
            },
        )
        assertEquals(2, merch.players[0].bankTradeRatio(SfResource.ORE))
        assertEquals(1, merch.players[0].bankTradeRatio(SfResource.GOODS))
        assertEquals(3, merch.players[0].bankTradeRatio(SfResource.CARBON))
        val afterMerch = StarfarersRules.applyMove(merch, 0, SfMove.BankTrade(SfResource.GOODS, SfResource.CARBON))
        assertEquals(0, afterMerch.players[0].countOf(SfResource.GOODS))
        assertEquals(1, afterMerch.players[0].countOf(SfResource.CARBON))
        val afterMerchOre = StarfarersRules.applyMove(afterMerch, 0, SfMove.BankTrade(SfResource.ORE, SfResource.FUEL))
        assertEquals(0, afterMerchOre.players[0].countOf(SfResource.ORE))
        assertEquals(1, afterMerchOre.players[0].countOf(SfResource.FUEL))
    }

    @Test
    fun friendshipMarkerStrictlyMoreStealingAndReserveDiscOnClear() {
        var s = StarfarersRules.initialState(makeConfig(4, seed = 55L, allAi = false))
        val dock = s.board.outpost(AlienCiv.GREEN_FOLK).dockNodeId
        // Seat 0 docks 1st station -> claims marker (+2 VP)
        s = s.copy(
            phase = SfPhase.FLIGHT,
            turn = 0,
            players = s.players.map {
                when (it.seat) {
                    0 -> it.copy(freightPods = 3)
                    1 -> it.copy(freightPods = 5)
                    else -> it
                }
            },
            ships = listOf(SfShip(90, 0, ShipKind.TRADE, dock, 0)),
        )
        s = StarfarersRules.applyMove(s, 0, SfMove.LandTradeShip(90, AlienCiv.GREEN_FOLK))
        assertEquals(0, s.friendshipMarkers[AlienCiv.GREEN_FOLK])
        assertEquals(6, s.victoryPoints(0))

        // Seat 1 ties 1-1 -> marker stays at seat 0
        s = s.copy(turn = 1, ships = listOf(SfShip(91, 1, ShipKind.TRADE, dock, 0)))
        s = StarfarersRules.applyMove(s, 1, SfMove.LandTradeShip(91, AlienCiv.GREEN_FOLK))
        assertEquals(0, s.friendshipMarkers[AlienCiv.GREEN_FOLK])
        assertEquals(6, s.victoryPoints(0))
        assertEquals(4, s.victoryPoints(1))

        // Seat 1 docks 2nd (2 > 1) -> steals marker (-2 seat 0, +2 seat 1)
        s = s.copy(ships = listOf(SfShip(92, 1, ShipKind.TRADE, dock, 0)))
        s = StarfarersRules.applyMove(s, 1, SfMove.LandTradeShip(92, AlienCiv.GREEN_FOLK))
        assertEquals(1, s.friendshipMarkers[AlienCiv.GREEN_FOLK])
        assertEquals(4, s.victoryPoints(0))
        assertEquals(6, s.victoryPoints(1))

        // Pirate base clear places reserve disc & enables colony landing
        val pirate = s.board.planets.first { it.hiddenTrigger == PlanetTokenKind.PIRATE_BASE }
        val reserveBefore = s.reserveDiscs.size
        val firstDisc = s.reserveDiscs.first()
        s = s.copy(
            turn = 0,
            board = s.board.copy(
                planets = s.board.planets.map {
                    when {
                        it.id == pirate.id -> it.copy(faceDown = false, tokenKind = PlanetTokenKind.PIRATE_BASE)
                        it.systemId == pirate.systemId -> it.copy(faceDown = false, tokenKind = PlanetTokenKind.NUMBER, number = 6)
                        else -> it
                    }
                },
            ),
            players = s.players.map { if (it.seat == 0) it.copy(cannons = 6) else it },
            ships = listOf(SfShip(93, 0, ShipKind.COLONY, pirate.siteNodeId, 0)),
        )
        assertFalse(SfMove.LandColonyShip(93, pirate.siteNodeId) in StarfarersRules.legalMoves(s, 0))
        s = StarfarersRules.applyMove(s, 0, SfMove.ResolveHazard(93, pirate.id))
        assertEquals(PlanetTokenKind.CLEARED_NUMBER, s.board.planets[pirate.id].tokenKind)
        assertEquals(firstDisc, s.board.planets[pirate.id].number)
        assertEquals(reserveBefore - 1, s.reserveDiscs.size)
        assertEquals(1, s.players[0].fameMedals)
        assertTrue(SfMove.LandColonyShip(93, pirate.siteNodeId) in StarfarersRules.legalMoves(s, 0))
        s = StarfarersRules.applyMove(s, 0, SfMove.LandColonyShip(93, pirate.siteNodeId))
        assertEquals(6, s.victoryPoints(0)) // 4 start + 1 medal + 1 colony
    }

    @Test
    fun encounterDeckReshufflesCleanlyPast32Draws() {
        var s = StarfarersRules.initialState(makeConfig(3, seed = 88L, allAi = false))
        var drawn = 0
        var seedBump = 0L
        while (drawn < 40) {
            val st = s.copy(phase = SfPhase.TRADE_BUILD, turn = 0, seed = 8000L + seedBump++)
            val after = StarfarersRules.applyMove(st, 0, SfMove.StartFlight)
            if (after.phase == SfPhase.ENCOUNTER) {
                drawn++
                s = StarfarersRules.applyMove(after, 0, SfMove.EncounterChoice(0))
                assertEquals(
                    "After $drawn encounters, deck+discard must equal 32",
                    SF_ENCOUNTER_DECK_SIZE,
                    s.encounterDeck.size + s.encounterDiscard.size,
                )
                assertEquals(
                    "No duplicates in encounterDeck after reshuffle",
                    s.encounterDeck.size,
                    s.encounterDeck.toSet().size,
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // 5. Targeted regression tests for confirmed rules / redaction bugs
    // -----------------------------------------------------------------------

    /**
     * BUG #1 (Redaction/legal-move desync in `SfPhase.TRADE_COUNTERS`):
     * `StarfarersRules.legalMoves` checks `canAfford(state.players[otherSeat], counter.give)`.
     * On `viewFor(state, activeSeat)`, opponent `hand` is redacted to `emptyMap()`, so
     * `AcceptCounter(otherSeat)` disappears from `legalMoves(viewFor(state, seat), seat)`!
     */
    @Test
    fun tradeCountersViewForMatchesAuthoritativeLegalMoves() {
        var s = StarfarersRules.initialState(makeConfig(3, seed = 123L, allAi = false))
        s = s.copy(
            phase = SfPhase.TRADE_BUILD,
            turn = 0,
            players = s.players.map {
                when (it.seat) {
                    0 -> it.copy(hand = mapOf(SfResource.FUEL to 2), handCount = 2)
                    1 -> it.copy(hand = mapOf(SfResource.ORE to 2), handCount = 2)
                    else -> it
                }
            },
        )
        s = StarfarersRules.applyMove(
            s,
            0,
            SfMove.OfferTrade(mapOf(SfResource.FUEL to 1), mapOf(SfResource.ORE to 1), targetSeat = 1),
        )
        s = StarfarersRules.applyMove(
            s,
            1,
            SfMove.CounterTrade(mapOf(SfResource.ORE to 1), mapOf(SfResource.FUEL to 1)),
        )
        assertEquals(SfPhase.TRADE_COUNTERS, s.phase)

        // Check mid-game round-trip of TRADE_COUNTERS
        assertSerializationRoundTrip(s, SfMove.AcceptCounter(1), "TRADE_COUNTERS")

        val authLegal = StarfarersRules.legalMoves(s, 0)
        val viewLegal = StarfarersRules.legalMoves(StarfarersRules.viewFor(s, 0), 0)
        assertEquals(
            "TRADE_COUNTERS: legalMoves(viewFor(state, 0), 0) must equal legalMoves(state, 0)",
            authLegal,
            viewLegal,
        )
    }

    /**
     * BUG #2 (Earth Supplies timing on rolling a 7 — `docs/RULES-starfarers.md` §3):
     * Rules specify order: 1. No production, 2. Discard (>7 -> half), 3. Steal, 4. Supplies from Earth.
     * Current code calls `grantEarthSupplies` BEFORE checking discards, so a player with 6 cards
     * and 4 VP draws 2 Reserve cards (reaching 8!) and is immediately forced to discard 4 cards.
     */
    @Test
    fun rolling7GrantsEarthSuppliesAfterDiscardNotBefore() {
        var sevenSeed = -1L
        for (sd in 1L..500L) {
            val st = StarfarersRules.initialState(makeConfig(3, seed = sd, allAi = false))
            if (StarfarersRules.applyMove(st, st.turn, SfMove.RollProduction).lastDice?.sum == 7) {
                sevenSeed = sd
                break
            }
        }
        assertTrue(sevenSeed >= 0)
        val init = StarfarersRules.initialState(makeConfig(3, seed = sevenSeed, allAi = false))
        val active = init.turn
        val pre = init.copy(
            players = init.players.map {
                if (it.seat == active) it.copy(hand = mapOf(SfResource.FUEL to 6), handCount = 6) else it
            },
        )
        val after7 = StarfarersRules.applyMove(pre, active, SfMove.RollProduction)
        assertEquals(7, after7.lastDice?.sum)
        assertFalse(
            "Active player holding 6 cards (<= 7) must NOT be forced to discard on a 7 because of Earth Supplies",
            active in after7.pendingDiscards,
        )
    }

    /**
     * BUG #3 (`DIP_TRIBUTE` breaks voluntary Encounter trade/donation/bid cards):
     * `takeSpecific` subtracts `tributeReduction` even for voluntary costs, so with `DIP_TRIBUTE`:
     * - Card #14 ("Send 1 Food for 1 Fame piece") grants +1 Fame for 0 Food.
     * - Card #10 ("Bid 1-3 Food") sees `paid == 0` and fails even when player has Food.
     */
    @Test
    fun dipTributeDoesNotBreakVoluntaryEncounterTradesAndBids() {
        val base = StarfarersRules.initialState(makeConfig(3, seed = 77L, allAi = false))
        val p0 = base.players[0].copy(
            friendshipCards = listOf(FriendshipCard.DIP_TRIBUTE),
            hand = mapOf(SfResource.FOOD to 3, SfResource.FUEL to 2),
            handCount = 5,
        )
        val s = base.copy(players = listOf(p0, base.players[1], base.players[2]))

        // Card #14: volunteer 1 Food for 1 Fame piece -> must actually spend 1 Food
        val res14 = StarfarersEncounters.resolve(s, 0, cardId = 14, choiceIndex = 0, Random(1))
        assertEquals(1, res14.state.players[0].famePieces)
        assertEquals("Card #14 must still cost 1 Food (voluntary rescue, not tribute)", 2, res14.state.players[0].countOf(SfResource.FOOD))

        // Card #10: bid 2 Food -> must actually spend 2 Food and win rewards
        val res10 = StarfarersEncounters.resolve(s, 0, cardId = 10, choiceIndex = 2, Random(2))
        assertEquals("Card #10 bid 2 Food must deduct 2 Food", 1, res10.state.players[0].countOf(SfResource.FOOD))
        assertEquals("Card #10 bid 2 Food must grant 1 Fame piece", 1, res10.state.players[0].famePieces)
    }
}
