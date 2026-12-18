package org.prolibertate.games.game.catan

import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import kotlin.math.pow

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
 *
 * Each seat's [AiProfiles] entry shapes how it plays. The default profile
 * (medium, balanced) is the AI described above. Easy settles for worse
 * spots, trades and builds, now and then ends its turn early, and takes
 * slightly bad trades. Hard weighs setup spots by balance and port synergy,
 * values cards by what its next build is missing, races for Longest Road,
 * keeps the robber off its own hexes and off the table's non-leaders, and
 * is choosier about whom it trades with. Style nudges the tradeoffs: bold
 * seats expand, cautious seats spend down before a seven can bite, spiteful
 * seats go after the leader.
 */
class CatanAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) : GameAi<CatanState, CatanMove> {

    /** Plays the Cities & Knights tables; this class keeps the base game. */
    private val ck = CatanCkAi(this, profiles)

    /** Plays Traders & Barbarians phases and actions. */
    private val tb = CatanTbAi(this, profiles)

    override fun chooseMove(state: CatanState, seat: Int, legal: List<CatanMove>): CatanMove {
        val profile = profiles.of(seat)
        require(legal.isNotEmpty() || state.phase == CatanPhase.PLAYING) {
            "No legal move for seat $seat"
        }
        if (state.isCk) return ck.choose(state, seat, legal)
        return when (state.phase) {
            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND ->
                chooseSetup(state, seat, legal.filterIsInstance<SetupPlace>(), profile)

            CatanPhase.AWAIT_ROLL -> legal.first { it is RollDice }

            // Gold: take what the seat wants most.
            CatanPhase.GOLD -> chooseGold(state, seat, legal, profile)

            CatanPhase.DISCARDING -> chooseDiscard(state, seat, legal.filterIsInstance<Discard>(), profile)

            CatanPhase.ROBBER -> {
                val robbers = legal.filterIsInstance<MoveRobber>()
                if (robbers.isEmpty() && state.isTb) {
                    tb.choosePhaseMove(state, seat, legal)
                } else {
                    chooseRobber(state, seat, robbers, profile)
                }
            }

            CatanPhase.FREE_ROADS -> chooseFreeRoad(state, seat, legal, profile)

            CatanPhase.TRADE_PENDING -> chooseResponse(state, seat, legal, profile)

            CatanPhase.TRADE_COUNTERS -> chooseCounter(state, seat, legal, profile)

            CatanPhase.PLAYING -> choosePlaying(state, seat, legal, profile)

            CatanPhase.TB_CARAVAN_BID,
            CatanPhase.TB_CARAVAN_PLACE,
            CatanPhase.TB_NEUTRAL_PLACE,
            CatanPhase.TB_FORCED_TRADE,
            CatanPhase.TB_WAGON_MOVE,
            CatanPhase.TB_KNIGHT_MOVE,
            CatanPhase.TB_EVENT_CHOICE,
            -> tb.choosePhaseMove(state, seat, legal)

            CatanPhase.CHORE, CatanPhase.GAME_OVER -> legal.firstOrNull()
                ?: error("Nothing to choose in phase ${state.phase}")
        }
    }

    // -----------------------------------------------------------------------
    // Setup
    // -----------------------------------------------------------------------

    internal fun chooseSetup(
        state: CatanState,
        seat: Int,
        places: List<SetupPlace>,
        profile: AiProfile = AiProfile.DEFAULT,
    ): SetupPlace {
        require(places.isNotEmpty()) { "No legal settlement placement" }
        // A bold seat cares more where its road leads; a cautious one less.
        val direction = 0.25 + 0.1 * profile.style.boldness
        return when (profile.level) {
            // Easy looks only at the spot itself, and sometimes settles for the runner-up.
            AiLevel.EASY -> profile.pick(places.sortedByDescending { spotValue(state, it.vertex) })

            AiLevel.HARD -> places.maxByOrNull { place ->
                hardSpot(state, seat, place.vertex) + direction * placeDirection(state, place)
            } ?: places.first()

            AiLevel.MEDIUM -> places.maxByOrNull { place ->
                spotValue(state, place.vertex) + direction * placeDirection(state, place)
            } ?: places.first()
        }
    }

