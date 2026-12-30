package org.prolibertate.games.ui.game.starfarers

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.StarfarersAi
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.game.starfarers.StarfarersRules

class StarfarersInteractionTest {

    private val json = Json { encodeDefaults = true }

    private fun newConfig(playerCount: Int, seed: Long): TableConfig {
        val opts = StarfarersOptions(playerCount = playerCount, pointsToWin = 10, variableBoard = true)
        val seats = (0 until playerCount).map { PlayerSlot(it, "P$it", PlayerKind.HUMAN_LOCAL, it) }
        return TableConfig(
            gameId = StarfarersRules.gameId,
            seats = seats,
            optionsJson = json.encodeToString(opts),
            seed = seed,
        )
    }

    @Test
    fun everyLegalMoveAcrossSelfPlayHasInteractionPath() {
        val ai = StarfarersAi()
        val coveredMoveTypes = mutableSetOf<String>()

        for ((players, seed) in listOf(3 to 11L, 4 to 23L)) {
            var state = StarfarersRules.initialState(newConfig(players, seed))
            var steps = 0
            while (!StarfarersRules.isFinished(state) && steps < 450) {
                val seat = StarfarersRules.currentSeat(state) ?: break
                val view = StarfarersRules.viewFor(state, seat)
                val legal = StarfarersRules.legalMoves(view, seat)
                assertTrue("Expected legal moves at step $steps phase ${view.phase}", legal.isNotEmpty())

                val avail = StarfarersInteraction.actions(view, seat, legal)
                val baseHl = StarfarersInteraction.highlights(view, legal, null, null)

                for (move in legal) {
                    coveredMoveTypes += move::class.simpleName ?: "?"
                    when (move) {
                        SfMove.RollProduction -> assertTrue(avail.canRoll)
                        is SfMove.DiscardResources -> assertTrue(avail.canDiscard)
                        is SfMove.StealResource -> {
                            assertTrue(avail.canSteal)
                            assertTrue(move in StarfarersInteraction.stealTargets(legal))
                        }
                        is SfMove.BankTrade -> {
                            assertTrue(avail.canBankTrade)
                            assertTrue(move.give in StarfarersInteraction.legalBankGives(legal))
                            assertTrue(move in StarfarersInteraction.bankTradesFrom(legal, move.give))
                        }
                        is SfMove.OfferTrade -> assertTrue(avail.canOfferDomesticTrade)
                        SfMove.AcceptTrade, SfMove.DeclineTrade -> assertTrue(avail.canRespondTrade)
                        is SfMove.CounterTrade -> assertTrue(avail.canRespondTrade)
                        is SfMove.AcceptCounter -> {
                            assertTrue(avail.canAcceptCounter)
                            assertTrue(move in StarfarersInteraction.acceptCounters(legal))
                        }
                        SfMove.CancelTrade -> assertTrue(avail.canCancelTrade)
                        is SfMove.BuildColonyShip -> {
                            assertTrue(avail.canBuildColonyShip && avail.canBuildAnything)
                            val hl = StarfarersInteraction.highlights(
                                view,
                                legal,
                                null,
                                StarfarersInteraction.BuildPlacementMode.COLONY_SHIP,
                            )
                            assertTrue(move.spawnNode in hl.spawnNodes)
                            val tap = StarfarersInteraction.onNodeTap(
                                view,
                                legal,
                                move.spawnNode,
                                null,
                                StarfarersInteraction.BuildPlacementMode.COLONY_SHIP,
                            )
                            assertEquals(StarfarersInteraction.TapResult.Submit(move), tap)
                        }
                        is SfMove.BuildTradeShip -> {
                            assertTrue(avail.canBuildTradeShip && avail.canBuildAnything)
                            val hl = StarfarersInteraction.highlights(
                                view,
                                legal,
                                null,
                                StarfarersInteraction.BuildPlacementMode.TRADE_SHIP,
                            )
                            assertTrue(move.spawnNode in hl.spawnNodes)
                        }
                        is SfMove.BuildSpaceport -> {
                            assertTrue(avail.canBuildSpaceport && avail.canBuildAnything)
                            val hl = StarfarersInteraction.highlights(
                                view,
                                legal,
                                null,
                                StarfarersInteraction.BuildPlacementMode.SPACEPORT,
                            )
                            assertTrue(move.colonyNode in hl.spaceportUpgradeNodes)
                        }
                        is SfMove.BuildUpgrade -> {
                            assertTrue(avail.canBuildAnything)
                            assertTrue(move.kind in avail.availableUpgrades)
                        }
                        SfMove.StartFlight -> assertTrue(avail.canStartFlight)
                        is SfMove.EncounterChoice -> {
                            assertTrue(avail.canEncounter)
                            assertTrue(move in StarfarersInteraction.encounterChoices(legal))
                        }
                        is SfMove.MoveShip -> {
                            assertTrue(move.shipId in baseHl.actionableShipIds)
                            val hl = StarfarersInteraction.highlights(view, legal, move.shipId, null)
                            assertTrue(move.toNode in hl.moveTargetNodes)
                            val sa = StarfarersInteraction.shipActions(legal, move.shipId)
                            val expectedTap = sa.hazards
                                .firstOrNull { hazard ->
                                    val pl = view.board.planets.getOrNull(hazard.planetId) ?: return@firstOrNull false
                                    move.toNode in view.board.sitesForPlanet(pl)
                                }
                                ?: sa.landColony?.takeIf { it.siteNode == move.toNode }
                                ?: sa.landTrade?.takeIf { view.board.outpost(it.outpostCiv).dockNodeId == move.toNode }
                                ?: move
                            assertEquals(
                                StarfarersInteraction.TapResult.Submit(expectedTap),
                                StarfarersInteraction.onNodeTap(view, legal, move.toNode, move.shipId, null),
                            )
                        }
                        is SfMove.ResolveHazard -> {
                            assertTrue(move.shipId in baseHl.actionableShipIds)
                            val sa = StarfarersInteraction.shipActions(legal, move.shipId)
                            assertTrue(move in sa.hazards)
                        }
                        is SfMove.LandColonyShip -> {
                            assertTrue(move.shipId in baseHl.actionableShipIds)
                            val sa = StarfarersInteraction.shipActions(legal, move.shipId)
                            assertEquals(move, sa.landColony)
                        }
                        is SfMove.LandTradeShip -> {
                            assertTrue(move.shipId in baseHl.actionableShipIds)
                            val sa = StarfarersInteraction.shipActions(legal, move.shipId)
                            assertEquals(move, sa.landTrade)
                        }
                        SfMove.EndTurn -> assertTrue(avail.canEndTurn)
                    }
                }

                val chosen = ai.chooseMove(view, seat, legal)
                state = StarfarersRules.applyMove(state, seat, chosen)
                steps++
            }
        }

        // Confirm core move families were actually exercised during self-play.
        assertTrue("RollProduction" in coveredMoveTypes)
        assertTrue("StartFlight" in coveredMoveTypes)
        assertTrue("MoveShip" in coveredMoveTypes)
        assertTrue("EndTurn" in coveredMoveTypes)
    }

    @Test
    fun emptyLegalProducesDisabledAvailability() {
        val state = StarfarersRules.initialState(newConfig(3, 5L))
        val avail = StarfarersInteraction.actions(state, 0, emptyList())
        assertFalse(avail.canRoll)
        assertFalse(avail.canBuildAnything)
        assertFalse(avail.canStartFlight)
        assertFalse(avail.canEndTurn)
        assertEquals(SfPhase.AWAIT_ROLL, state.phase)
    }
}
