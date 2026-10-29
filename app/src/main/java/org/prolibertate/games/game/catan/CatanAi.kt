package org.prolibertate.games.game.catan

import org.prolibertate.games.game.engine.GameAi

/**
 * A heuristic Catan opponent.
 *
 * It plays a legal, mildly strategic game: it settles on the best-producing
 * intersections it can reach, raises cities, chases Largest Army with its
 * knights, spends its progress cards when they complete something, trades
 * its surplus to the bank or the table to close a one-card gap, and robs
 * whoever is winning.
 *
 * Honesty is a design constraint, not an accident: this runs on the host,
 * where the authoritative state is fully visible. It reads only public
 * information — terrain, numbers, buildings, roads, resource counts,
 * dev-card counts, knights played — plus its own hand, and never looks
 * into the deck, another seat's development cards, or the seed beyond the
 * roll the rules derive from it.
 */
class CatanAi : GameAi<CatanState, CatanMove> {

    /** Plays the Cities & Knights tables; this class keeps the base game. */
    private val ck = CatanCkAi(this)

    override fun chooseMove(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        require(legal.isNotEmpty() || state.phase == CatanPhase.PLAYING) {
            "No legal move for seat $seat"
        }
        if (state.isCk) return ck.choose(state, seat, legal)
        return when (state.phase) {
            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND ->
                chooseSetup(state, seat, legal.filterIsInstance<SetupPlace>())

            CatanPhase.AWAIT_ROLL -> legal.first { it is RollDice }

            // Gold: take what the seat wants most.
            CatanPhase.GOLD -> legal.filterIsInstance<PickGold>().maxByOrNull { pick ->
                pick.cards.sumOf { want(it) }
            } ?: legal.first()

            CatanPhase.DISCARDING -> chooseDiscard(state, seat, legal.filterIsInstance<Discard>())

            CatanPhase.ROBBER -> chooseRobber(state, seat, legal.filterIsInstance<MoveRobber>())

            CatanPhase.FREE_ROADS -> chooseFreeRoad(state, seat, legal)

            CatanPhase.TRADE_PENDING -> chooseResponse(state, seat, legal)

            CatanPhase.TRADE_COUNTERS -> chooseCounter(state, legal)

            CatanPhase.PLAYING -> choosePlaying(state, seat, legal)

            CatanPhase.CHORE, CatanPhase.GAME_OVER -> legal.firstOrNull()
                ?: error("Nothing to choose in phase ${state.phase}")
        }
    }

    // -----------------------------------------------------------------------
    // Setup
    // -----------------------------------------------------------------------

    internal fun chooseSetup(state: CatanState, seat: Int, places: List<SetupPlace>): SetupPlace {
        require(places.isNotEmpty()) { "No legal settlement placement" }
        return places.maxByOrNull { place ->
            spotValue(state, place.vertex) +
                0.25 * placeDirection(state, place)
        } ?: places.first()
    }

    /**
     * Where the setup road points: the best settlement spot two edges out
     * through the far end of the road. The vertex next to the new
     * settlement can never hold one (the distance rule), so what a road is
     * worth is what it reaches past it.
     */
    private fun placeDirection(state: CatanState, place: SetupPlace): Double {
        val topo = state.topo
        val far = topo.otherEnd(place.edge, place.vertex)
        return topo.VERTEX_NEIGHBORS[far]
            .filter { it != place.vertex && it !in topo.VERTEX_NEIGHBORS[place.vertex] }
            .maxOfOrNull { spotValue(state, it) }
            ?: 0.0
    }

    // -----------------------------------------------------------------------
    // Dice, discards and the robber
    // -----------------------------------------------------------------------

    private fun chooseDiscard(state: CatanState, seat: Int, discards: List<Discard>): Discard {
        require(discards.isNotEmpty()) { "No legal discard" }
        // Throw away what it wants least; grain and ore are the city, wool
        // is mostly a dev-card tax.
        return discards.minByOrNull { discard ->
            discard.cards.sumOf { want(it) }
        } ?: discards.first()
    }