    /**
     * A spot as a seat that plans would see it: the plain production value,
     * plus resources the seat does not yet draw, less piling onto one it
     * already has plenty of, and ports worth what the seat will produce to
     * trade through them.
     */
    internal fun hardSpot(state: CatanState, seat: Int, vertex: Int): Double {
        if (state.buildings[vertex] != null) return -1.0
        val topo = state.topo
        val owned = HashMap<Resource, Double>()
        for (v in state.buildings.indices) {
            val b = state.buildings[v] ?: continue
            if (b.owner != seat) continue
            val mult = if (b.type == BuildingType.CITY) 2.0 else 1.0
            for (h in topo.VERTEX_HEXES[v]) {
                val res = state.terrains[h].produces ?: continue
                owned[res] = (owned[res] ?: 0.0) + mult * CatanBoard.numberOdds(state.numbers[h]) / 36.0
            }
        }
        val here = HashMap<Resource, Double>()
        for (h in topo.VERTEX_HEXES[vertex]) {
            val res = state.terrains[h].produces ?: continue
            here[res] = (here[res] ?: 0.0) + CatanBoard.numberOdds(state.numbers[h]) / 36.0
        }
        var value = spotValue(state, vertex)
        value += 0.15 * here.keys.count { (owned[it] ?: 0.0) <= 0.0 }
        for ((res, p) in here) {
            if ((owned[res] ?: 0.0) > 0.15) value -= 0.3 * p
        }
        val total = owned.values.sum() + here.values.sum()
        for (e in topo.VERTEX_EDGES[vertex]) {
            val port = state.ports.firstOrNull { it.edge == e } ?: continue
            value += if (port.resource == null) {
                0.05 + 0.15 * total
            } else {
                0.9 * ((owned[port.resource] ?: 0.0) + (here[port.resource] ?: 0.0))
            }
        }
        return value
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

    private fun chooseDiscard(
        state: CatanState,
        seat: Int,
        discards: List<Discard>,
        profile: AiProfile,
    ): Discard {
        require(discards.isNotEmpty()) { "No legal discard" }
        // Throw away what it wants least; grain and ore are the city, wool
        // is mostly a dev-card tax.
        return when (profile.level) {
            AiLevel.EASY -> profile.pick(discards.sortedBy { d -> d.cards.sumOf { want(it) } })

            // Keep the hand that is closest to paying for something.
            AiLevel.HARD -> {
                val hand = state.resources[seat]
                discards.maxByOrNull { d ->
                    val left = hand.toMutableMap()
                    for (c in d.cards) left[c] = (left[c] ?: 0) - 1
                    progress(left) - 0.01 * d.cards.sumOf { want(it) }
                } ?: discards.first()
            }

            AiLevel.MEDIUM -> discards.minByOrNull { discard ->
                discard.cards.sumOf { want(it) }
            } ?: discards.first()
        }
    }

    /** How close a hand is to the nearest of the things worth buying, a card count over a price, plus one if it pays. */
    private fun progress(hand: Map<Resource, Int>): Double = SHOPPING.maxOf { cost ->
        val have = cost.entries.sumOf { (r, n) -> minOf(maxOf(hand[r] ?: 0, 0), n) }
        have.toDouble() / cost.values.sum() + if (covers(hand, cost)) 1.0 else 0.0
    }

    internal fun chooseGold(state: CatanState, seat: Int, legal: List<CatanMove>, profile: AiProfile): CatanMove {
        val picks = legal.filterIsInstance<PickGold>()
        if (picks.isEmpty()) return legal.first()
        return when (profile.level) {
            AiLevel.EASY -> profile.pick(picks.sortedByDescending { p -> p.cards.sumOf { want(it) } })
            AiLevel.HARD -> picks.maxByOrNull { p -> p.cards.sumOf { need(state, seat, it) } } ?: picks.first()
            AiLevel.MEDIUM -> picks.maxByOrNull { pick -> pick.cards.sumOf { want(it) } } ?: legal.first()
        }
    }

    private fun chooseRobber(
        state: CatanState,
        seat: Int,
        moves: List<MoveRobber>,
        profile: AiProfile,
    ): MoveRobber {
        require(moves.isNotEmpty()) { "No legal robber move" }
        val points = CatanRules.publicVictoryPoints(state)
        val hard = profile.level == AiLevel.HARD
        val spite = profile.style.spite
        val leader = (0 until state.playerCount).filter { it != seat }.maxByOrNull { points[it] }
        val victimWeight = 0.3 + 0.1 * profile.style.boldness
        fun score(move: MoveRobber): Double {
            val hex = state.topo.hexIndex.getValue(move.hex)
            var score = 0.0
            for (v in state.topo.HEX_CORNERS[hex]) {
                val building = state.buildings[v] ?: continue
                val worth = if (building.type == BuildingType.CITY) 2 else 1
                val raw = worth * CatanBoard.numberOdds(state.numbers[hex])
                if (building.owner == seat) {
                    // A hard seat will not sit the robber on its own income.
                    if (hard) score -= 0.8 * raw / 36.0
                    continue
                }
                score += raw / 36.0
                if (building.owner == leader) score += spite * raw / 36.0
            }
            if (move.victim != null) {
                val cards = state.resourceCount(move.victim)
                if (!hard || cards > 0) {
                    score += 0.15 * cards + victimWeight * points[move.victim]
                    if (move.victim == leader) score += 0.4 * spite
                }
            }
            return score
        }
        return if (profile.level == AiLevel.EASY) {
            profile.pick(moves.sortedByDescending { score(it) })
        } else {
            moves.maxByOrNull { score(it) } ?: moves.first()
        }
    }

    // -----------------------------------------------------------------------
    // The main phase
    // -----------------------------------------------------------------------

    private fun choosePlaying(state: CatanState, seat: Int, legal: List<CatanMove>, profile: AiProfile): CatanMove {
        val easy = profile.level == AiLevel.EASY
        val hard = profile.level == AiLevel.HARD
        val boldness = profile.style.boldness
        val endTurn = legal.lastOrNull { it is EndTurn } ?: legal.first()

        // Easy loses the thread now and then and just passes.
        if (easy && profile.slips() && profile.random.nextBoolean()) return endTurn

        val cities = legal.filterIsInstance<BuildCity>()
        val settlements = legal.filterIsInstance<BuildSettlement>()
        if (hard && (cities.isNotEmpty() || settlements.isNotEmpty())) {
            // A city doubles what the seat has; a settlement spreads it and
            // takes a spot nobody else will. Bold seats lean to the spread.
            val city = cities.maxByOrNull { spotValue(state, it.vertex) }
            val settlement = settlements.maxByOrNull { hardSpot(state, seat, it.vertex) }
            val cityScore = if (city != null) spotValue(state, city.vertex) + 0.15 else Double.NEGATIVE_INFINITY
            val settleScore = if (settlement != null) {
                hardSpot(state, seat, settlement.vertex) + 0.3 + 0.1 * boldness
            } else {
                Double.NEGATIVE_INFINITY
            }
            if (city != null && cityScore >= settleScore) return city
            if (settlement != null) return settlement
        } else {
            // A city doubles the best production the seat already owns.
            pickBest(cities, profile) { spotValue(state, it.vertex) }?.let { return it }

            pickBest(settlements, profile) { spotValue(state, it.vertex) }?.let { return it }
        }

        // A raid on a fortress, or the next stage of a wonder, beats a card.
        legal.filterIsInstance<RaidFortress>().firstOrNull()?.let { return it }
        legal.filterIsInstance<DigCanal>().firstOrNull()?.let { return it }
        legal.filterIsInstance<BuildWonder>().firstOrNull()?.let { return it }

        if (state.isTb && !(easy && profile.slips())) {
            tb.choosePlayingAction(state, seat, legal)?.let { return it }
        }

        // Seafarers: a ship toward an island nobody has landed on is worth more than a card.
        legal.filterIsInstance<BuildShip>()
            .filter { shipValue(state, seat, it.edge) > 0.5 }
            .maxByOrNull { shipValue(state, seat, it.edge) }
            ?.let { return it }

        // A knight is worth playing whenever one is playable: it blocks an
        // opponent's best hex and marches toward Largest Army.
        if (!(easy && profile.slips())) {
            legal.filterIsInstance<PlayKnight>().firstOrNull()?.let { return it }
        }

        if (!(easy && profile.slips())) {
            yearOfPlenty(state, seat, legal, profile)?.let { return it }

            monopoly(state, legal)?.let { return it }
        }

        // Road Building is worth two free segments whenever there is
        // somewhere to put them.
        if (legal.filterIsInstance<PlayRoadBuilding>().isNotEmpty() &&
            legal.filterIsInstance<BuildRoad>().size >= 2
        ) {
            return legal.filterIsInstance<PlayRoadBuilding>().first()
        }

        // Hard seat in a Longest Road race puts the road down before spending on cards.
        val roadThreshold = 0.1 - 0.04 * boldness
        if (hard && roadRace(state, seat)) {
            legal.filterIsInstance<BuildRoad>()
                .maxByOrNull { roadValue(state, it) }
                ?.let { return it }
        }

        legal.filterIsInstance<BuyDevCard>().firstOrNull()?.let { return it }

        // Seafarers: a ship that heads for a settlement spot worth having.
        legal.filterIsInstance<BuildShip>()
            .filter { shipValue(state, seat, it.edge) > 0.15 }
            .maxByOrNull { shipValue(state, seat, it.edge) }
            ?.let { return it }

        // A paid road only when it reaches toward a spot worth settling.
        legal.filterIsInstance<BuildRoad>()
            .filter { roadValue(state, it) > roadThreshold }
            .maxByOrNull { roadValue(state, it) }
            ?.let { return it }

        // A bank trade only when it completes a build this turn; trading
        // four for one on spec is how hands evaporate.
        legal.filterIsInstance<MaritimeTrade>()
            .filter { completesBuild(state, seat, it) }
            .maxByOrNull { CatanRules.bestPortRatio(state, seat, it.give) * -1.0 }
            ?.let { return it }

        if (hard) {
            // Pile of one card, short of another: convert before it is stuck in hand.
            legal.filterIsInstance<MaritimeTrade>()
                .filter { surplusTrade(state, seat, it) }
                .minByOrNull { CatanRules.bestPortRatio(state, seat, it.give) }
                ?.let { return it }
        }

        // Stay under the seven: a cautious (or careful) seat sells down a big hand.
        if ((hard || boldness < 0) && state.resourceCount(seat) > DISCARD_LIMIT) {
            legal.filterIsInstance<MaritimeTrade>()
                .maxByOrNull { t ->
                    (state.resources[seat][t.give] ?: 0) * 10.0 -
                        CatanRules.bestPortRatio(state, seat, t.give) * 3.0 + need(state, seat, t.get)
                }
                ?.let { return it }
        }

        if (!(easy && profile.slips())) {
            offer(state, seat, profile)?.let { return it }
        }

        return endTurn
    }

    /** Picks the best of [items] by [score]; easy sometimes takes a near miss. */
    private fun <T> pickBest(items: List<T>, profile: AiProfile, score: (T) -> Double): T? {
        if (items.isEmpty()) return null
        if (profile.level != AiLevel.EASY) return items.maxByOrNull(score)
        return profile.pick(items.sortedByDescending(score))
    }

    /** The cheapest things worth saving for, as the shopping list a hard seat weighs hands against. */
    private val SHOPPING = listOf(
        CatanRules.CITY_COST,
        CatanRules.SETTLEMENT_COST,
        CatanRules.DEV_COST,
        CatanRules.ROAD_COST,
    )

    /** The shopping list entry the hand is closest to paying for, among a city, a settlement and a card. */
    private fun nearestTarget(hand: Map<Resource, Int>): Map<Resource, Int> =
        listOf(CatanRules.CITY_COST, CatanRules.SETTLEMENT_COST, CatanRules.DEV_COST)
            .minByOrNull { cost -> cost.entries.sumOf { (r, n) -> maxOf(0, n - (hand[r] ?: 0)) } }
            ?: CatanRules.CITY_COST

    /** What one card of [res] is worth to this seat right now: more if the next build lacks it, less if it is piled up. */
    private fun need(state: CatanState, seat: Int, res: Resource): Double {
        val hand = state.resources[seat]
        var v = want(res)
        if ((hand[res] ?: 0) < (nearestTarget(hand)[res] ?: 0)) v += 0.6
        if ((hand[res] ?: 0) >= 4) v -= 0.4
        return v
    }

    /** Whether this bank trade turns a pile (beyond any price) into a card the next build lacks. */
    private fun surplusTrade(state: CatanState, seat: Int, move: MaritimeTrade): Boolean {
        val hand = state.resources[seat]
        val ratio = CatanRules.bestPortRatio(state, seat, move.give)
        val keep = SHOPPING.maxOf { it[move.give] ?: 0 }
        val target = nearestTarget(hand)
        return (hand[move.give] ?: 0) - keep >= ratio &&
            (hand[move.get] ?: 0) < (target[move.get] ?: 0)
    }

    /** Whether [seat] is in the hunt for Longest Road: close enough to the holder, or the road is unclaimed. */
    private fun roadRace(state: CatanState, seat: Int): Boolean {
        val holder = state.longestRoadOwner
        if (holder == seat) return false
        val mine = CatanRules.longestRoadFor(state, seat)
        if (mine < 3) return false
        return holder == null || mine + 1 >= CatanRules.longestRoadFor(state, holder)
    }

    /** The opponent with the most public points, if any. */
    private fun leaderOf(state: CatanState, seat: Int): Int? {
        val points = CatanRules.publicVictoryPoints(state)
        return (0 until state.playerCount).filter { it != seat }.maxByOrNull { points[it] }
    }

    /** Year of Plenty: two of whatever the nearest build is shortest of. */
    private fun yearOfPlenty(state: CatanState, seat: Int, legal: List<CatanMove>, profile: AiProfile): PlayYearOfPlenty? {
        val takes = legal.filterIsInstance<PlayYearOfPlenty>()
        if (takes.isEmpty()) return null
        val shortage = shortage(state) ?: return null
        if (profile.level == AiLevel.HARD) {
            return takes.maxByOrNull { take -> take.take.sumOf { need(state, seat, it) } }
        }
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
    private fun offer(state: CatanState, seat: Int, profile: AiProfile): OfferTrade? {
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
            val holders = (0 until state.playerCount)
                .filter { it != seat }
                .filter { (state.resources[it][need] ?: 0) > 0 }
            val target = (if (profile.level == AiLevel.HARD) {
                // Do not feed the leader when someone else can make the swap.
                val points = CatanRules.publicVictoryPoints(state)
                holders.maxByOrNull { (state.resources[it][need] ?: 0) - 0.5 * points[it] }
            } else {
                holders.maxByOrNull { state.resources[it][need] ?: 0 }
            }) ?: continue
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

    private fun chooseFreeRoad(state: CatanState, seat: Int, legal: List<CatanMove>, profile: AiProfile): CatanMove {
        val roads = legal.filterIsInstance<BuildRoad>().filter { roadValue(state, it) > 0.05 }
        val road = if (profile.level == AiLevel.EASY) {
            profile.pick(roads.sortedByDescending { roadValue(state, it) }.ifEmpty { return freeRoadFallback(legal) })
        } else {
            roads.maxByOrNull { roadValue(state, it) }
        }
        return road ?: freeRoadFallback(legal)
    }

    private fun freeRoadFallback(legal: List<CatanMove>): CatanMove =
        legal.firstOrNull { it is EndFreeRoads }
            ?: legal.filterIsInstance<BuildRoad>().firstOrNull()
            ?: legal.first()

    /**
     * How much extra the incoming cards must be worth to take a swap: nothing
     * for the standard seat, a hard or spiteful seat wants more from the
     * table's leader, and an easy seat is not too fussy.
     */
    private fun tradeMargin(state: CatanState, seat: Int, other: Int, profile: AiProfile): Double {
        var margin = 0.0
        if (profile.level == AiLevel.EASY) margin -= 0.6
        val leader = leaderOf(state, seat)
        if (leader != null && other == leader) {
            if (profile.level == AiLevel.HARD) margin += 0.4
            margin += 0.5 * profile.style.spite
        }
        return margin
    }

    private fun tradeValue(state: CatanState, seat: Int, res: Resource, profile: AiProfile): Double =
        if (profile.level == AiLevel.HARD) need(state, seat, res) else want(res)

    private fun chooseResponse(state: CatanState, seat: Int, legal: List<CatanMove>, profile: AiProfile): CatanMove {
        val accept = legal.filterIsInstance<AcceptTrade>().firstOrNull()
        val offer = state.pendingTrade
        if (accept == null || offer == null) return legal.first { it is DeclineTrade }
        // Accept when what arrives (the offerer's give) is worth more than what
        // leaves (the offerer's get): a mild table, not a shark.
        val incoming = offer.give.sumOf { tradeValue(state, seat, it, profile) }
        val outgoing = offer.get.sumOf { tradeValue(state, seat, it, profile) }
        return if (incoming > outgoing + tradeMargin(state, seat, offer.by, profile)) {
            accept
        } else {
            legal.first { it is DeclineTrade }
        }
    }

    /**
     * Picks the counter-offer that gains the most by the same valuation, or
     * turns them all down. The AI never counters itself: it only answers.
     */
    private fun chooseCounter(state: CatanState, seat: Int, legal: List<CatanMove>, profile: AiProfile): CatanMove {
        val offer = state.pendingTrade ?: return legal.first()
        fun gain(c: TradeCounter) = c.give.sumOf { tradeValue(state, seat, it, profile) } -
            c.get.sumOf { tradeValue(state, seat, it, profile) }
        val best = legal.filterIsInstance<AcceptCounter>()
            .map { choice -> choice to offer.counters.first { it.by == choice.seat } }
            .maxByOrNull { (_, c) -> gain(c) }
        if (best != null) {
            val (choice, c) = best
            if (c.give.sumOf { tradeValue(state, seat, it, profile) } >
                c.get.sumOf { tradeValue(state, seat, it, profile) } + tradeMargin(state, seat, c.by, profile)
            ) {
                return choice
            }
        }
        return legal.first { it is DismissCounters }
    }

    // -----------------------------------------------------------------------
    // Valuations
    // -----------------------------------------------------------------------

    /** What a seat would think of building on [vertex]: production and ports. */
    /** What a spot beside a cloth village or an unclaimed tribe chip is worth beyond its cards. */
    private fun scenarioLure(state: CatanState, vertex: Int): Double {
        // The Harbormaster: a town on a harbour is a point toward a title worth two.
        if (CatanRules.harbormasterGame(state) &&
            state.topo.VERTEX_EDGES[vertex].any { e -> state.ports.any { it.edge == e } }
        ) return HARBOR_LURE
        val sea = state.sea ?: return 0.0
        var lure = 0.0
        for (h in state.topo.VERTEX_HEXES[vertex]) {
            // A cloth token is a quarter-point, rolled as often as its number comes up.
            if (state.terrains[h] == Terrain.VILLAGE && sea.villageCloth.getOrElse(h) { 0 } > 0) {
                lure += CatanBoard.numberOdds(state.numbers[h]) / 36.0 * CLOTH_WORTH
            }
            // An unfinished canal tile is a place to dig: points now, grain land later.
            if (sea.canalNumbers.getOrElse(h) { 0 } != 0 && state.terrains[h] == Terrain.DESERT) lure += CANAL_LURE
            if (sea.chips.getOrNull(h).let { it != null && it != TribeChip.NONE }) lure += CHIP_LURE
        }
        return lure
    }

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
        value += scenarioLure(state, vertex)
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
                // Fog is worth a look: a card on arrival, and land to settle that nobody has seen.
                if (topo.VERTEX_HEXES[v].any { state.terrains[it] == Terrain.FOG }) best = maxOf(best, FOG_LURE * 0.85.pow(depth.toDouble()))
                // A fortress is worth a raid once a ship lies beside it.
                if (sea.fortress.isNotEmpty() && topo.VERTEX_EDGES[v].any { e ->
                        topo.edgeSea[e] && topo.EDGE_HEXES[e].any { sea.fortress.getOrElse(it) { 0 } > 0 }
                    }
                ) best = maxOf(best, FORT_LURE * 0.85.pow(depth.toDouble()))
                if (CatanRules.vertexOpenForSettlement(state, v)) {
                    val island = topo.vertexIsland[v]
                    val fresh = island >= 0 && !sea.isStart(island) && sea.islandBonus[island] == NO_PLAYER
                    val value = (spotValue(state, v) + if (fresh) 0.5 else 0.0) * 0.85.pow(depth.toDouble())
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

    private companion object {
        /** A seven makes a seat holding more than this discard half. */
        const val DISCARD_LIMIT = 7

        /** What a ship end beside undiscovered land is worth, on the scale of [spotValue]. */
        const val FOG_LURE = 0.6
        const val FORT_LURE = 1.2
        const val CLOTH_WORTH = 2.5
        const val CHIP_LURE = 0.5
        const val CANAL_LURE = 0.6
        const val HARBOR_LURE = 0.5
    }
}
