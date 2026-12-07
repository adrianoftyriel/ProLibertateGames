package org.prolibertate.games.ui.game.catan

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.BuildBridge
import org.prolibertate.games.game.catan.CatanAi
import org.prolibertate.games.game.catan.CatanExpansion
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanTbRules
import org.prolibertate.games.game.catan.EndTbKnightPhase
import org.prolibertate.games.game.catan.EndWagonPhase
import org.prolibertate.games.game.catan.MoveBarbarianSeven
import org.prolibertate.games.game.catan.MoveTbKnight
import org.prolibertate.games.game.catan.MoveWagon
import org.prolibertate.games.game.catan.PlaceCamel
import org.prolibertate.games.game.catan.PlaceNeutralRoad
import org.prolibertate.games.game.catan.PlaceNeutralSettlement
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class CatanTbInteractionTest {
    @get:Rule
    val strings = EnglishStringsRule()


    private val json = Json { encodeDefaults = true }

    private fun start(scenario: TbScenario, variants: Set<TbVariant> = emptySet(), seed: Long = 11L) =
        CatanRules.initialState(
            TableConfig(
                gameId = GameCatalog.CATAN,
                seats = (0 until if (TbVariant.TWO_PLAYER in variants) 2 else 3).map {
                    PlayerSlot(it, "P$it", PlayerKind.HUMAN_LOCAL, it)
                },
                optionsJson = json.encodeToString(
                    CatanOptions(
                        playerCount = if (TbVariant.TWO_PLAYER in variants) 2 else 3,
                        pointsToWin = scenario.defaultPoints,
                        expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
                        tbScenario = scenario,
                        tbVariants = variants,
                    ),
                ),
                seed = seed,
            ),
        )

    @Test
    fun `rivers includes bridge in build menu and board targets`() {
        var s = start(TbScenario.RIVERS).copy(phase = CatanPhase.PLAYING, turn = 0, turnNumber = 1)
        val bridgeEdge = s.tb!!.bridgeEdges.first()
        val endV = s.topo.EDGE_VERTICES[bridgeEdge].first
        val b = s.buildings.toMutableList().also { it[endV] = org.prolibertate.games.game.catan.CatanBuilding(org.prolibertate.games.game.catan.BuildingType.SETTLEMENT, 0) }
        val res = s.resources.toMutableList().also {
            it[0] = it[0] + mapOf(org.prolibertate.games.game.catan.Resource.LUMBER to 1, org.prolibertate.games.game.catan.Resource.BRICK to 2)
        }
        s = s.copy(buildings = b, resources = res)

        assertTrue(BuildKind.BRIDGE in BuildKind.of(s))
        val legal = CatanRules.legalMoves(s, 0)
        assertTrue(BuildKind.BRIDGE in CatanInteraction.canBuild(legal))
        val targets = CatanInteraction.targets(s, legal, BuildKind.BRIDGE, null)
        assertTrue(bridgeEdge in targets.edges)
        val outcome = CatanInteraction.onEdgeTap(bridgeEdge, legal, BuildKind.BRIDGE, null)
        assertEquals(TapOutcome.Submit(BuildBridge(bridgeEdge)), outcome)
    }

    @Test
    fun `caravan placement targets and taps produce PlaceCamel`() {
        val s = start(TbScenario.CARAVANS).let {
            it.copy(phase = CatanPhase.TB_CARAVAN_PLACE, turn = 0, tb = it.tb!!.copy(caravanWinner = 0, caravanPendingCount = 1))
        }
        val legal = CatanRules.legalMoves(s, 0)
        val targets = CatanInteraction.targets(s, legal, null, null)
        assertTrue(targets.edges.isNotEmpty())
        val firstEdge = targets.edges.first()
        val outcome = CatanInteraction.onEdgeTap(firstEdge, legal, null, null)
        assertTrue(outcome is TapOutcome.Submit && outcome.move is PlaceCamel)
    }

    @Test
    fun `wagon movement targets vertices and ends wagon phase`() {
        var s = start(TbScenario.TRADERS_AND_BARBARIANS)
        val ai = CatanAi()
        while (s.phase != CatanPhase.AWAIT_ROLL) {
            val seat = CatanRules.currentSeat(s)!!
            s = CatanRules.applyMove(s, seat, ai.chooseMove(s, seat, CatanRules.legalMoves(s, seat)))
        }
        s = CatanTbRules.startWagonPhase(s, s.turn)
        val legal = CatanRules.legalMoves(s, s.turn)
        assertTrue(CatanInteraction.canEndWagon(legal))
        val targets = CatanInteraction.targets(s, legal, null, null)
        assertTrue(targets.vertices.isNotEmpty())
        val v = targets.vertices.first()
        val outcome = CatanInteraction.onVertexTap(v, legal, null, null)
        assertTrue(outcome is TapOutcome.Submit && outcome.move is MoveWagon)
    }

    @Test
    fun `barbarian seven targets barbarian edges then destination edges`() {
        val s = start(TbScenario.TRADERS_AND_BARBARIANS).copy(phase = CatanPhase.ROBBER, turn = 0)
        val legal = CatanRules.legalMoves(s, 0)
        val t1 = CatanInteraction.targets(s, legal, null, null, movingBarbarian = null)
        assertEquals(3, t1.barbarianEdges.size)
        val from = t1.barbarianEdges.first()
        assertEquals(TapOutcome.PickBarbarianEdge(from), CatanInteraction.onEdgeTap(from, legal, null, null))

        val t2 = CatanInteraction.targets(s, legal, null, null, movingBarbarian = from)
        assertTrue(t2.edges.isNotEmpty())
        val to = t2.edges.first()
        val out = CatanInteraction.onEdgeTap(to, legal, null, null, movingBarbarian = from)
        assertTrue(out is TapOutcome.Submit || out is TapOutcome.PickBarbarianVictim)
    }

    @Test
    fun `every T&B move across self-play has a prompt and valid interaction state`() {
        val s = start(TbScenario.BARBARIAN_ATTACK, setOf(TbVariant.EVENT_CARDS))
        var cur = s
        val ai = CatanAi()
        val seats = CatanSeats(0)
        var steps = 0
        while (!CatanRules.isFinished(cur) && steps++ < 400) {
            val seat = CatanRules.currentSeat(cur)!!
            val legal = CatanRules.legalMoves(cur, seat)
            val prompt = CatanText.prompt(cur, seats, setupVertexChosen = false, building = null)
            assertTrue(prompt.isNotBlank())
            if (cur.phase == CatanPhase.TB_KNIGHT_MOVE) {
                assertTrue(CatanInteraction.canEndTbKnights(legal))
                val targets = CatanInteraction.targets(cur, legal, null, null)
                targets.tbKnights.forEach { edge ->
                    val pick = CatanInteraction.onEdgeTap(edge, legal, null, null, state = cur)
                    assertTrue(pick is TapOutcome.PickTbKnight)
                }
            }
            cur = CatanRules.applyMove(cur, seat, ai.chooseMove(cur, seat, legal))
        }
    }
}