    private fun chooseRobber(state: CatanState, seat: Int, moves: List<MoveRobber>): MoveRobber {
        require(moves.isNotEmpty()) { "No legal robber move" }
        val points = CatanRules.publicVictoryPoints(state)
        return moves.maxByOrNull { move ->
            val hex = state.topo.hexIndex.getValue(move.hex)
            var score = 0.0
            for (v in state.topo.HEX_CORNERS[hex]) {
                val building = state.buildings[v] ?: continue
                if (building.owner == seat) continue
                val worth = if (building.type == BuildingType.CITY) 2 else 1
                score += worth * CatanBoard.numberOdds(state.numbers[hex]) / 36.0
            }
            if (move.victim != null) {
                score += 0.15 * state.resourceCount(move.victim) +
                    0.3 * points[move.victim]
            }
            score
        } ?: moves.first()
    }

    // -----------------------------------------------------------------------
    // The main phase
    // -----------------------------------------------------------------------

    private fun choosePlaying(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        // A city doubles the best production the seat already owns.
        legal.filterIsInstance<BuildCity>().maxByOrNull {
            spotValue(state, it.vertex)
        }?.let { return it }

        legal.filterIsInstance<BuildSettlement>().maxByOrNull {
            spotValue(state, it.vertex)
        }?.let { return it }

        // Seafarers: a ship toward an island nobody has landed on is worth more than a card.
        legal.filterIsInstance<BuildShip>()
            .filter { shipValue(state, seat, it.edge) > 0.5 }
            .maxByOrNull { shipValue(state, seat, it.edge) }
            ?.let { return it }

        // A knight is worth playing whenever one is playable: it blocks an
        // opponent's best hex and marches toward Largest Army.
        legal.filterIsInstance<PlayKnight>().firstOrNull()?.let { return it }

        yearOfPlenty(state, legal)?.let { return it }

        monopoly(state, legal)?.let { return it }

        // Road Building is worth two free segments whenever there is
        // somewhere to put them.
        if (legal.filterIsInstance<PlayRoadBuilding>().isNotEmpty() &&
            legal.filterIsInstance<BuildRoad>().size >= 2
        ) {
            return legal.filterIsInstance<PlayRoadBuilding>().first()
        }

        legal.filterIsInstance<BuyDevCard>().firstOrNull()?.let { return it }

        // Seafarers: a ship that heads for a settlement spot worth having.
        legal.filterIsInstance<BuildShip>()
            .filter { shipValue(state, seat, it.edge) > 0.15 }
            .maxByOrNull { shipValue(state, seat, it.edge) }
            ?.let { return it }

        // A paid road only when it reaches toward a spot worth settling.
        legal.filterIsInstance<BuildRoad>()
            .filter { roadValue(state, it) > 0.1 }
            .maxByOrNull { roadValue(state, it) }
            ?.let { return it }

        // A bank trade only when it completes a build this turn; trading
        // four for one on spec is how hands evaporate.
        legal.filterIsInstance<MaritimeTrade>()
            .filter { completesBuild(state, seat, it) }
            .maxByOrNull { CatanRules.bestPortRatio(state, seat, it.give) * -1.0 }
            ?.let { return it }

        offer(state, seat)?.let { return it }

        return legal.lastOrNull { it is EndTurn } ?: legal.first()
    }

    /** Year of Plenty: two of whatever the nearest build is shortest of. */
    private fun yearOfPlenty(state: CatanState, legal: List<CatanMove>): PlayYearOfPlenty? {
        val takes = legal.filterIsInstance<PlayYearOfPlenty>()
        if (takes.isEmpty()) return null
        val shortage = shortage(state) ?: return null
        return takes.maxByOrNull { take ->
            take.take.count { it == shortage } * 2 + take.take.size
        }
    }

    /** Monopoly: declare the resource everyone else is hoarding, of the ones wanted. */
    private fun monopoly(state: CatanState, legal: List<CatanMove>): PlayMonopoly? {
        val plays = legal.filterIsInstance<PlayMonopoly>()
        if (plays.isEmpty()) return null
        val best = plays.maxByOrNull {
            19 - CatanRules.bankSupply(state, it.resource) + want(it.resource)
        } ?: return null
        // Only worth the card when the table is actually holding a pile.
        return if (19 - CatanRules.bankSupply(state, best.resource) >= 10) best else null
    }

