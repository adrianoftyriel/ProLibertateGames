package org.prolibertate.games.game.catan

import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.MinHeap

/**
 * Honest AI decision-making for all Traders & Barbarians phases and actions.
 * Reads only public state and the AI seat's own hand.
 */
internal class CatanTbAi(
    private val base: CatanAi,
    private val profiles: AiProfiles = AiProfiles.DEFAULT,
) {

    fun choosePhaseMove(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val profile = profiles.of(seat)
        return when (state.phase) {
            CatanPhase.TB_CARAVAN_BID -> chooseCaravanBid(state, seat, legal.filterIsInstance<CaravanBid>())
            CatanPhase.TB_CARAVAN_PLACE -> chooseCamelPlace(state, seat, legal.filterIsInstance<PlaceCamel>())
            CatanPhase.TB_NEUTRAL_PLACE -> chooseNeutralPlace(state, seat, legal)
            CatanPhase.TB_FORCED_TRADE -> chooseForcedTradeGive(legal.filterIsInstance<GiveForcedTradeCards>())
            CatanPhase.TB_EVENT_CHOICE -> chooseEventChoice(state, seat, legal.filterIsInstance<ResolveEventChoice>())
            CatanPhase.TB_KNIGHT_MOVE -> chooseKnightPhaseMove(state, seat, legal)
            CatanPhase.TB_WAGON_MOVE -> chooseWagonPhaseMove(state, seat, legal)
            CatanPhase.ROBBER -> chooseRobberOrBarbarian(state, seat, legal, profile)
            else -> legal.first()
        }
    }

    /** Optional T&B action during [CatanPhase.PLAYING]; returns null to let base AI act. */
    fun choosePlayingAction(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove? {
        val tb = state.tb ?: return null

        // Always shed the Old Boot when allowed.
        legal.filterIsInstance<PassOldBoot>().maxByOrNull { CatanRules.publicVictoryPoints(state)[it.toSeat] }
            ?.let { return it }

        // Flagship: upgrading the baggage train early snowballs gold & VP.
        legal.filterIsInstance<UpgradeBaggageTrain>().firstOrNull()?.let { return it }

        // Barbarian Attack: deploy knights onto threatened coastal hexes.
        val playDevs = legal.filterIsInstance<PlayTbDevCard>()
        if (playDevs.isNotEmpty()) {
            playDevs.maxByOrNull { scoreTbDevCard(state, seat, it) }?.let { return it }
        }

        // Katan for Two: clear robber off own hex with trade token if cheap.
        val robber = state.robber
        if (robber >= 0 && state.topo.HEX_CORNERS[robber].any { state.buildings[it]?.owner == seat }) {
            legal.filterIsInstance<UseTradeTokenRobber>().firstOrNull()?.let { return it }
        }

        // Fishermen: clear robber off own hex, or spend fish when nearing the 7-token cap.
        val spendFish = legal.filterIsInstance<SpendFish>()
        if (spendFish.isNotEmpty()) {
            if (robber >= 0 && state.topo.HEX_CORNERS[robber].any { state.buildings[it]?.owner == seat }) {
                spendFish.firstOrNull { it.action == FishAction.MOVE_ROBBER }?.let { return it }
            }
            val fishCount = tb.fishHandCounts.getOrElse(seat) { 0 }
            val fishTotal = tb.fishTotal(seat)
            if (fishCount >= 5 || fishTotal >= 7) {
                spendFish.firstOrNull { it.action == FishAction.BUY_DEV_CARD }?.let { return it }
                spendFish.firstOrNull { it.action == FishAction.FREE_ROAD }?.let { return it }
                spendFish.filter { it.action == FishAction.TAKE_RESOURCE }
                    .maxByOrNull { wantScore(state, seat, it.resource!!) }
                    ?.let { return it }
                spendFish.firstOrNull { it.action == FishAction.STEAL_CARD }?.let { return it }
            }
        }

        // Rivers: build a bridge when affordable and helpful.
        legal.filterIsInstance<BuildBridge>().firstOrNull()?.let { return it }

        // Gold trade: buy a needed resource when holding surplus gold (>= 2, or >= 4 in Rivers to keep gold if needed).
        val goldTrades = legal.filterIsInstance<TradeGoldForResource>()
        if (goldTrades.isNotEmpty()) {
            val gold = tb.gold.getOrElse(seat) { 0 }
            if (gold >= 4 || (tb.scenario != TbScenario.RIVERS && gold >= 2)) {
                return goldTrades.maxByOrNull { wantScore(state, seat, it.resource) }
            }
        }

        // Katan for Two: use Forced Trade if we have >= 4 trade tokens and opponent has cards.
        if (tb.tradeTokens.getOrElse(seat) { 0 } >= 4) {
            legal.filterIsInstance<UseTradeTokenForcedTrade>().firstOrNull()?.let { return it }
        }

        return null
    }

    private fun chooseRobberOrBarbarian(
        state: CatanState,
        seat: Int,
        legal: List<CatanMove>,
        profile: AiProfile,
    ): CatanMove {
        val barbMoves = legal.filterIsInstance<MoveBarbarianSeven>()
        if (barbMoves.isEmpty()) return legal.first()
        val myWagon = state.tb?.wagons?.getOrNull(seat)
        return barbMoves.maxByOrNull { m ->
            var score = 0.0
            if (m.victim != null) score += 2.0 + 0.2 * state.resourceCount(m.victim)
            if (state.roads[m.toEdge] != NO_PLAYER && state.roads[m.toEdge] != seat) score += 1.0
            if (state.roads[m.toEdge] == seat) score -= 2.0
            if (myWagon != null && m.fromEdge in state.topo.VERTEX_EDGES[myWagon.vertex]) score += 1.5
            score
        } ?: barbMoves.first()
    }

    private fun chooseCaravanBid(state: CatanState, seat: Int, bids: List<CaravanBid>): CaravanBid {
        val maxSoFar = state.tb?.caravanBids?.values?.maxOfOrNull { it.size } ?: 0
        val wool = state.resources[seat][Resource.WOOL] ?: 0
        val grain = state.resources[seat][Resource.GRAIN] ?: 0
        val total = wool + grain
        if (total == 0 || maxSoFar >= 2) {
            return bids.firstOrNull { it.cards.isEmpty() } ?: bids.first()
        }
        val targetSize = if (maxSoFar == 0 && total >= 2) 1 else if (maxSoFar == 1 && total >= 3) 2 else 0
        return bids.firstOrNull { it.cards.size == targetSize }
            ?: bids.firstOrNull { it.cards.isEmpty() }
            ?: bids.first()
    }

    private fun chooseCamelPlace(state: CatanState, seat: Int, moves: List<PlaceCamel>): PlaceCamel {
        return moves.maxByOrNull { m ->
            val (a, b) = state.topo.EDGE_VERTICES[m.edge]
            var score = 0.0
            if (state.roads[m.edge] == seat) score += 3.0
            if (state.buildings[a]?.owner == seat || state.buildings[b]?.owner == seat) score += 4.0
            if (state.buildings[a]?.owner?.let { it != seat } == true ||
                state.buildings[b]?.owner?.let { it != seat } == true
            ) {
                score -= 2.0
            }
            score
        } ?: moves.first()
    }

    private fun chooseNeutralPlace(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val settlements = legal.filterIsInstance<PlaceNeutralSettlement>()
        if (settlements.isNotEmpty()) {
            // Place near the opponent's buildings/roads, away from our own.
            return settlements.maxByOrNull { m ->
                val oppNear = state.topo.VERTEX_NEIGHBORS[m.vertex].count { n ->
                    state.topo.VERTEX_NEIGHBORS[n].any { nn -> state.buildings[nn]?.owner?.let { it != seat } == true }
                }
                val ownNear = state.topo.VERTEX_NEIGHBORS[m.vertex].count { n ->
                    state.topo.VERTEX_EDGES[n].any { state.roads[it] == seat }
                }
                oppNear * 2.0 - ownNear * 1.5
            } ?: settlements.first()
        }
        val roads = legal.filterIsInstance<PlaceNeutralRoad>()
        return roads.maxByOrNull { m ->
            val (a, b) = state.topo.EDGE_VERTICES[m.edge]
            val touchesOwn = state.topo.VERTEX_EDGES[a].any { state.roads[it] == seat } ||
                state.topo.VERTEX_EDGES[b].any { state.roads[it] == seat }
            if (touchesOwn) 0.0 else 1.0
        } ?: legal.first()
    }

    private fun chooseForcedTradeGive(moves: List<GiveForcedTradeCards>): GiveForcedTradeCards =
        moves.minByOrNull { m -> m.cards.sumOf { resourceWantWeight(it) } } ?: moves.first()

    private fun chooseEventChoice(
        state: CatanState,
        seat: Int,
        moves: List<ResolveEventChoice>,
    ): ResolveEventChoice {
        val pending = state.tb?.pendingEventChoice
        if (pending?.needsTargetSeat == true) {
            val pub = CatanRules.publicVictoryPoints(state)
            return moves.maxByOrNull { m ->
                val t = m.targetSeat ?: return@maxByOrNull -10.0
                pub[t] * 2.0 + state.resourceCount(t) * 0.2
            } ?: moves.first()
        }
        if (pending?.type == EventCardType.GOOD_NEIGHBORS) {
            return moves.minByOrNull { it.resource?.let { r -> resourceWantWeight(r) } ?: 99 } ?: moves.first()
        }
        return moves.maxByOrNull { it.resource?.let { r -> wantScore(state, seat, r) } ?: 0.0 } ?: moves.first()
    }

    private fun chooseKnightPhaseMove(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val tb = state.tb ?: return EndTbKnightPhase
        val moves = legal.filterIsInstance<MoveTbKnight>().filter { !it.useGrain }
        if (moves.isEmpty()) return EndTbKnightPhase

        // Score edges by how much they help overwhelm barbarians on adjacent coastal hexes.
        fun edgeTargetScore(edge: Int): Double {
            val hexes = state.topo.EDGE_HEXES[edge]
            var best = 0.0
            for (h in hexes) {
                val bar = tb.barbariansOnHex[h] ?: 0
                if (bar <= 0) continue
                val adjEdges = hexEdges(state.topo, h)
                val knightsPresent = tb.tbKnights.count { it.edge in adjEdges }
                best += when {
                    knightsPresent <= bar -> 10.0 + bar * 2.0 // helps reach majority!
                    else -> 0.5
                }
                if (h in tb.conqueredHexes) best += 5.0
            }
            return best
        }

        val bestMove = moves.maxByOrNull { m ->
            val knight = tb.tbKnights.first { it.id == m.knightId }
            edgeTargetScore(m.toEdge) - edgeTargetScore(knight.edge)
        }
        return if (bestMove != null) {
            val knight = tb.tbKnights.first { it.id == bestMove.knightId }
            if (edgeTargetScore(bestMove.toEdge) > edgeTargetScore(knight.edge) + 0.1) bestMove else EndTbKnightPhase
        } else {
            EndTbKnightPhase
        }
    }

    private fun chooseWagonPhaseMove(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val tb = state.tb ?: return EndWagonPhase
        val wagon = tb.wagons.getOrNull(seat) ?: return EndWagonPhase
        val moveOptions = legal.filterIsInstance<MoveWagon>()
        if (moveOptions.isEmpty() && legal.none { it is BoostWagonWithGrain } && legal.none { it is DriveOffBarbarian }) {
            return EndWagonPhase
        }

        val targetTerrain = wagon.destination
        val targetVertices = (0 until state.topo.VERTEX_COUNT).filter { v ->
            val terrains = state.topo.VERTEX_HEXES[v].map { state.terrains[it] }
            if (targetTerrain != null) {
                targetTerrain in terrains
            } else {
                terrains.any { it in setOf(Terrain.CASTLE, Terrain.GLASSWORKS, Terrain.QUARRY) } &&
                    terrains.none { it in state.topo.VERTEX_HEXES[wagon.vertex].map { h -> state.terrains[h] } }
            }
        }.toSet()

        if (targetVertices.isEmpty()) return EndWagonPhase

        val distMap = wagonDijkstra(state, seat, targetVertices)
        val curDist = distMap[wagon.vertex] ?: Int.MAX_VALUE

        // If a barbarian blocks an adjacent edge on a short route, consider driving it off.
        val driveOff = legal.filterIsInstance<DriveOffBarbarian>().firstOrNull { d ->
            val other = state.topo.otherEnd(d.edge, wagon.vertex)
            (distMap[other] ?: Int.MAX_VALUE) < curDist
        }
        if (driveOff != null) return driveOff

        val bestMove = moveOptions.minByOrNull { distMap[it.toVertex] ?: Int.MAX_VALUE }
        if (bestMove != null && (distMap[bestMove.toVertex] ?: Int.MAX_VALUE) < curDist) {
            return bestMove
        }
        // If we have 1 MP left and need 2 for the next step, boost with grain if available.
        if (wagon.mpLeft in 1..2) {
            legal.filterIsInstance<BoostWagonWithGrain>().firstOrNull()?.let { return it }
        }
        return EndWagonPhase
    }

    private fun wagonDijkstra(state: CatanState, seat: Int, goals: Set<Int>): Map<Int, Int> {
        val tb = state.tb!!
        val dist = mutableMapOf<Int, Int>()
        val pq = MinHeap<Pair<Int, Int>>(compareBy { it.second })
        for (g in goals) {
            dist[g] = 0
            pq += g to 0
        }
        while (pq.isNotEmpty()) {
            val (v, d) = pq.poll()!!
            if (d > (dist[v] ?: Int.MAX_VALUE)) continue
            for (e in state.topo.VERTEX_EDGES[v]) {
                if (!state.topo.edgeLand[e]) continue
                val u = state.topo.otherEnd(e, v)
                val baseCost = if (state.roads[e] == seat) 1 else if (state.roads[e] != NO_PLAYER) 2 else 2
                val step = baseCost + (if (e in tb.barbariansOnEdge) 2 else 0)
                val nd = d + step
                if (nd < (dist[u] ?: Int.MAX_VALUE)) {
                    dist[u] = nd
                    pq += u to nd
                }
            }
        }
        return dist
    }

    private fun scoreTbDevCard(state: CatanState, seat: Int, move: PlayTbDevCard): Double {
        val tb = state.tb ?: return 0.0
        val edge = move.edge ?: return 1.0
        return state.topo.EDGE_HEXES[edge].sumOf { h ->
            val bar = tb.barbariansOnHex[h] ?: 0
            (if (bar > 0) 3.0 + bar else 0.0) + (if (h in tb.conqueredHexes) 4.0 else 0.0)
        }
    }

    private fun wantScore(state: CatanState, seat: Int, r: Resource): Double {
        val have = state.resources[seat][r] ?: 0
        return resourceWantWeight(r) - have * 0.4
    }

    private fun resourceWantWeight(r: Resource): Int = when (r) {
        Resource.GRAIN -> 4
        Resource.ORE -> 4
        Resource.BRICK -> 3
        Resource.LUMBER -> 3
        Resource.WOOL -> 2
    }

    private fun hexEdges(topo: Topology, hex: Int): List<Int> {
        val corners = topo.HEX_CORNERS[hex]
        return (0..5).map { k ->
            val a = corners[k]
            val b = corners[(k + 1) % 6]
            topo.EDGE_VERTICES.indexOf(minOf(a, b) to maxOf(a, b))
        }
    }
}
