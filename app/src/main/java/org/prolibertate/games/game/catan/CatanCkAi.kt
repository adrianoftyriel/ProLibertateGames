package org.prolibertate.games.game.catan

/**
 * The computer opponent for Cities & Knights, reached through [CatanAi].
 *
 * It plays the same cautious game as the base AI — settle well, raise cities —
 * and adds the three things this rule set asks of a player: keep enough active
 * knights standing when the barbarians land, spend commodities on improvements
 * as soon as it can, and answer every chore the table raises with the card it
 * values least. It reads only what a player at the table could see, plus its
 * own hand.
 *
 * It is not a strong player. It never moves knights about (they stay where
 * hired, and are activated when the barbarians draw near), never plays the
 * progress cards whose value depends on a plan (Inventor, Alchemist, Diplomat,
 * Deserter, Intrigue), and makes no domestic offers, though it answers them.
 */
internal class CatanCkAi(private val ai: CatanAi) {

    fun choose(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove = when (state.phase) {
        CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND ->
            ai.chooseSetup(state, seat, legal.filterIsInstance<SetupPlace>())

        CatanPhase.AWAIT_ROLL -> legal.first { it is RollDice }

        CatanPhase.CHORE -> chooseChore(state, seat, legal)

        CatanPhase.ROBBER -> chooseRobber(state, seat, legal.filterIsInstance<MoveRobber>())

        CatanPhase.FREE_ROADS -> chooseFreeRoad(state, seat, legal)

        CatanPhase.TRADE_PENDING -> chooseResponse(state, seat, legal)

        CatanPhase.TRADE_COUNTERS -> chooseCounter(state, legal)

        CatanPhase.PLAYING -> choosePlaying(state, seat, legal)

        CatanPhase.DISCARDING, CatanPhase.GOLD, CatanPhase.GAME_OVER -> legal.firstOrNull()
            ?: error("Nothing to choose in phase ${state.phase}")
    }

    // -----------------------------------------------------------------------
    // Chores
    // -----------------------------------------------------------------------

    private fun chooseChore(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val ck = state.ck!!
        return when (val chore = ck.chores.first()) {
            is DiscardChore -> {
                val n = minOf(chore.count, CatanCk.goodsCount(state, seat))
                DiscardGoods(CatanCk.goodsList(state, seat).sortedBy { worth(state, seat, it) }.take(n))
            }

            is GiveChore -> {
                val pool = CatanCk.goodsList(state, seat)
                    .filter { !chore.commoditiesOnly || it.isCommodity }
                    .sortedBy { worth(state, seat, it) }
                GiveGoods(pool.take(minOf(chore.count, pool.size)))
            }

            is PillageChore ->
                legal.filterIsInstance<PillageCity>().minByOrNull { production(state, it.vertex) } ?: legal.first()

            is PickDeckChore -> {
                val picks = legal.filterIsInstance<PickDeck>()
                picks.maxByOrNull { CatanCk.improvement(state, seat, it.track) } ?: legal.first()
            }

            is DropProgressChore ->
                legal.filterIsInstance<DropProgress>().minByOrNull { drop ->
                    ck.progressHands[seat].first { it.id == drop.card }.kind.let(::cardWorth)
                } ?: legal.first()

            is MetropolisChore ->
                legal.filterIsInstance<PlaceMetropolis>().maxByOrNull { production(state, it.vertex) }
                    ?: legal.first()

            is AqueductChore ->
                legal.filterIsInstance<TakeAqueduct>().maxByOrNull { ai.want(it.resource) } ?: legal.first()

            is RelocateChore -> legal.first()

            is RemoveKnightChore ->
                legal.filterIsInstance<RemoveKnight>().minByOrNull {
                    CatanCk.knightAt(state, it.vertex)?.level ?: 0
                } ?: legal.first()

            is PlaceKnightChore -> legal.first()

            is SpyChore -> legal.first()

            is SmithChore ->
                legal.filterIsInstance<PromoteKnight>().firstOrNull() ?: legal.first { it is EndSmith }
        }
    }

    // -----------------------------------------------------------------------
    // The robber
    // -----------------------------------------------------------------------

    private fun chooseRobber(state: CatanState, seat: Int, moves: List<MoveRobber>): MoveRobber {
        require(moves.isNotEmpty()) { "No legal robber move" }
        val points = CatanRules.publicVictoryPoints(state)
        return moves.maxByOrNull { move ->
            val hex = CatanBoard.hexIndex.getValue(move.hex)
            var score = 0.0
            for (v in CatanBoard.HEX_CORNERS[hex]) {
                val building = state.buildings[v] ?: continue
                val worth = if (building.type == BuildingType.CITY) 2 else 1
                val odds = CatanBoard.numberOdds(state.numbers[hex]) / 36.0
                score += if (building.owner == seat) -worth * odds else worth * odds
            }
            if (move.victim != null) {
                score += 0.15 * CatanCk.goodsCount(state, move.victim) + 0.3 * points[move.victim]
            }
            score
        } ?: moves.first()
    }

    // -----------------------------------------------------------------------
    // The main phase
    // -----------------------------------------------------------------------

    private fun choosePlaying(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val ck = state.ck!!
        val soon = ck.barbarians <= 3

        // Chase the robber off a hex it is squatting on.
        if (ck.attacked) {
            val onMine = legal.filterIsInstance<ChaseRobber>().firstOrNull()
            val robberHurtsMe = CatanBoard.HEX_CORNERS[state.robber].any { state.buildings[it]?.owner == seat }
            if (onMine != null && robberHurtsMe) return onMine
        }

        // The cheap upgrade first, then the full-price one.
        legal.filterIsInstance<PlayProgress>()
            .filter { kindOf(state, seat, it) == ProgressType.MEDICINE }
            .maxByOrNull { production(state, it.vertex!!) }
            ?.let { return it }

        legal.filterIsInstance<BuildCity>().maxByOrNull { production(state, it.vertex) }
            ?.let { return it }

        legal.filterIsInstance<BuildSettlement>().maxByOrNull { ai.spotValue(state, it.vertex) }
            ?.let { return it }

        // Improvements spend cards nothing else needs. Favour the track furthest along.
        legal.filterIsInstance<BuyImprovement>()
            .maxByOrNull { CatanCk.improvement(state, seat, it.track) * 10 + trackLean(it.track) }
            ?.let { return it }

        // Knights: stand ready by the time the barbarians land.
        defence(state, seat, legal, soon)?.let { return it }

        progress(state, seat, legal)?.let { return it }

        legal.filterIsInstance<BuildWall>().firstOrNull()?.let {
            if (CatanCk.goodsCount(state, seat) >= 7) return it
        }

        legal.filterIsInstance<BuildRoad>()
            .filter { ai.roadValue(state, it) > 0.1 }
            .maxByOrNull { ai.roadValue(state, it) }
            ?.let { return it }

        legal.filterIsInstance<GoodsBankTrade>()
            .filter { completes(state, seat, it) }
            .minByOrNull { CatanCk.bankRatio(state, seat, it.give) }
            ?.let { return it }

        return legal.lastOrNull { it is EndTurn } ?: legal.first()
    }

    /** Hire, promote and activate so the knights are standing when the barbarians land. */
    private fun defence(state: CatanState, seat: Int, legal: List<CatanMove>, soon: Boolean): CatanMove? {
        val mine = CatanCk.knightsOf(state, seat)
        val grainLeft = state.resources[seat][Resource.GRAIN] ?: 0

        if (soon) {
            legal.filterIsInstance<ActivateKnight>().firstOrNull()?.let { return it }
        }
        val want = if (soon) 4 else 2
        if (mine.size < want) {
            legal.filterIsInstance<HireKnight>().maxByOrNull { ai.spotValue(state, it.vertex) }?.let { hire ->
                // Keep a grain back for waking it, once the ship is close.
                if (!soon || grainLeft >= 1) return hire
            }
        }
        if (soon || mine.size >= 2) {
            legal.filterIsInstance<PromoteKnight>().firstOrNull()?.let { return it }
        }
        if (soon) {
            legal.filterIsInstance<ActivateKnight>().firstOrNull()?.let { return it }
        }
        return null
    }

    /** Progress cards worth playing without a plan. */
    private fun progress(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove? {
        val ck = state.ck!!
        val soon = ck.barbarians <= 4
        val plays = legal.filterIsInstance<PlayProgress>()
        fun kindOf(play: PlayProgress) = ck.progressHands[seat].first { it.id == play.card }.kind
        fun first(kind: ProgressType) = plays.firstOrNull { kindOf(it) == kind }

        first(ProgressType.IRRIGATION)?.let { return it }
        first(ProgressType.MINING)?.let { return it }
        first(ProgressType.ENGINEER)?.let { return it }
        first(ProgressType.SMITH)?.let { return it }
        first(ProgressType.WEDDING)?.let { return it }
        if (soon) first(ProgressType.WARLORD)?.let { return it }

        plays.filter { kindOf(it) == ProgressType.MASTER_MERCHANT }
            .maxByOrNull { play -> play.goods.orEmpty().sumOf { worth(state, seat, it) } }
            ?.let { return it }

        first(ProgressType.SPY)?.let { return it }
        first(ProgressType.BISHOP)?.let { return it }

        if (legal.filterIsInstance<BuildRoad>().size >= 2) first(ProgressType.ROAD_BUILDING)?.let { return it }

        // Crane: only when it makes the difference to an improvement.
        first(ProgressType.CRANE)?.let { crane ->
            val helps = Track.entries.any { track ->
                val level = CatanCk.improvement(state, seat, track)
                val have = ck.commodities[seat][track.commodity] ?: 0
                level < IMPROVEMENT_MAX && have == level // one short of the next level's price
            }
            if (helps) return crane
        }

        // Saboteur: when someone level or ahead is sitting on a pile.
        first(ProgressType.SABOTEUR)?.let { saboteur ->
            val vp = CatanRules.publicVictoryPoints(state)
            val pile = (0 until state.playerCount).filter { it != seat && vp[it] >= vp[seat] }
                .sumOf { CatanCk.goodsCount(state, it) / 2 }
            if (pile >= 4) return saboteur
        }

        // Monopolies: only when the table is holding a pile of it.
        plays.filter { kindOf(it) == ProgressType.RESOURCE_MONOPOLY || kindOf(it) == ProgressType.TRADE_MONOPOLY }
            .maxByOrNull { held(state, seat, it.good!!) }
            ?.let { best ->
                val each = if (kindOf(best) == ProgressType.RESOURCE_MONOPOLY) 2 else 1
                val take = (0 until state.playerCount).filter { it != seat }
                    .sumOf { minOf(each, CatanCk.goodsOf(state, it)[best.good!!] ?: 0) }
                if (take >= 3) return best
            }

        // The merchant, on the best hex beside a building of ours.
        plays.filter { kindOf(it) == ProgressType.MERCHANT }
            .maxByOrNull { play ->
                val hex = play.hexA!!
                CatanBoard.numberOdds(state.numbers[hex]).toDouble()
            }?.let { return it }

        // A commercial harbour turns spare resources into commodities.
        plays.filter { kindOf(it) == ProgressType.COMMERCIAL_HARBOR }
            .maxByOrNull { held(state, seat, it.good!!) }
            ?.let { if (held(state, seat, it.good!!) >= 2) return it }

        return null
    }

    private fun kindOf(state: CatanState, seat: Int, play: PlayProgress): ProgressType =
        state.ck!!.progressHands[seat].first { it.id == play.card }.kind

    /** What a building on [vertex] would draw, by the odds of its hexes and what the seat wants. */
    private fun production(state: CatanState, vertex: Int): Double =
        CatanBoard.VERTEX_HEXES[vertex].sumOf { h ->
            val want = state.terrains[h].produces?.let { ai.want(it) } ?: 0.0
            want * CatanBoard.numberOdds(state.numbers[h]) / 36.0
        }

    private fun held(state: CatanState, seat: Int, good: Good): Int = CatanCk.goodsOf(state, seat)[good] ?: 0

    /** Whether the trade leaves a hand that can pay for a city, a settlement or an improvement. */
    private fun completes(state: CatanState, seat: Int, trade: GoodsBankTrade): Boolean {
        val hand = CatanCk.goodsOf(state, seat).toMutableMap()
        hand[trade.give] = (hand[trade.give] ?: 0) - CatanCk.bankRatio(state, seat, trade.give)
        hand[trade.get] = (hand[trade.get] ?: 0) + 1
        fun covers(cost: Map<Resource, Int>) = cost.all { (r, n) -> (hand[Good.of(r)] ?: 0) >= n }
        if (covers(CatanRules.CITY_COST) || covers(CatanRules.SETTLEMENT_COST)) return true
        return Track.entries.any { track ->
            val level = CatanCk.improvement(state, seat, track)
            level < IMPROVEMENT_MAX &&
                (hand[Good.of(track.commodity)] ?: 0) >= level + 1 &&
                (state.ck!!.commodities[seat][track.commodity] ?: 0) < level + 1
        }
    }

    private fun chooseFreeRoad(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove =
        legal.filterIsInstance<BuildRoad>()
            .filter { ai.roadValue(state, it) > 0.05 }
            .maxByOrNull { ai.roadValue(state, it) }
            ?: legal.firstOrNull { it is EndFreeRoads }
            ?: legal.first()

    private fun chooseResponse(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val decline = legal.first { it is DeclineTrade }
        val accept = legal.firstOrNull { it is AcceptTrade } ?: return decline
        val offer = state.ck?.goodsOffer
        if (offer != null) {
            val incoming = offer.give.sumOf { worth(state, seat, it) }
            val outgoing = offer.get.sumOf { worth(state, seat, it) }
            return if (incoming > outgoing) accept else decline
        }
        val plain = state.pendingTrade ?: return decline
        val incoming = plain.give.sumOf { ai.want(it) }
        val outgoing = plain.get.sumOf { ai.want(it) }
        return if (incoming > outgoing) accept else decline
    }

    /** Counters to a human's... the AI never makes an offer, so this only guards the phase: take none. */
    private fun chooseCounter(state: CatanState, legal: List<CatanMove>): CatanMove =
        legal.firstOrNull { it is DismissCounters } ?: legal.first()

    // -----------------------------------------------------------------------
    // Valuations
    // -----------------------------------------------------------------------

    /** What a card is worth to this seat: resources as the base AI sees them, commodities by what they buy. */
    private fun worth(state: CatanState, seat: Int, good: Good): Double =
        good.resource?.let { ai.want(it) } ?: when (good) {
            Good.PAPER -> 0.95
            Good.COIN -> 0.9
            else -> 0.85
        }

    /** Which track to lean toward when two are level: politics for the knights, then science. */
    private fun trackLean(track: Track): Int = when (track) {
        Track.POLITICS -> 2
        Track.SCIENCE -> 1
        Track.TRADE -> 0
    }

    private fun cardWorth(kind: ProgressType): Double = when (kind) {
        ProgressType.INVENTOR, ProgressType.ALCHEMIST, ProgressType.DIPLOMAT,
        ProgressType.DESERTER, ProgressType.INTRIGUE, ProgressType.MERCHANT_FLEET,
        -> 0.0

        ProgressType.MERCHANT, ProgressType.COMMERCIAL_HARBOR, ProgressType.CRANE -> 0.5
        else -> 1.0
    }
}