    /** What the seat is shortest of for its next city, else its next settlement. */
    private fun shortage(state: CatanState): Resource? {
        val seat = state.turn
        val targets = listOf(CatanRules.CITY_COST, CatanRules.SETTLEMENT_COST)
        for (cost in targets) {
            val missing = cost.entries.filter { (res, need) ->
                (state.resources[seat][res] ?: 0) < need
            }
            if (missing.isNotEmpty()) {
                return missing.maxByOrNull { (res, need) -> need - (state.resources[seat][res] ?: 0) }?.key
            }
        }
        return null
    }

    private fun completesBuild(state: CatanState, seat: Int, move: MaritimeTrade): Boolean {
        val hand = state.resources[seat].toMutableMap()
        val ratio = CatanRules.bestPortRatio(state, seat, move.give)
        hand[move.give] = (hand[move.give] ?: 0) - ratio
        hand[move.get] = (hand[move.get] ?: 0) + 1
        return covers(hand, CatanRules.CITY_COST) || covers(hand, CatanRules.SETTLEMENT_COST)
    }

    private fun covers(hand: Map<Resource, Int>, cost: Map<Resource, Int>): Boolean =
        cost.all { (res, need) -> (hand[res] ?: 0) >= need }

    /**
     * A domestic offer for exactly the card that closes a build, paid for
     * with two of the surplus — offered to whoever visibly holds the most
     * of what is missing. Constructed rather than enumerated (see
     * [OfferTrade]), so it is checked against the rules before it is spoken.
     *
     * At most one offer a turn: a declined offer changes nothing, so
     * re-offering it would only bounce between the same two seats forever.
     */
    private fun offer(state: CatanState, seat: Int): OfferTrade? {
        if (offeredThisTurn(state, seat)) return null
        val seatHand = state.resources[seat]
        val builds = listOf(CatanRules.CITY_COST, CatanRules.SETTLEMENT_COST)
        for (cost in builds) {
            val missing = cost.entries.filter { (res, need) -> (seatHand[res] ?: 0) < need }
            if (missing.size != 1) continue
            val need = missing.first().key
            val surplus = Resource.entries
                .filter { it != need }
                .filter { (seatHand[it] ?: 0) > (cost[it] ?: 0) }
                .sortedByDescending { seatHand[it] ?: 0 }
            if (surplus.isEmpty()) continue
            val target = (0 until state.playerCount)
                .filter { it != seat }
                .filter { (state.resources[it][need] ?: 0) > 0 }
                .maxByOrNull { state.resources[it][need] ?: 0 }
                ?: continue
            val give = listOf(surplus.first(), surplus.first())
            val trade = OfferTrade(to = target, give = give, get = listOf(need))
            if (CatanRules.isLegalMove(state, seat, trade)) return trade
        }
        return null
    }

    /**
     * Whether [seat] has already put an offer on the table this turn, read
     * from the public log: the lines after this seat's last roll are this
     * turn's, and an offer can only be spoken on the offerer's own turn.
     */
    private fun offeredThisTurn(state: CatanState, seat: Int): Boolean {
        val sinceRoll = state.log
            .drop(state.log.indexOfLast { it.startsWith("Seat $seat rolls") } + 1)
        return sinceRoll.any { it.startsWith("Seat $seat offers") }
    }

    // -----------------------------------------------------------------------
    // Free roads and trade responses
    // -----------------------------------------------------------------------

    private fun chooseFreeRoad(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val roads = legal.filterIsInstance<BuildRoad>()
            .filter { roadValue(state, it) > 0.05 }
            .maxByOrNull { roadValue(state, it) }
        return roads ?: legal.firstOrNull { it is EndFreeRoads }
            ?: legal.filterIsInstance<BuildRoad>().firstOrNull()
            ?: legal.first()
    }

    private fun chooseResponse(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val accept = legal.filterIsInstance<AcceptTrade>().firstOrNull()
        val offer = state.pendingTrade
        if (accept == null || offer == null) return legal.first { it is DeclineTrade }
        // Accept when what arrives (the offerer's give) is worth more than what
        // leaves (the offerer's get): a mild table, not a shark.
        val incoming = offer.give.sumOf { want(it) }
        val outgoing = offer.get.sumOf { want(it) }
        return if (incoming > outgoing) accept else legal.first { it is DeclineTrade }
    }

