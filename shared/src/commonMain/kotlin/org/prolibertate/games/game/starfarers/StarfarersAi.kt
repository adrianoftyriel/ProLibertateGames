package org.prolibertate.games.game.starfarers

import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi

/**
 * Heuristic AI for Starfarers of Katan using [AiProfiles].
 *
 * Strictly honest: reads only public galaxy state + its own hand, never
 * inspecting `reserveDeck`, `encounterDeck`, `reserveDiscs`, face-down system
 * triggers, or opponents' hands.
 */
class StarfarersAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) : GameAi<StarfarersState, SfMove> {

    override fun chooseMove(state: StarfarersState, seat: Int, legal: List<SfMove>): SfMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat in phase ${state.phase}" }
        val profile = profiles.of(seat)
        return when (state.phase) {
            SfPhase.AWAIT_ROLL -> SfMove.RollProduction
            SfPhase.DISCARDING -> chooseDiscard(state, seat, profile)
            SfPhase.STEAL -> chooseSteal(state, seat, legal.filterIsInstance<SfMove.StealResource>(), profile)
            SfPhase.TRADE_BUILD -> chooseTradeBuild(state, seat, legal, profile)
            SfPhase.TRADE_PENDING -> chooseTradeResponse(state, seat, legal, profile)
            SfPhase.TRADE_COUNTERS -> chooseCounterResponse(state, seat, legal, profile)
            SfPhase.ENCOUNTER -> chooseEncounter(state, seat, legal.filterIsInstance<SfMove.EncounterChoice>(), profile)
            SfPhase.FLIGHT -> chooseFlight(state, seat, legal, profile)
            SfPhase.GAME_OVER -> legal.first()
        }
    }

    // -----------------------------------------------------------------------
    // Discard & Steal
    // -----------------------------------------------------------------------

    private fun chooseDiscard(state: StarfarersState, seat: Int, profile: AiProfile): SfMove.DiscardResources {
        val p = state.players[seat]
        val need = state.pendingDiscards[seat] ?: 0
        // Keep resources closest to our next desired build; drop surplus cards first.
        val priority = listOf(SfResource.CARBON, SfResource.FOOD, SfResource.ORE, SfResource.FUEL, SfResource.GOODS)
        val sorted = if (profile.slips()) {
            p.hand.entries.filter { it.value > 0 }.sortedBy { priority.indexOf(it.key) }
        } else {
            p.hand.entries.filter { it.value > 0 }.sortedByDescending { it.value * 10 - priority.indexOf(it.key) }
        }
        val drop = LinkedHashMap<SfResource, Int>()
        var rem = need
        for (e in sorted) {
            if (rem <= 0) break
            val take = minOf(e.value, rem)
            if (take > 0) {
                drop[e.key] = take
                rem -= take
            }
        }
        return SfMove.DiscardResources(drop)
    }

    private fun chooseSteal(
        state: StarfarersState,
        seat: Int,
        moves: List<SfMove.StealResource>,
        profile: AiProfile,
    ): SfMove {
        val ranked = moves.sortedByDescending {
            val vp = state.victoryPoints(it.targetSeat)
            val hand = state.players[it.targetSeat].handCount
            vp * 3.0 + hand * 0.5 + profile.style.spite * vp
        }
        return profile.pick(ranked)
    }

    // -----------------------------------------------------------------------
    // Trade & Build
    // -----------------------------------------------------------------------

    private fun chooseTradeBuild(
        state: StarfarersState,
        seat: Int,
        legal: List<SfMove>,
        profile: AiProfile,
    ): SfMove {
        val p = state.players[seat]

        // 1. Prioritize Spaceport upgrades (+1 VP + extra income)
        val spaceports = legal.filterIsInstance<SfMove.BuildSpaceport>()
        if (spaceports.isNotEmpty()) {
            val ranked = spaceports.sortedByDescending { sp ->
                state.board.planetsAdjacentToSite(sp.colonyNode).sumOf { numberWeight(it.number) }
            }
            return profile.pick(ranked)
        }

        // 2. Build Colony Ship if we have fewer than 2 active ships and open colonies remain
        val myColonyShips = state.ships.count { it.owner == seat && it.kind == ShipKind.COLONY }
        val colonyBuilds = legal.filterIsInstance<SfMove.BuildColonyShip>()
        if (colonyBuilds.isNotEmpty() && myColonyShips < 2) {
            val ranked = colonyBuilds.sortedByDescending { distanceScoreForSpawn(state, seat, it.spawnNode, ShipKind.COLONY) }
            if (!profile.slips()) return ranked.first()
        }

        // 3. Build Trade Ship if we have freight pods (or plan to dock)
        val myTradeShips = state.ships.count { it.owner == seat && it.kind == ShipKind.TRADE }
        val tradeBuilds = legal.filterIsInstance<SfMove.BuildTradeShip>()
        if (tradeBuilds.isNotEmpty() && myTradeShips == 0 && (p.freightPods >= 1 || profile.level != AiLevel.EASY)) {
            val ranked = tradeBuilds.sortedByDescending { distanceScoreForSpawn(state, seat, it.spawnNode, ShipKind.TRADE) }
            return profile.pick(ranked)
        }

        // 4. Build Mothership Upgrades thoughtfully
        val upgrades = legal.filterIsInstance<SfMove.BuildUpgrade>()
        if (upgrades.isNotEmpty()) {
            val ranked = upgrades.sortedByDescending { scoreUpgrade(state, p, it.kind, profile) }
            if (scoreUpgrade(state, p, ranked.first().kind, profile) > 0.0) {
                return profile.pick(ranked)
            }
        }

        // 5. Additional Colony Ship if affordable and slots open
        if (colonyBuilds.isNotEmpty()) {
            return profile.pick(colonyBuilds)
        }
        if (tradeBuilds.isNotEmpty()) {
            return profile.pick(tradeBuilds)
        }

        // 6. Smart Supply bank trade to complete a desired build
        val bankTrades = legal.filterIsInstance<SfMove.BankTrade>()
        if (bankTrades.isNotEmpty()) {
            val targetCost = pickGoalCost(state, seat, p)
            val bestTrade = bankTrades.firstOrNull { trade ->
                val giveRatio = p.bankTradeRatio(trade.give)
                val needReceive = (targetCost[trade.receive] ?: 0) > p.countOf(trade.receive)
                val canSpareGive = p.countOf(trade.give) - giveRatio >= (targetCost[trade.give] ?: 0)
                needReceive && canSpareGive
            }
            if (bestTrade != null) return bestTrade

            // Also trade down huge surpluses (>5 of one resource) to avoid 7-discard pain
            if (profile.level != AiLevel.EASY) {
                val overflow = bankTrades.firstOrNull { trade ->
                    val giveRatio = p.bankTradeRatio(trade.give)
                    p.countOf(trade.give) >= maxOf(5, giveRatio + 2) &&
                        p.countOf(trade.receive) <= 1
                }
                if (overflow != null) return overflow
            }
        }

        return SfMove.StartFlight
    }

    private fun pickGoalCost(state: StarfarersState, seat: Int, p: SfPlayerState): Map<SfResource, Int> = when {
        p.freeSpaceports > 0 && p.colonies.isNotEmpty() && p.countOf(SfResource.CARBON) >= 2 -> StarfarersRules.SPACEPORT_COST
        state.freeColonies(seat) > 0 && state.freeTransporters(seat) > 0 -> StarfarersRules.COLONY_SHIP_COST
        state.freeStations(seat) > 0 && state.freeTransporters(seat) > 0 && p.freightPods >= 1 -> StarfarersRules.TRADE_SHIP_COST
        p.boosters < 3 -> StarfarersRules.BOOSTER_COST
        else -> StarfarersRules.SPACEPORT_COST
    }

    private fun scoreUpgrade(state: StarfarersState, p: SfPlayerState, kind: UpgradeKind, profile: AiProfile): Double =
        when (kind) {
            UpgradeKind.BOOSTER -> {
                val base = when {
                    p.boosters < 2 -> 4.0
                    p.boosters < 4 -> 2.5
                    else -> 1.0
                }
                profile.bolder(base, 0.5)
            }
            UpgradeKind.CANNON -> {
                val piratesRevealed = state.board.planets.count { it.tokenKind == PlanetTokenKind.PIRATE_BASE }
                val base = if (piratesRevealed > 0 && p.effectiveCombat < 5) 4.2
                else if (p.cannons < 3) 2.2 else 0.8
                profile.bolder(base, 0.4)
            }
            UpgradeKind.FREIGHT_POD -> {
                val iceRevealed = state.board.planets.count { it.tokenKind == PlanetTokenKind.ICE_PLANET }
                val minOutpostStations = AlienCiv.entries.minOfOrNull { state.totalStationsAt(it) } ?: 0
                val neededForDock = p.freightPods <= minOutpostStations
                if (iceRevealed > 0 && p.freightPods < 3) 4.3
                else if (neededForDock && p.freightPods < SF_MAX_FREIGHT_PODS) 3.4
                else if (p.freightPods < 2) 2.8
                else 0.6
            }
        }

    private fun distanceScoreForSpawn(state: StarfarersState, seat: Int, spawnNode: Int, kind: ShipKind): Double {
        val targets = if (kind == ShipKind.COLONY) {
            colonyTargetNodes(state, seat)
        } else {
            outpostTargetNodes(state, seat)
        }
        if (targets.isEmpty()) return 0.0
        val dists = state.board.bfsDistances(spawnNode)
        val best = targets.mapNotNull { dists[it] }.minOrNull() ?: 99
        return -best.toDouble()
    }

    // -----------------------------------------------------------------------
    // Domestic Trade Responses
    // -----------------------------------------------------------------------

    private fun chooseTradeResponse(
        state: StarfarersState,
        seat: Int,
        legal: List<SfMove>,
        profile: AiProfile,
    ): SfMove {
        val offer = state.tradeOffer ?: return SfMove.DeclineTrade
        if (SfMove.AcceptTrade !in legal) return SfMove.DeclineTrade
        val p = state.players[seat]
        val giveSum = offer.want.values.sum()
        val getSum = offer.give.values.sum()
        val targetCost = pickGoalCost(state, seat, p)
        val helpsUs = offer.give.any { (r, c) -> c > 0 && (targetCost[r] ?: 0) > p.countOf(r) }
        val goodDeal = getSum > giveSum || (getSum == giveSum && helpsUs)
        return if (goodDeal || (profile.slips() && getSum >= giveSum)) {
            SfMove.AcceptTrade
        } else {
            SfMove.DeclineTrade
        }
    }

    private fun chooseCounterResponse(
        state: StarfarersState,
        seat: Int,
        legal: List<SfMove>,
        profile: AiProfile,
    ): SfMove {
        val counters = legal.filterIsInstance<SfMove.AcceptCounter>()
        for (c in counters) {
            val offer = state.tradeCounters[c.fromSeat] ?: continue
            if (offer.give.values.sum() >= offer.want.values.sum()) {
                return c
            }
        }
        return if (profile.slips() && counters.isNotEmpty()) counters.first() else SfMove.CancelTrade
    }

    // -----------------------------------------------------------------------
    // Encounter Choices
    // -----------------------------------------------------------------------

    private fun chooseEncounter(
        state: StarfarersState,
        seat: Int,
        choices: List<SfMove.EncounterChoice>,
        profile: AiProfile,
    ): SfMove {
        val enc = state.activeEncounter ?: return choices.first()
        val p = state.players[seat]
        val bestIdx = when (enc.cardId) {
            // Combat pirate cards: fight if effectiveCombat >= 3, else pay if cheap
            1, 3, 5 -> if (p.effectiveCombat >= 3) 0 else if (p.totalHand >= 1) 1 else 0
            2 -> if (p.effectiveCombat >= 3) 0 else 1
            4 -> if (p.effectiveCombat >= 4) 0 else 1
            6 -> if (p.effectiveCombat >= 3) 0 else 1
            // Merchant offers
            8 -> minOf(2, p.totalHand).coerceIn(0, choices.lastIndex)
            10 -> minOf(2, p.countOf(SfResource.FOOD)).coerceIn(0, choices.lastIndex)
            17 -> minOf(2, p.countOf(SfResource.FOOD)).coerceIn(0, choices.lastIndex)
            20 -> if (p.totalHand >= 2) 2 else 0
            // Rescue / fame / wormhole / buffs: prefer index 0 (action/reward)
            14 -> if (p.countOf(SfResource.FOOD) >= 1) 0 else 1
            15 -> if (p.countOf(SfResource.FUEL) >= 1) 0 else 1
            18 -> if (p.countOf(SfResource.CARBON) >= 1) 0 else 1
            22 -> if (p.totalHand <= 3) 0 else 1
            25, 26, 27 -> 0
            28 -> if (p.countOf(SfResource.CARBON) >= 1) 0 else 1
            31 -> if (p.effectiveCombat >= 2) 1 else 0
            else -> 0
        }.coerceIn(0, choices.lastIndex)

        if (profile.slips() && choices.size > 1) {
            return profile.pick(choices)
        }
        return SfMove.EncounterChoice(bestIdx)
    }

    // -----------------------------------------------------------------------
    // Flight Phase
    // -----------------------------------------------------------------------

    private fun chooseFlight(
        state: StarfarersState,
        seat: Int,
        legal: List<SfMove>,
        profile: AiProfile,
    ): SfMove {
        // 1. Always clear any guaranteed Pirate Base / Ice Planet for permanent +1 VP!
        val hazards = legal.filterIsInstance<SfMove.ResolveHazard>()
        val guaranteed = hazards.firstOrNull { hz ->
            val pl = state.board.planets[hz.planetId]
            when (pl.tokenKind) {
                PlanetTokenKind.ICE_PLANET -> state.players[seat].freightPods >= pl.challengeThreshold
                PlanetTokenKind.PIRATE_BASE -> state.players[seat].effectiveCombat >= pl.challengeThreshold
                else -> false
            }
        }
        if (guaranteed != null) return guaranteed

        // 2. Always dock Trade Ships when ready
        val docks = legal.filterIsInstance<SfMove.LandTradeShip>()
        if (docks.isNotEmpty()) return profile.pick(docks)

        // 3. Always land Colony Ships on good open planets
        val lands = legal.filterIsInstance<SfMove.LandColonyShip>()
        if (lands.isNotEmpty()) {
            val ranked = lands.sortedByDescending { land ->
                state.board.planetsAdjacentToSite(land.siteNode).sumOf { pl ->
                    numberWeight(pl.number) + if (pl.resource == SfResource.CARBON || pl.resource == SfResource.FOOD) 1 else 0
                }
            }
            return profile.pick(ranked)
        }

        // 4. Move ships toward their highest-value reachable target
        val moves = legal.filterIsInstance<SfMove.MoveShip>()
        if (moves.isNotEmpty()) {
            val scored = moves.map { mv ->
                mv to scoreShipMove(state, seat, mv)
            }.sortedByDescending { it.second }
            if (scored.first().second > -1e8) {
                return profile.pick(scored.map { it.first })
            }
        }

        // 5. Risky pirate combat only if bold and desperate
        if (hazards.isNotEmpty() && profile.style.boldness >= 0.0) {
            return hazards.first()
        }

        return SfMove.EndTurn
    }

    private fun scoreShipMove(state: StarfarersState, seat: Int, mv: SfMove.MoveShip): Double {
        val ship = state.ships.firstOrNull { it.id == mv.shipId } ?: return -1e9
        val p = state.players[seat]
        val destDists = state.board.bfsDistances(mv.toNode)
        val curDists = state.board.bfsDistances(ship.nodeId)

        // Check clearable Pirate Bases / Ice Planets first (+1 VP!)
        val hazardTargets = state.board.planets.filter { pl ->
            (pl.tokenKind == PlanetTokenKind.ICE_PLANET && p.freightPods >= pl.challengeThreshold) ||
                (pl.tokenKind == PlanetTokenKind.PIRATE_BASE && p.effectiveCombat >= pl.challengeThreshold)
        }.flatMap { state.board.sitesForPlanet(it) }.distinct()

        val targets = if (hazardTargets.isNotEmpty()) {
            hazardTargets
        } else if (ship.kind == ShipKind.TRADE) {
            outpostTargetNodes(state, seat).ifEmpty { colonyTargetNodes(state, seat) }
        } else {
            colonyTargetNodes(state, seat).ifEmpty { outpostTargetNodes(state, seat) }
        }

        if (targets.isEmpty()) return -1e9
        val bestCur = targets.mapNotNull { curDists[it] }.minOrNull() ?: 99
        val bestNew = targets.mapNotNull { destDists[it] }.minOrNull() ?: 99
        val improvement = bestCur - bestNew
        if (improvement <= 0) return -1e9

        var bonus = improvement * 10.0
        // Direct landing or docking bonus
        if (mv.toNode in targets) bonus += 15.0
        // Bonus for revealing adjacent face-down planets along the way
        val adjFaceDown = state.board.neighborsOf(mv.toNode).count { nb ->
            state.board.planetsAdjacentToSite(nb).any { it.faceDown }
        }
        bonus += adjFaceDown * 2.5
        return bonus
    }

    private fun colonyTargetNodes(state: StarfarersState, seat: Int): List<Int> =
        state.board.nodes.filter { node ->
            (node.kind == NodeKind.PLANET_SITE || node.kind == NodeKind.HOME_SITE) &&
                state.siteOwner(node.id) == NO_PLAYER &&
                state.board.planetsAdjacentToSite(node.id).let { adj ->
                    adj.isNotEmpty() &&
                        state.coloniesInSystem(adj.first().systemId) < state.options.maxColoniesPerSystem &&
                        adj.none {
                            it.tokenKind == PlanetTokenKind.PIRATE_BASE ||
                                it.tokenKind == PlanetTokenKind.ICE_PLANET
                        }
                }
        }.map { it.id }

    private fun outpostTargetNodes(state: StarfarersState, seat: Int): List<Int> {
        val p = state.players[seat]
        return AlienCiv.entries
            .filter { civ ->
                val count = state.totalStationsAt(civ)
                count < SF_MAX_STATIONS_PER_OUTPOST && p.freightPods > count
            }
            .map { state.board.outpost(it).dockNodeId }
            .ifEmpty {
                AlienCiv.entries
                    .filter { state.totalStationsAt(it) < SF_MAX_STATIONS_PER_OUTPOST }
                    .map { state.board.outpost(it).dockNodeId }
            }
    }

    private fun numberWeight(num: Int): Int = when (num) {
        6, 8 -> 5
        5, 9 -> 4
        4, 10 -> 3
        3, 11 -> 2
        2, 12 -> 1
        else -> 0
    }
}