    /**
     * Picks the counter-offer that gains the most by the same valuation, or
     * turns them all down. The AI never counters itself: it only answers.
     */
    private fun chooseCounter(state: CatanState, legal: List<CatanMove>): CatanMove {
        val offer = state.pendingTrade ?: return legal.first()
        val best = legal.filterIsInstance<AcceptCounter>()
            .map { choice -> choice to offer.counters.first { it.by == choice.seat } }
            .maxByOrNull { (_, c) -> c.give.sumOf { want(it) } - c.get.sumOf { want(it) } }
        if (best != null) {
            val (choice, c) = best
            if (c.give.sumOf { want(it) } > c.get.sumOf { want(it) }) return choice
        }
        return legal.first { it is DismissCounters }
    }

    // -----------------------------------------------------------------------
    // Valuations
    // -----------------------------------------------------------------------

    /** What a seat would think of building on [vertex]: production and ports. */
    internal fun spotValue(state: CatanState, vertex: Int): Double {
        if (state.buildings[vertex] != null) return -1.0
        var value = 0.0
        val kinds = mutableSetOf<Resource>()
        for (h in state.topo.VERTEX_HEXES[vertex]) {
            val resource = state.terrains[h].produces ?: continue
            value += CatanBoard.numberOdds(state.numbers[h]) / 36.0 * want(resource)
            kinds += resource
        }
        value += 0.12 * kinds.size // variety keeps a build plan alive
        for (e in state.topo.VERTEX_EDGES[vertex]) {
            val port = state.ports.firstOrNull { it.edge == e } ?: continue
            value += if (port.resource == null) 0.1 else 0.2
        }
        return value
    }

    /**
     * What a road on this edge leads to: the best settlement spot it brings
     * within reach, discounted for being one step further out.
     */
    internal fun roadValue(state: CatanState, move: BuildRoad): Double {
        var best = 0.0
        val (from, to) = state.topo.EDGE_VERTICES[move.edge]
        for (endpoint in listOf(from, to)) {
            for (near in state.topo.VERTEX_NEIGHBORS[endpoint]) {
                best = maxOf(best, spotValue(state, near) * 0.8)
            }
        }
        return best
    }

    /**
     * What a ship on [edge] is heading for: the best open settlement spot reachable by sea from
     * its far end (the end the fleet does not already hold), discounted by how far off it is,
     * with a bonus for an island nobody has landed on.
     */
    internal fun shipValue(state: CatanState, seat: Int, edge: Int): Double {
        val topo = state.topo
        val sea = state.sea ?: return 0.0
        val (a, b) = topo.EDGE_VERTICES[edge]
        fun held(v: Int): Boolean =
            state.buildings[v]?.owner == seat || topo.VERTEX_EDGES[v].any { sea.ships[it] == seat }
        val front = listOf(a, b).filter { !held(it) }.ifEmpty { return 0.0 }
        var best = 0.0
        val seen = mutableSetOf<Int>()
        var frontier = front
        var depth = 0
        while (frontier.isNotEmpty() && depth <= 5) {
            val next = mutableListOf<Int>()
            for (v in frontier) {
                if (!seen.add(v)) continue
                if (CatanRules.vertexOpenForSettlement(state, v)) {
                    val island = topo.vertexIsland[v]
                    val fresh = island >= 0 && island != sea.home && sea.islandBonus[island] == NO_PLAYER
                    val value = (spotValue(state, v) + if (fresh) 0.5 else 0.0) * Math.pow(0.85, depth.toDouble())
                    best = maxOf(best, value)
                }
                for (e in topo.VERTEX_EDGES[v]) {
                    if (!topo.edgeSea[e] || sea.ships[e] != NO_PLAYER) continue
                    next += topo.otherEnd(e, v)
                }
            }
            frontier = next
            depth++
        }
        return best
    }

    /** How much the AI wants to hold one card of [resource]. */
    internal fun want(resource: Resource): Double = when (resource) {
        Resource.ORE -> 1.20 // the city
        Resource.GRAIN -> 1.15 // the city and the dev cards
        Resource.LUMBER -> 1.0 // every road and settlement
        Resource.BRICK -> 0.95
        Resource.WOOL -> 0.85 // abundant and only half of a dev card
    }
}
