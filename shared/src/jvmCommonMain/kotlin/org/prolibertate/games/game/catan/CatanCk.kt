package org.prolibertate.games.game.catan

import kotlin.random.Random

/**
 * The Cities & Knights rules, as pure functions over [CatanState] with its
 * [CkState] present. [CatanRules] is the single entry point and calls in here
 * whenever the table plays this rule set; docs/RULES-catan-ck.md is the
 * human-readable statement of what is enforced.
 *
 * The shape of a turn is the base game's, with three additions:
 *
 *  - the **event die** rolls with the two number dice, and is resolved before
 *    production: a ship moves the barbarians one step nearer, a city gate lets
 *    players with that colour of improvement draw a progress card;
 *  - **commodities** (paper, cloth, coin) join the resources a hand holds, and
 *    cities on forest, pasture and mountains pay one of each;
 *  - **knights, walls and improvements** are bought with those cards.
 *
 * Whenever something needs an answer from somebody — a discard, a city to give
 * up, a progress card to hand over — it is queued as a [Chore] and the game
 * waits in [CatanPhase.CHORE] until the queue is empty, then resumes where
 * [CkState.back] says. That one mechanism carries every multi-seat decision.
 */
object CatanCk {

    // -----------------------------------------------------------------------
    // Constants the AI and the UI plan with
    // -----------------------------------------------------------------------

    /** Hiring a knight, and promoting one, each cost this. */
    val KNIGHT_COST: Map<Resource, Int> = mapOf(Resource.ORE to 1, Resource.WOOL to 1)

    /** Activating a knight costs a grain. */
    val ACTIVATE_COST: Map<Resource, Int> = mapOf(Resource.GRAIN to 1)

    val WALL_COST: Map<Resource, Int> = mapOf(Resource.BRICK to 2)

    /** What a Medicine card makes a city upgrade cost. */
    val MEDICINE_COST: Map<Resource, Int> = mapOf(Resource.GRAIN to 1, Resource.ORE to 2)

    /** Number tokens an Inventor may move (never the 2, 12, 6 or 8). */
    val INVENTOR_NUMBERS: Set<Int> = setOf(3, 4, 5, 9, 10, 11)

    // -----------------------------------------------------------------------
    // Set-up
    // -----------------------------------------------------------------------

    fun initial(options: CatanOptions, seed: Long): CkState {
        val n = options.playerCount
        var nextId = 0
        val decks = Track.entries.associateWith { track ->
            ProgressType.entries
                .filter { it.track == track }
                .flatMap { kind -> List(kind.copies) { kind } }
                .map { ProgressCard(nextId++, it) }
                .shuffled(Random(seed + 2 + track.ordinal))
        }
        return CkState(
            commodities = List(n) { Commodity.entries.associateWith { 0 } },
            improvements = List(n) { Track.entries.associateWith { 0 } },
            decks = decks,
            progressHands = List(n) { emptyList() },
            progressCounts = List(n) { 0 },
            progressVp = List(n) { 0 },
            defenderVp = List(n) { 0 },
        )
    }

    // -----------------------------------------------------------------------
    // Goods: resources and commodities together
    // -----------------------------------------------------------------------

    fun goodsOf(state: CatanState, seat: Int): Map<Good, Int> {
        val commodities = state.ck!!.commodities[seat]
        return Good.entries.associateWith { good ->
            good.resource?.let { state.resources[seat][it] }
                ?: good.commodity?.let { commodities[it] }
                ?: 0
        }
    }

    fun goodsCount(state: CatanState, seat: Int): Int = goodsOf(state, seat).values.sum()

    fun goodsList(state: CatanState, seat: Int): List<Good> =
        goodsOf(state, seat).flatMap { (good, n) -> List(n) { good } }

    fun holds(state: CatanState, seat: Int, cards: List<Good>): Boolean {
        val have = goodsOf(state, seat)
        return countGoods(cards).all { (good, n) -> (have[good] ?: 0) >= n }
    }

    fun countGoods(cards: List<Good>): Map<Good, Int> = cards.groupingBy { it }.eachCount()

    /** The bank's remaining cards of [good]: what no player holds. */
    fun supply(state: CatanState, good: Good): Int {
        good.resource?.let { return CatanRules.bankSupply(state, it) }
        val commodity = good.commodity!!
        return BANK_PER_COMMODITY - state.ck!!.commodities.sumOf { it[commodity] ?: 0 }
    }

    /** [state] with [delta] cards added to (or, with a negative [sign], removed from) [seat]'s hand. */
    fun adjust(state: CatanState, seat: Int, delta: Map<Good, Int>, sign: Int): CatanState {
        val ck = state.ck!!
        val resources = state.resources[seat].toMutableMap()
        val commodities = ck.commodities[seat].toMutableMap()
        for ((good, n) in delta) {
            good.resource?.let { resources[it] = (resources[it] ?: 0) + sign * n }
            good.commodity?.let { commodities[it] = (commodities[it] ?: 0) + sign * n }
        }
        return state.copy(
            resources = state.resources.toMutableList().also { it[seat] = resources },
            ck = ck.copy(commodities = ck.commodities.toMutableList().also { it[seat] = commodities }),
        )
    }

    private fun give(state: CatanState, from: Int, to: Int, cards: List<Good>): CatanState {
        val counts = countGoods(cards)
        return adjust(adjust(state, from, counts, -1), to, counts, 1)
    }

    private fun costGoods(cost: Map<Resource, Int>): Map<Good, Int> =
        cost.mapKeys { Good.of(it.key) }

    private fun pay(state: CatanState, seat: Int, cost: Map<Resource, Int>): CatanState =
        adjust(state, seat, costGoods(cost), -1)

    private fun affordable(state: CatanState, seat: Int, cost: Map<Resource, Int>): Boolean =
        CatanRules.affordable(state, seat, cost)

    /** The commodity a city on [terrain] pays besides the resource, if any. */
    fun commodityOf(terrain: Terrain): Commodity? = when (terrain) {
        Terrain.FOREST -> Commodity.PAPER
        Terrain.PASTURE -> Commodity.CLOTH
        Terrain.MOUNTAINS -> Commodity.COIN
        else -> null
    }

    // -----------------------------------------------------------------------
    // Pieces: knights, walls, metropolises
    // -----------------------------------------------------------------------

    fun knightAt(state: CatanState, vertex: Int): Knight? =
        state.ck!!.knights.firstOrNull { it.vertex == vertex }

    fun knightsOf(state: CatanState, seat: Int): List<Knight> =
        state.ck!!.knights.filter { it.owner == seat }

    private fun levelCount(state: CatanState, seat: Int, level: Int): Int =
        state.ck!!.knights.count { it.owner == seat && it.level == level }

    /** The strength a seat brings against the barbarians: its active knights. */
    fun strength(state: CatanState, seat: Int): Int =
        knightsOf(state, seat).filter { it.active }.sumOf { it.level }

    /** A knight may act when it is active and was not activated this very turn. */
    fun canAct(state: CatanState, knight: Knight): Boolean =
        knight.active && knight.activatedTurn != state.turnNumber

    fun improvement(state: CatanState, seat: Int, track: Track): Int =
        state.ck!!.improvements[seat][track] ?: 0

    fun wallsOf(state: CatanState, seat: Int): Int =
        state.ck!!.walls.count { state.buildings[it]?.owner == seat }

    /** How many cards a seat may hold through a seven. */
    fun handLimit(state: CatanState, seat: Int): Int = BASE_HAND_LIMIT + 2 * wallsOf(state, seat)

    private fun hasMetropolis(state: CatanState, vertex: Int): Boolean =
        state.ck!!.metropolises.values.any { it.vertex == vertex }

    /** Cities of [seat] that can carry a metropolis or fall to the barbarians' rival: all but metropolises. */
    private fun plainCities(state: CatanState, seat: Int): List<Int> =
        (0 until state.topo.VERTEX_COUNT).filter { v ->
            state.buildings[v] == CatanBuilding(BuildingType.CITY, seat) && !hasMetropolis(state, v)
        }

    private fun ownsCity(state: CatanState, seat: Int): Boolean =
        state.buildings.any { it == CatanBuilding(BuildingType.CITY, seat) }

    /** Whether [seat] has a road, or a ship in Seafarers, on [edge]: the network a knight moves along. */
    private fun holds(state: CatanState, seat: Int, edge: Int): Boolean =
        state.roads[edge] == seat || state.sea?.ships?.get(edge) == seat

    /** Empty crossings at the end of one of [seat]'s roads or ships on land: where a knight can be put. */
    private fun knightSpots(state: CatanState, seat: Int): List<Int> =
        (0 until state.topo.VERTEX_COUNT).filter { v ->
            state.topo.vertexLand[v] && state.buildings[v] == null && knightAt(state, v) == null &&
                state.topo.VERTEX_EDGES[v].any { holds(state, seat, it) }
        }

    /**
     * Crossings a knight of [seat] standing on [from] could reach along that
     * seat's own roads. Its own pieces can be walked past; an opponent's
     * building or knight stops the walk (a knight can still be the end of it,
     * which is how one drives another off).
     */
    private fun walk(state: CatanState, seat: Int, from: Int): Set<Int> {
        val seen = mutableSetOf(from)
        val queue = ArrayDeque<Int>().apply { add(from) }
        while (queue.isNotEmpty()) {
            val v = queue.removeFirst()
            for (e in state.topo.VERTEX_EDGES[v]) {
                if (!holds(state, seat, e)) continue
                val w = state.topo.otherEnd(e, v)
                if (!seen.add(w)) continue
                val building = state.buildings[w]
                val knight = knightAt(state, w)
                if (building != null && building.owner != seat) continue
                if (knight != null && knight.owner != seat) continue
                queue.add(w)
            }
        }
        seen.remove(from)
        return seen
    }

    /** Where the knight [k] could go: empty crossings, and crossings held by a weaker foreign knight. */
    private fun destinations(state: CatanState, k: Knight): List<Int> =
        walk(state, k.owner, k.vertex).filter { w ->
            val there = knightAt(state, w)
            if (state.buildings[w] != null || !state.topo.vertexLand[w]) return@filter false
            there == null || (there.owner != k.owner && there.level < k.level)
        }.sorted()

    /** Empty crossings a driven-off [knight] of its owner could still reach. */
    private fun refuges(state: CatanState, knight: Knight): List<Int> =
        walk(state, knight.owner, knight.vertex).filter { w ->
            state.buildings[w] == null && state.topo.vertexLand[w] && knightAt(state, w) == null
        }.sorted()

    private fun promotable(state: CatanState, k: Knight): Boolean {
        if (k.level >= 3 || k.promotedTurn == state.turnNumber) return false
        if (levelCount(state, k.owner, k.level + 1) >= KNIGHTS_PER_LEVEL) return false
        return k.level < 2 || improvement(state, k.owner, Track.POLITICS) >= IMPROVEMENT_POWER_LEVEL
    }

    // -----------------------------------------------------------------------
    // Scoring
    // -----------------------------------------------------------------------

    /**
     * Points everyone can count. Nothing is hidden in this rule set: progress
     * cards that score are played face up the moment they are drawn.
     */
    fun publicVictoryPoints(state: CatanState): List<Int> {
        val ck = state.ck!!
        val points = IntArray(state.playerCount)
        state.buildings.forEach { b ->
            if (b != null) points[b.owner] += if (b.type == BuildingType.CITY) 2 else 1
        }
        ck.metropolises.values.forEach { points[it.seat] += 2 }
        state.longestRoadOwner?.let { points[it] += CK_LONGEST_ROAD_VP }
        for (seat in 0 until state.playerCount) {
            points[seat] += ck.defenderVp[seat] + ck.progressVp[seat]
        }
        ck.merchant?.let { points[it.seat] += 1 }
        state.harbormaster?.let { points[it] += CatanRules.HARBORMASTER_POINTS }
        if (state.isSea) for (seat in points.indices) points[seat] += SeaRules.bonusPoints(state, seat)
        return points.toList()
    }

    // -----------------------------------------------------------------------
    // Legal moves
    // -----------------------------------------------------------------------

    fun legalMoves(state: CatanState, seat: Int): List<CatanMove> = when (state.phase) {
        CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND -> CatanRules.setupMoves(state)

        CatanPhase.AWAIT_ROLL -> buildList {
            add(RollDice())
            addAll(actionMoves(state, seat))
        }

        // The bishop moves the robber alone; a seven may send the pirate instead.
        CatanPhase.ROBBER -> robberMoves(state, seat) +
            (if (state.isSea && !state.ck!!.bishop) SeaRules.pirateMoves(state, seat) else emptyList())

        CatanPhase.PLAYING -> playingMoves(state, seat)

        CatanPhase.FREE_ROADS ->
            CatanRules.roadMoves(state, seat) +
                (if (state.isSea) SeaRules.buildShipMoves(state, seat) else emptyList()) +
                listOf<CatanMove>(EndFreeRoads)

        CatanPhase.GOLD -> SeaRules.goldMoves(state)

        CatanPhase.TRADE_PENDING -> {
            val offer = state.ck!!.goodsOffer
            if (offer == null) {
                CatanRules.tradeResponses(state, seat)
            } else {
                val responses = mutableListOf<CatanMove>()
                if (holds(state, seat, offer.get) && holds(state, offer.by, offer.give)) {
                    responses += AcceptTrade
                }
                responses += DeclineTrade
                responses
            }
        }

        CatanPhase.TRADE_COUNTERS -> {
            val offer = state.ck!!.goodsOffer
            if (offer == null) {
                CatanRules.counterChoices(state)
            } else {
                val moves = mutableListOf<CatanMove>()
                for (counter in offer.counters) {
                    if (holds(state, counter.by, counter.give) && holds(state, offer.by, counter.get)) {
                        moves += AcceptCounter(counter.by)
                    }
                }
                moves += DismissCounters
                moves
            }
        }

        CatanPhase.CHORE -> choreMoves(state, seat)

        CatanPhase.DISCARDING -> emptyList() // replaced by chores in this rule set

        CatanPhase.TB_CARAVAN_BID, CatanPhase.TB_CARAVAN_PLACE, CatanPhase.TB_NEUTRAL_PLACE,
        CatanPhase.TB_FORCED_TRADE, CatanPhase.TB_WAGON_MOVE, CatanPhase.TB_KNIGHT_MOVE,
        CatanPhase.TB_EVENT_CHOICE,
        -> CatanTbRules.legalMoves(state, seat)

        CatanPhase.GAME_OVER -> emptyList()
    }

    /**
     * What can be done on the player's own turn either side of the roll:
     * progress cards, and the knights' own actions.
     */
    private fun actionMoves(state: CatanState, seat: Int): List<CatanMove> {
        val ck = state.ck!!
        val moves = mutableListOf<CatanMove>()

        for (card in ck.progressHands[seat]) moves += progressPlays(state, seat, card)

        for (k in knightsOf(state, seat)) {
            if (!k.active && affordable(state, seat, ACTIVATE_COST)) moves += ActivateKnight(k.vertex)
            if (canAct(state, k)) {
                destinations(state, k).forEach { moves += MoveKnight(k.vertex, it) }
                if (ck.attacked && k.vertex in state.topo.HEX_CORNERS[state.robber]) {
                    moves += ChaseRobber(k.vertex)
                }
            }
        }
        return moves
    }

    private fun playingMoves(state: CatanState, seat: Int): List<CatanMove> {
        val ck = state.ck!!
        val moves = mutableListOf<CatanMove>()

        if (affordable(state, seat, CatanRules.ROAD_COST)) moves += CatanRules.roadMoves(state, seat)
        if (state.isSea) {
            if (affordable(state, seat, SeaRules.SHIP_COST)) moves += SeaRules.buildShipMoves(state, seat)
            moves += SeaRules.moveShipMoves(state, seat)
            moves += SeaRules.scenarioMoves(state, seat)
        }
        if (affordable(state, seat, CatanRules.SETTLEMENT_COST)) {
            moves += CatanRules.settlementVertices(state, seat).map { BuildSettlement(it) }
        }
        if (affordable(state, seat, CatanRules.CITY_COST)) {
            moves += CatanRules.cityVertices(state, seat).map { BuildCity(it) }
        }

        for (track in Track.entries) {
            if (canImprove(state, seat, track)) moves += BuyImprovement(track)
        }

        if (affordable(state, seat, KNIGHT_COST)) {
            if (levelCount(state, seat, 1) < KNIGHTS_PER_LEVEL) {
                knightSpots(state, seat).forEach { moves += HireKnight(it) }
            }
            for (k in knightsOf(state, seat)) if (promotable(state, k)) moves += PromoteKnight(k.vertex)
        }

        if (affordable(state, seat, WALL_COST)) {
            for (v in wallSites(state, seat)) moves += BuildWall(v)
        }

        moves += actionMoves(state, seat)

        for (give in Good.entries) {
            val ratio = bankRatio(state, seat, give)
            if ((goodsOf(state, seat)[give] ?: 0) < ratio) continue
            for (get in Good.entries) {
                if (get == give || supply(state, get) < 1) continue
                moves += GoodsBankTrade(give, get)
            }
        }

        moves += EndTurn
        return moves
    }

    /** Own cities with no wall, while the seat has a wall left to build. */
    private fun wallSites(state: CatanState, seat: Int): List<Int> {
        if (wallsOf(state, seat) >= MAX_WALLS) return emptyList()
        return (0 until state.topo.VERTEX_COUNT).filter { v ->
            state.buildings[v] == CatanBuilding(BuildingType.CITY, seat) && v !in state.ck!!.walls
        }
    }

    fun improvementCost(state: CatanState, seat: Int, track: Track): Int {
        val next = improvement(state, seat, track) + 1
        return if (state.ck!!.crane) maxOf(0, next - 1) else next
    }

    fun canImprove(state: CatanState, seat: Int, track: Track): Boolean {
        if (improvement(state, seat, track) >= IMPROVEMENT_MAX || !ownsCity(state, seat)) return false
        val have = state.ck!!.commodities[seat][track.commodity] ?: 0
        return have >= improvementCost(state, seat, track)
    }

    /** The ratio [seat] trades [give] to the bank at: 4, or better through harbours, a merchant, a fleet, the trade track. */
    fun bankRatio(state: CatanState, seat: Int, give: Good): Int {
        val ck = state.ck!!
        var best = 4
        val resource = give.resource
        if (resource != null) {
            best = CatanRules.bestPortRatio(state, seat, resource)
            val merchant = ck.merchant
            if (merchant != null && merchant.seat == seat &&
                state.terrains[merchant.hex].produces == resource
            ) {
                best = minOf(best, 2)
            }
        } else {
            // A generic harbour takes any card; a resource harbour takes only its own.
            best = minOf(best, CatanRules.genericPortRatio(state, seat))
            if (improvement(state, seat, Track.TRADE) >= IMPROVEMENT_POWER_LEVEL) best = minOf(best, 2)
        }
        if (ck.fleet == give) best = minOf(best, 2)
        return best
    }

    // --- robber ---

    private fun robberMoves(state: CatanState, seat: Int): List<MoveRobber> {
        val bishop = state.ck!!.bishop
        val moves = mutableListOf<MoveRobber>()
        for (h in 0 until state.topo.HEX_COUNT) {
            if (h == state.robber || !state.topo.land[h] || state.terrains[h] == Terrain.FOG) continue
            val victims = victimsAt(state, seat, h)
            when {
                bishop -> moves += MoveRobber(state.topo.HEXES[h])
                victims.isEmpty() -> moves += MoveRobber(state.topo.HEXES[h])
                else -> victims.forEach { moves += MoveRobber(state.topo.HEXES[h], it) }
            }
        }
        return moves
    }

    /** The pirate, sent by a seven once the barbarians have landed: it robs a seat with a ship beside it. */
    fun applyPirate(state: CatanState, seat: Int, move: MovePirate): CatanState {
        val hex = state.topo.hexIndex[move.hex] ?: throw IllegalArgumentException("No hex at ${move.hex}")
        var s = state.copy(sea = state.sea!!.copy(pirate = hex), rngStep = state.rngStep + 1)
        var stole = ""
        val hand = move.victim?.let { goodsList(s, it) }.orEmpty()
        if (move.victim != null && hand.isNotEmpty()) {
            val card = hand[Random(state.seed * 1_000_003L + state.rngStep).nextInt(hand.size)]
            s = give(s, move.victim, seat, listOf(card))
            stole = " and takes a ${good(card)} from seat ${move.victim}"
        }
        return s.copy(
            phase = if (state.ck!!.back == Back.AWAIT_ROLL) CatanPhase.AWAIT_ROLL else CatanPhase.PLAYING,
            log = s.log + "Seat $seat sends the pirate to (${move.hex.q},${move.hex.r})$stole.",
        )
    }

    private fun victimsAt(state: CatanState, seat: Int, hex: Int): List<Int> =
        state.topo.HEX_CORNERS[hex]
            .mapNotNull { state.buildings[it] }
            .map { it.owner }
            .filter { it != seat }
            .distinct()
            .filter { goodsCount(state, it) > 0 }

    fun applyRobber(state: CatanState, seat: Int, move: MoveRobber): CatanState {
        val ck = state.ck!!
        val hex = state.topo.hexIndex[move.hex]
            ?: throw IllegalArgumentException("No hex at ${move.hex}")
        var s = state.copy(robber = hex, rngStep = state.rngStep + 1)
        val rng = Random(state.seed * 1_000_003L + state.rngStep)
        val victims = if (ck.bishop) victimsAt(state, seat, hex) else listOfNotNull(move.victim)
        val taken = mutableListOf<String>()
        for (victim in victims) {
            val hand = goodsList(s, victim)
            if (hand.isEmpty()) continue
            val card = hand[rng.nextInt(hand.size)]
            s = give(s, victim, seat, listOf(card))
            taken += "a ${good(card)} from seat $victim"
        }
        val by = if (ck.bishop) "The bishop" else "Seat $seat"
        val stole = if (taken.isEmpty()) "" else " and steals ${taken.joinToString(", ")}"
        s = s.copy(
            phase = if (ck.back == Back.AWAIT_ROLL) CatanPhase.AWAIT_ROLL else CatanPhase.PLAYING,
            ck = s.ck!!.copy(bishop = false),
            log = s.log + ("$by moves the robber to the ${terrainName(state.terrains[hex])}" +
                " (${move.hex.q},${move.hex.r})$stole."),
        )
        return s
    }

    // --- progress card plays ---

    private val DICE_PAIRS: List<List<Int>> = (1..6).flatMap { y -> (1..6).map { r -> listOf(y, r) } }

    /** Every play of [card] the engine accepts right now. */
    fun progressPlays(state: CatanState, seat: Int, card: ProgressCard): List<PlayProgress> {
        val ck = state.ck!!
        val id = card.id
        val vp = publicVictoryPoints(state)
        val others = (0 until state.playerCount).filter { it != seat }
        val preRoll = state.phase == CatanPhase.AWAIT_ROLL

        return when (card.kind) {
            ProgressType.ALCHEMIST ->
                if (preRoll && ck.alchemist == null) DICE_PAIRS.map { PlayProgress(id, dice = it) } else emptyList()

            ProgressType.CRANE ->
                if (!ck.crane && Track.entries.any { improvement(state, seat, it) < IMPROVEMENT_MAX && ownsCity(state, seat) }) {
                    listOf(PlayProgress(id))
                } else {
                    emptyList()
                }

            ProgressType.ENGINEER -> wallSites(state, seat).map { PlayProgress(id, vertex = it) }

            ProgressType.INVENTOR -> {
                val hexes = (0 until state.topo.HEX_COUNT).filter { state.numbers[it] in INVENTOR_NUMBERS }
                hexes.flatMap { a ->
                    hexes.filter { b -> b > a && state.numbers[b] != state.numbers[a] }
                        .map { b -> PlayProgress(id, hexA = a, hexB = b) }
                }
            }

            ProgressType.IRRIGATION ->
                if (hexesNextTo(state, seat, Terrain.FIELDS).isNotEmpty()) listOf(PlayProgress(id)) else emptyList()

            ProgressType.MINING ->
                if (hexesNextTo(state, seat, Terrain.MOUNTAINS).isNotEmpty()) listOf(PlayProgress(id)) else emptyList()

            ProgressType.MEDICINE ->
                if (affordable(state, seat, MEDICINE_COST)) {
                    CatanRules.cityVertices(state, seat).map { PlayProgress(id, vertex = it) }
                } else {
                    emptyList()
                }

            ProgressType.ROAD_BUILDING ->
                if (CatanRules.roadMoves(state, seat).isNotEmpty()) listOf(PlayProgress(id)) else emptyList()

            ProgressType.SMITH ->
                if (knightsOf(state, seat).any { promotable(state, it) }) listOf(PlayProgress(id)) else emptyList()

            ProgressType.BISHOP -> if (ck.attacked) listOf(PlayProgress(id)) else emptyList()

            ProgressType.DESERTER ->
                others.filter { knightsOf(state, it).isNotEmpty() }.map { PlayProgress(id, target = it) }

            ProgressType.DIPLOMAT -> openRoads(state).map { PlayProgress(id, edge = it) }

            ProgressType.INTRIGUE ->
                ck.knights.filter { k ->
                    k.owner != seat && state.topo.VERTEX_EDGES[k.vertex].any { holds(state, seat, it) }
                }.map { PlayProgress(id, vertex = it.vertex) }

            ProgressType.SABOTEUR -> listOf(PlayProgress(id))

            ProgressType.SPY ->
                others.filter { ck.progressHands[it].isNotEmpty() }.map { PlayProgress(id, target = it) }

            ProgressType.WARLORD ->
                if (knightsOf(state, seat).any { !it.active }) listOf(PlayProgress(id)) else emptyList()

            ProgressType.WEDDING ->
                if (others.any { vp[it] > vp[seat] && goodsCount(state, it) > 0 }) listOf(PlayProgress(id)) else emptyList()

            ProgressType.COMMERCIAL_HARBOR ->
                if (others.any { commodityCount(state, it) > 0 }) {
                    Good.RESOURCES
                        .filter { (goodsOf(state, seat)[it] ?: 0) > 0 }
                        .map { PlayProgress(id, good = it) }
                } else {
                    emptyList()
                }

            ProgressType.MASTER_MERCHANT ->
                others.filter { vp[it] > vp[seat] && goodsCount(state, it) > 0 }.flatMap { target ->
                    takeTwo(goodsOf(state, target)).map { PlayProgress(id, target = target, goods = it) }
                }

            ProgressType.MERCHANT ->
                (0 until state.topo.HEX_COUNT).filter { h ->
                    state.terrains[h] != Terrain.DESERT && state.topo.land[h] && state.terrains[h] != Terrain.FOG &&
                        state.topo.HEX_CORNERS[h].any { state.buildings[it]?.owner == seat }
                }.map { PlayProgress(id, hexA = it) }

            ProgressType.MERCHANT_FLEET -> Good.entries.map { PlayProgress(id, good = it) }

            ProgressType.RESOURCE_MONOPOLY -> Good.RESOURCES.map { PlayProgress(id, good = it) }

            ProgressType.TRADE_MONOPOLY -> Good.COMMODITIES.map { PlayProgress(id, good = it) }

            // Played the moment they are drawn; never sit in a hand.
            ProgressType.PRINTER, ProgressType.CONSTITUTION -> emptyList()
        }
    }

    private fun commodityCount(state: CatanState, seat: Int): Int =
        state.ck!!.commodities[seat].values.sum()

    /** Every way to take two cards from a hand (or all of it, if it is smaller). */
    private fun takeTwo(hand: Map<Good, Int>): List<List<Good>> {
        val total = hand.values.sum()
        val want = minOf(2, total)
        val held = Good.entries.filter { (hand[it] ?: 0) > 0 }
        val plays = mutableListOf<List<Good>>()
        if (want == 1) {
            held.forEach { plays += listOf(it) }
        } else {
            for ((i, a) in held.withIndex()) {
                if ((hand[a] ?: 0) >= 2) plays += listOf(a, a)
                for (b in held.drop(i + 1)) plays += listOf(a, b)
            }
        }
        return plays
    }

    private fun hexesNextTo(state: CatanState, seat: Int, terrain: Terrain): List<Int> =
        (0 until state.topo.HEX_COUNT).filter { h ->
            state.terrains[h] == terrain &&
                state.topo.HEX_CORNERS[h].any { state.buildings[it]?.owner == seat }
        }

    /** Roads with a loose end: one end touching nothing else of anyone's. */
    private fun openRoads(state: CatanState): List<Int> =
        (0 until state.topo.EDGE_COUNT).filter { e ->
            if (state.roads[e] == NO_PLAYER) return@filter false
            val (a, b) = state.topo.EDGE_VERTICES[e]
            listOf(a, b).any { v ->
                state.buildings[v] == null && knightAt(state, v) == null &&
                    state.topo.VERTEX_EDGES[v].none { it != e && state.roads[it] != NO_PLAYER }
            }
        }

    // --- chores ---

    private fun choreMoves(state: CatanState, seat: Int): List<CatanMove> {
        val ck = state.ck!!
        val chore = ck.chores.firstOrNull() ?: return emptyList()
        if (chore.seat != seat) return emptyList()
        return when (chore) {
            is DiscardChore -> listOf(DiscardGoods(goodsList(state, seat).take(minOf(chore.count, goodsCount(state, seat)))))

            is GiveChore -> {
                val pool = giveable(state, seat, chore)
                listOf(GiveGoods(pool.take(minOf(chore.count, pool.size))))
            }

            is PillageChore -> plainCities(state, seat).map { PillageCity(it) }

            is PickDeckChore -> Track.entries.filter { ck.decks[it].orEmpty().isNotEmpty() }.map { PickDeck(it) }

            is DropProgressChore -> ck.progressHands[seat].map { DropProgress(it.id) }

            is MetropolisChore -> plainCities(state, seat).map { PlaceMetropolis(it) }

            is AqueductChore -> Resource.entries.filter { supply(state, Good.of(it)) > 0 }.map { TakeAqueduct(it) }

            is RelocateChore -> refuges(state, chore.knight).map { RelocateKnight(it) }

            is RemoveKnightChore -> knightsOf(state, seat).map { RemoveKnight(it.vertex) }

            is PlaceKnightChore -> knightSpots(state, seat).map { PlaceKnight(it) }

            is SpyChore -> ck.progressHands[chore.target].map { SpyTake(it.id) }

            is SmithChore ->
                knightsOf(state, seat).filter { promotable(state, it) }.map { PromoteKnight(it.vertex) } +
                    listOf<CatanMove>(EndSmith)
        }
    }

    private fun giveable(state: CatanState, seat: Int, chore: GiveChore): List<Good> {
        val all = goodsList(state, seat)
        return if (chore.commoditiesOnly) all.filter { it.isCommodity } else all
    }

    /** Whether a chore could be answered at all; one that could not is dropped rather than queued. */
    private fun viable(state: CatanState, chore: Chore): Boolean = when (chore) {
        is DiscardChore -> chore.count > 0 && goodsCount(state, chore.seat) > 0
        is GiveChore -> chore.count > 0 && giveable(state, chore.seat, chore).isNotEmpty()
        is PillageChore -> plainCities(state, chore.seat).isNotEmpty()
        is PickDeckChore -> Track.entries.any { state.ck!!.decks[it].orEmpty().isNotEmpty() }
        is DropProgressChore -> state.ck!!.progressHands[chore.seat].size > PROGRESS_HAND_MAX
        is MetropolisChore -> plainCities(state, chore.seat).isNotEmpty()
        is AqueductChore -> Resource.entries.any { supply(state, Good.of(it)) > 0 }
        is RelocateChore -> refuges(state, chore.knight).isNotEmpty()
        is RemoveKnightChore -> knightsOf(state, chore.seat).isNotEmpty()
        is PlaceKnightChore -> knightSpots(state, chore.seat).isNotEmpty()
        is SpyChore -> state.ck!!.progressHands[chore.target].isNotEmpty()
        is SmithChore -> knightsOf(state, chore.seat).any { promotable(state, it) }
    }

    /** The phase a flow that started in [phase] returns to. */
    private fun backFor(phase: CatanPhase): Back =
        if (phase == CatanPhase.AWAIT_ROLL) Back.AWAIT_ROLL else Back.PLAYING

    /** [chores] that could be answered, put ahead of whatever is waiting. The phase is not touched. */
    private fun pushFront(state: CatanState, chores: List<Chore>): CatanState {
        val ck = state.ck!!
        val live = chores.filter { viable(state, it) }
        return if (live.isEmpty()) state else state.copy(ck = ck.copy(chores = live + ck.chores))
    }

    /**
     * Queues [chores] ahead of whatever is already waiting, dropping any that
     * cannot be answered, and moves the game into [CatanPhase.CHORE] if any
     * were queued. [back] says where play resumes; leave it null to keep the current.
     */
    private fun enqueue(state: CatanState, chores: List<Chore>, back: Back? = null): CatanState {
        val pushed = pushFront(state, chores)
        if (pushed === state) return state
        val ck = pushed.ck!!
        return pushed.copy(phase = CatanPhase.CHORE, ck = ck.copy(back = back ?: ck.back))
    }

    private fun pop(state: CatanState): CatanState {
        val ck = state.ck!!
        return state.copy(ck = ck.copy(chores = ck.chores.drop(1)))
    }

    /** The first chore is done: pop it and carry on. */
    private fun finishChore(state: CatanState): CatanState = finishAfterPop(pop(state))

    /** Continues after a chore that has already been popped from the queue. */
    private fun finishAfterPop(state: CatanState): CatanState {
        val ck = state.ck!!
        // Chores behind the one just answered may have lost their point.
        val live = ck.chores.filter { viable(state, it) }
        val s = state.copy(ck = ck.copy(chores = live))
        return if (live.isNotEmpty()) s.copy(phase = CatanPhase.CHORE) else resume(s)
    }

    private fun resume(state: CatanState): CatanState = when (state.ck!!.back) {
        Back.PLAYING, Back.AFTER_PRODUCTION -> state.copy(phase = CatanPhase.PLAYING)
        Back.AWAIT_ROLL -> state.copy(phase = CatanPhase.AWAIT_ROLL)
        Back.AFTER_EVENT -> afterEvent(state)
        Back.AFTER_DISCARDS -> afterSevenDiscards(state)
    }

    // -----------------------------------------------------------------------
    // Applying moves
    // -----------------------------------------------------------------------

    /** Whether [move] is a structural intent this rule set checks itself. */
    fun structurallyLegal(state: CatanState, seat: Int, move: CatanMove): Boolean? = when (move) {
        is OfferGoods -> {
            state.phase == CatanPhase.PLAYING && state.turn == seat &&
                (move.to == null || (move.to in 0 until state.playerCount && move.to != seat)) &&
                move.give.isNotEmpty() && move.get.isNotEmpty() &&
                countGoods(move.give) != countGoods(move.get) &&
                holds(state, seat, move.give)
        }

        is CounterGoods -> {
            val offer = state.ck?.goodsOffer
            offer != null && state.phase == CatanPhase.TRADE_PENDING && offer.asking == seat &&
                move.give.isNotEmpty() && move.get.isNotEmpty() &&
                countGoods(move.give) != countGoods(move.get) &&
                // Taking the offer as made is Accept, not a counter.
                !(countGoods(move.give) == countGoods(offer.get) && countGoods(move.get) == countGoods(offer.give)) &&
                holds(state, seat, move.give) && holds(state, offer.by, move.get)
        }

        is DiscardGoods -> {
            val chore = state.ck?.chores?.firstOrNull() as? DiscardChore
            state.phase == CatanPhase.CHORE && chore != null && chore.seat == seat &&
                move.cards.size == minOf(chore.count, goodsCount(state, seat)) &&
                holds(state, seat, move.cards)
        }

        is GiveGoods -> {
            val chore = state.ck?.chores?.firstOrNull() as? GiveChore
            state.phase == CatanPhase.CHORE && chore != null && chore.seat == seat &&
                move.cards.size == minOf(chore.count, giveable(state, seat, chore).size) &&
                (!chore.commoditiesOnly || move.cards.all { it.isCommodity }) &&
                holds(state, seat, move.cards)
        }

        else -> null
    }

    /** Applies a move that exists only in this rule set. */
    fun apply(state: CatanState, seat: Int, move: CatanMove): CatanState = when (move) {
        is BuyImprovement -> applyImprovement(state, seat, move)
        is HireKnight -> applyHire(state, seat, move)
        is ActivateKnight -> applyActivate(state, seat, move)
        is PromoteKnight -> applyPromote(state, seat, move)
        is MoveKnight -> applyMoveKnight(state, seat, move)
        is ChaseRobber -> applyChase(state, seat, move)
        is BuildWall -> applyWall(state, seat, move.vertex, free = false)
        is PlayProgress -> applyProgress(state, seat, move)
        is GoodsBankTrade -> applyBankTrade(state, seat, move)
        is OfferGoods -> applyOfferGoods(state, seat, move)
        is CounterGoods -> applyCounterGoods(state, seat, move)
        is DiscardGoods -> applyDiscard(state, seat, move)
        is GiveGoods -> applyGive(state, seat, move)
        is PillageCity -> applyPillageChoice(state, seat, move)
        is PickDeck -> applyPickDeck(state, seat, move)
        is DropProgress -> applyDrop(state, seat, move)
        is PlaceMetropolis -> applyPlaceMetropolis(state, seat, move)
        is TakeAqueduct -> applyAqueduct(state, seat, move)
        is RelocateKnight -> applyRelocate(state, seat, move)
        is RemoveKnight -> applyRemoveKnight(state, seat, move)
        is PlaceKnight -> applyPlaceKnight(state, seat, move)
        is SpyTake -> applySpyTake(state, seat, move)
        EndSmith -> finishChore(state)
        else -> throw IllegalArgumentException("Not a Cities & Knights move: $move")
    }

    // --- improvements ---

    private fun applyImprovement(state: CatanState, seat: Int, move: BuyImprovement): CatanState {
        val ck = state.ck!!
        val cost = improvementCost(state, seat, move.track)
        var s = adjust(state, seat, mapOf(Good.of(move.track.commodity) to cost), -1)
        val level = improvement(state, seat, move.track) + 1
        val improvements = ck.improvements.toMutableList().also {
            it[seat] = it[seat] + (move.track to level)
        }
        s = s.copy(
            ck = s.ck!!.copy(improvements = improvements, crane = false),
            log = s.log + ("Seat $seat builds the ${improvementName(move.track, level)} " +
                "(${trackName(move.track)} level $level)."),
        )
        return claimMetropolises(s, seat, backFor(state.phase))
    }

    /** Names for the five levels of each track, for the log and the screen. */
    fun improvementName(track: Track, level: Int): String = when (track) {
        Track.TRADE -> listOf("Trading Post", "Market", "Guildhouse", "Bank", "Grand Bazaar")
        Track.POLITICS -> listOf("Town Hall", "Church", "Fortress", "Cathedral", "Palace")
        Track.SCIENCE -> listOf("Abbey", "Library", "Aqueduct", "Theatre", "University")
    }[level - 1]

    fun trackName(track: Track): String = when (track) {
        Track.TRADE -> "trade"
        Track.POLITICS -> "politics"
        Track.SCIENCE -> "science"
    }

    /**
     * Gives [seat] any metropolis it is newly entitled to: the first to reach
     * level four in a track takes that track's metropolis, and level five takes
     * it from a holder who has not got there. A seat with several cities picks
     * which; with one it is placed at once; with none the claim waits for a city.
     */
    private fun claimMetropolises(state: CatanState, seat: Int, back: Back): CatanState {
        val ck = state.ck!!
        var s = state
        for (track in Track.entries) {
            val level = improvement(s, seat, track)
            val holder = s.ck!!.metropolises[track]
            val due = level >= METROPOLIS_LEVEL &&
                (holder == null || (holder.seat != seat && level >= IMPROVEMENT_MAX &&
                    improvement(s, holder.seat, track) < IMPROVEMENT_MAX))
            if (!due) continue
            val cities = plainCities(s, seat)
            when {
                cities.isEmpty() -> Unit
                cities.size == 1 -> s = placeMetropolis(s, seat, track, cities.first())
                else -> s = enqueue(s, listOf(MetropolisChore(seat, track)), back)
            }
        }
        return s
    }

    private fun placeMetropolis(state: CatanState, seat: Int, track: Track, vertex: Int): CatanState {
        val ck = state.ck!!
        val previous = ck.metropolises[track]
        val took = if (previous != null && previous.seat != seat) {
            " It is taken from seat ${previous.seat}."
        } else {
            ""
        }
        return state.copy(
            ck = ck.copy(metropolises = ck.metropolises + (track to MetropolisAt(seat, vertex))),
            log = state.log + "Seat $seat raises the ${trackName(track)} metropolis.$took",
        )
    }

    private fun applyPlaceMetropolis(state: CatanState, seat: Int, move: PlaceMetropolis): CatanState {
        val chore = state.ck!!.chores.first() as MetropolisChore
        return finishChore(placeMetropolis(state, seat, chore.track, move.vertex))
    }

    /** After a city is built a seat may owe itself a metropolis it could not place before. */
    fun afterCityBuilt(state: CatanState, seat: Int): CatanState =
        claimMetropolises(state, seat, backFor(state.phase))

    // --- knights ---

    private fun withKnights(state: CatanState, knights: List<Knight>): CatanState =
        state.copy(ck = state.ck!!.copy(knights = knights))

    private fun applyHire(state: CatanState, seat: Int, move: HireKnight): CatanState {
        val s = pay(state, seat, KNIGHT_COST)
        return withKnights(s, s.ck!!.knights + Knight(move.vertex, seat, 1)).let {
            it.copy(log = it.log + "Seat $seat hires a knight at ${move.vertex}.")
        }
    }

    private fun applyActivate(state: CatanState, seat: Int, move: ActivateKnight): CatanState {
        val s = pay(state, seat, ACTIVATE_COST)
        val knights = s.ck!!.knights.map {
            if (it.vertex == move.vertex) it.copy(active = true, activatedTurn = state.turnNumber) else it
        }
        return withKnights(s, knights).let {
            it.copy(log = it.log + "Seat $seat activates the knight at ${move.vertex}.")
        }
    }

    private fun applyPromote(state: CatanState, seat: Int, move: PromoteKnight): CatanState {
        val free = state.phase == CatanPhase.CHORE
        var s = if (free) state else pay(state, seat, KNIGHT_COST)
        val knights = s.ck!!.knights.map {
            if (it.vertex == move.vertex) it.copy(level = it.level + 1, promotedTurn = state.turnNumber) else it
        }
        s = withKnights(s, knights).let {
            it.copy(log = it.log + "Seat $seat promotes the knight at ${move.vertex}.")
        }
        if (!free) return s
        val chore = s.ck!!.chores.first() as SmithChore
        val left = chore.left - 1
        val swapped = s.ck!!.chores.toMutableList().also { it[0] = chore.copy(left = left) }
        s = s.copy(ck = s.ck!!.copy(chores = swapped))
        return if (left > 0 && viable(s, swapped[0])) s else finishChore(s)
    }

    private fun applyMoveKnight(state: CatanState, seat: Int, move: MoveKnight): CatanState {
        val ck = state.ck!!
        val mover = knightAt(state, move.from)!!
        val there = knightAt(state, move.to)
        val back = backFor(state.phase)
        val moved = mover.copy(vertex = move.to, active = false)
        val knights = ck.knights.filter { it.vertex != move.from && it.vertex != move.to } + moved
        var s = state.copy(ck = ck.copy(knights = knights))
        if (there == null) {
            return s.copy(log = s.log + "Seat $seat moves a knight from ${move.from} to ${move.to}.")
        }
        // A weaker foreign knight stood there: its owner gets to move it, or loses it.
        s = s.copy(log = s.log + "Seat $seat's knight drives seat ${there.owner}'s from ${move.to}.")
        val queued = enqueue(s, listOf(RelocateChore(there.owner, there)), back)
        return if (queued.ck!!.chores.isNotEmpty()) {
            queued
        } else {
            queued.copy(log = queued.log + "Seat ${there.owner}'s knight has nowhere to go and is lost.")
        }
    }

    private fun applyRelocate(state: CatanState, seat: Int, move: RelocateKnight): CatanState {
        val chore = state.ck!!.chores.first() as RelocateChore
        val s = withKnights(state, state.ck.knights + chore.knight.copy(vertex = move.to)).let {
            it.copy(log = it.log + "Seat $seat moves the driven knight to ${move.to}.")
        }
        return finishChore(s)
    }

    private fun applyChase(state: CatanState, seat: Int, move: ChaseRobber): CatanState {
        val ck = state.ck!!
        val knights = ck.knights.map { if (it.vertex == move.vertex) it.copy(active = false) else it }
        return state.copy(
            phase = CatanPhase.ROBBER,
            ck = ck.copy(knights = knights, back = backFor(state.phase)),
            log = state.log + "Seat $seat's knight chases off the robber.",
        )
    }

    private fun applyWall(state: CatanState, seat: Int, vertex: Int, free: Boolean): CatanState {
        val s = if (free) state else pay(state, seat, WALL_COST)
        return s.copy(
            ck = s.ck!!.copy(walls = s.ck!!.walls + vertex),
            log = s.log + "Seat $seat raises a wall around the city at $vertex.",
        )
    }

    // --- bank and player trade ---

    private fun applyBankTrade(state: CatanState, seat: Int, move: GoodsBankTrade): CatanState {
        val ratio = bankRatio(state, seat, move.give)
        var s = adjust(state, seat, mapOf(move.give to ratio), -1)
        s = adjust(s, seat, mapOf(move.get to 1), 1)
        val via = if (ratio == 4) "the bank" else "a $ratio:1 rate"
        return s.copy(
            log = s.log + "Seat $seat trades $ratio ${good(move.give)} for a ${good(move.get)} via $via.",
        )
    }

    private fun applyOfferGoods(state: CatanState, seat: Int, move: OfferGoods): CatanState {
        val audience = if (move.to == null) "the table" else "seat ${move.to}"
        val offered = state.copy(
            log = state.log + "Seat $seat offers ${describe(move.give)} for ${describe(move.get)} to $audience.",
        )
        val offer = GoodsOffer(by = seat, to = move.to, give = move.give, get = move.get)
        val first = nextAsker(offered, offer, seat)
            ?: return offered.copy(log = offered.log + "Nobody has any cards to trade.")
        return offered.copy(
            phase = CatanPhase.TRADE_PENDING,
            ck = offered.ck!!.copy(goodsOffer = offer.copy(asking = first)),
        )
    }

    /**
     * The next seat to ask after [after], or null when the round is over. An
     * addressed offer asks only its addressee; an open one walks the table in seat
     * order, skipping seats with no cards (they could neither pay nor counter).
     */
    private fun nextAsker(state: CatanState, offer: GoodsOffer, after: Int): Int? {
        if (offer.to != null) return if (after == offer.by) offer.to else null
        var s = (after + 1) % state.playerCount
        while (s != offer.by) {
            if (goodsCount(state, s) > 0) return s
            s = (s + 1) % state.playerCount
        }
        return null
    }

    /** Moves the offer on to the next seat, or closes the round when everyone has answered. */
    private fun advanceOffer(state: CatanState, offer: GoodsOffer, after: Int, said: String): CatanState {
        val next = nextAsker(state, offer, after)
        val log = state.log + said
        val ck = state.ck!!
        if (next != null) {
            return state.copy(ck = ck.copy(goodsOffer = offer.copy(asking = next)), log = log)
        }
        if (offer.counters.isNotEmpty()) {
            return state.copy(
                phase = CatanPhase.TRADE_COUNTERS,
                ck = ck.copy(goodsOffer = offer.copy(asking = -1)),
                log = log,
            )
        }
        return state.copy(
            phase = CatanPhase.PLAYING,
            ck = ck.copy(goodsOffer = null),
            log = log + "Nobody takes the offer.",
        )
    }

    /** Accepting or declining the [GoodsOffer] on the table, called by [CatanRules] when one is pending. */
    fun answerOffer(state: CatanState, seat: Int, accept: Boolean): CatanState {
        val offer = state.ck!!.goodsOffer!!
        if (!accept) return advanceOffer(state, offer, seat, "Seat $seat declines the offer.")
        var s = give(state, offer.by, seat, offer.give)
        s = give(s, seat, offer.by, offer.get)
        return s.copy(
            phase = CatanPhase.PLAYING,
            ck = s.ck!!.copy(goodsOffer = null),
            log = s.log + "Seat $seat accepts — the cards cross the table.",
        )
    }

    private fun applyCounterGoods(state: CatanState, seat: Int, move: CounterGoods): CatanState {
        val offer = state.ck!!.goodsOffer!!
        val counter = GoodsCounter(by = seat, give = move.give, get = move.get)
        return advanceOffer(
            state,
            offer.copy(counters = offer.counters + counter),
            seat,
            "Seat $seat counters: ${describe(move.give)} for ${describe(move.get)}.",
        )
    }

    /** The offerer takes the counter made by [move]'s seat. */
    fun acceptCounter(state: CatanState, move: AcceptCounter): CatanState {
        val offer = state.ck!!.goodsOffer!!
        val counter = offer.counters.first { it.by == move.seat }
        var s = give(state, offer.by, counter.by, counter.get)
        s = give(s, counter.by, offer.by, counter.give)
        return s.copy(
            phase = CatanPhase.PLAYING,
            ck = s.ck!!.copy(goodsOffer = null),
            log = s.log + "Seat ${offer.by} takes seat ${counter.by}'s counter — the cards cross the table.",
        )
    }

    fun dismissCounters(state: CatanState): CatanState = state.copy(
        phase = CatanPhase.PLAYING,
        ck = state.ck!!.copy(goodsOffer = null),
        log = state.log + "Seat ${state.turn} turns the counter-offers down.",
    )

    // --- chores answered ---

    private fun applyDiscard(state: CatanState, seat: Int, move: DiscardGoods): CatanState {
        val s = adjust(state, seat, countGoods(move.cards), -1)
        return finishChore(s.copy(log = s.log + "Seat $seat discards ${describe(move.cards)}."))
    }

    private fun applyGive(state: CatanState, seat: Int, move: GiveGoods): CatanState {
        val chore = state.ck!!.chores.first() as GiveChore
        var s = give(state, seat, chore.to, move.cards)
        var line = "Seat $seat gives ${describe(move.cards)} to seat ${chore.to}"
        val reward = chore.reward
        if (reward != null) {
            val owed = minOf(move.cards.size, goodsOf(s, chore.to)[reward] ?: 0)
            if (owed > 0) {
                val returned = List(owed) { reward }
                s = give(s, chore.to, seat, returned)
                line += " for ${describe(returned)}"
            }
        }
        return finishChore(s.copy(log = s.log + "$line."))
    }

    private fun applyPillageChoice(state: CatanState, seat: Int, move: PillageCity): CatanState =
        finishChore(pillage(state, seat, move.vertex))

    /** The city on [vertex] falls: it becomes a settlement if the seat has one left, else it is gone. */
    private fun pillage(state: CatanState, seat: Int, vertex: Int): CatanState {
        val ck = state.ck!!
        val settlements = state.buildings.count { it == CatanBuilding(BuildingType.SETTLEMENT, seat) }
        val replacement = if (settlements < MAX_SETTLEMENTS) {
            CatanBuilding(BuildingType.SETTLEMENT, seat)
        } else {
            null
        }
        val buildings = state.buildings.toMutableList().also { it[vertex] = replacement }
        val s = state.copy(
            buildings = buildings,
            ck = ck.copy(walls = ck.walls - vertex),
            log = state.log + "Seat $seat's city at $vertex is pillaged.",
        )
        return CatanRules.refreshLongestRoad(s)
    }

    private fun applyPickDeck(state: CatanState, seat: Int, move: PickDeck): CatanState =
        finishAfterPop(drawProgress(pop(state), seat, move.track))

    private fun applyDrop(state: CatanState, seat: Int, move: DropProgress): CatanState {
        val ck = state.ck!!
        val card = ck.progressHands[seat].first { it.id == move.card }
        val hands = ck.progressHands.toMutableList().also { it[seat] = it[seat].filter { c -> c.id != move.card } }
        val decks = ck.decks + (card.kind.track to (ck.decks[card.kind.track].orEmpty() + card))
        val s = state.copy(
            ck = ck.copy(decks = decks, progressHands = hands, progressCounts = hands.map { it.size }),
            log = state.log + "Seat $seat gives up a progress card.",
        )
        return finishChore(s)
    }

    private fun applyAqueduct(state: CatanState, seat: Int, move: TakeAqueduct): CatanState {
        val s = adjust(state, seat, mapOf(Good.of(move.resource) to 1), 1)
        return finishChore(s.copy(log = s.log + "Seat $seat's aqueduct brings a ${good(Good.of(move.resource))}."))
    }

    private fun applyRemoveKnight(state: CatanState, seat: Int, move: RemoveKnight): CatanState {
        val ck = state.ck!!
        val chore = ck.chores.first() as RemoveKnightChore
        val gone = knightAt(state, move.vertex)!!
        var s = withKnights(state, ck.knights.filter { it.vertex != move.vertex })
        s = s.copy(log = s.log + "Seat $seat removes a knight, at seat ${chore.by}'s bidding.")
        // The player who played the card replaces it with one of the same strength, else a basic.
        val level = when {
            levelCount(s, chore.by, gone.level) < KNIGHTS_PER_LEVEL -> gone.level
            levelCount(s, chore.by, 1) < KNIGHTS_PER_LEVEL -> 1
            else -> 0
        }
        val placing = if (level > 0) listOf(PlaceKnightChore(chore.by, level, gone.active)) else emptyList()
        return finishAfterPop(pushFront(pop(s), placing))
    }

    private fun applyPlaceKnight(state: CatanState, seat: Int, move: PlaceKnight): CatanState {
        val chore = state.ck!!.chores.first() as PlaceKnightChore
        val knight = Knight(
            vertex = move.vertex,
            owner = seat,
            level = chore.level,
            active = chore.active,
            activatedTurn = if (chore.active) state.turnNumber else 0,
        )
        val s = withKnights(state, state.ck.knights + knight).let {
            it.copy(log = it.log + "Seat $seat places a free knight at ${move.vertex}.")
        }
        return finishChore(s)
    }

    private fun applySpyTake(state: CatanState, seat: Int, move: SpyTake): CatanState {
        val ck = state.ck!!
        val chore = ck.chores.first() as SpyChore
        val card = ck.progressHands[chore.target].first { it.id == move.card }
        val hands = ck.progressHands.toMutableList().also {
            it[chore.target] = it[chore.target].filter { c -> c.id != move.card }
            it[seat] = it[seat] + card
        }
        val s = state.copy(
            ck = ck.copy(progressHands = hands, progressCounts = hands.map { it.size }),
            log = state.log + "Seat $seat spies on seat ${chore.target} and takes a progress card.",
        )
        // A fifth card has to be given back at once.
        return finishAfterPop(pushFront(pop(s), listOf(DropProgressChore(seat))))
    }

    // -----------------------------------------------------------------------
    // Progress cards
    // -----------------------------------------------------------------------

    private fun drawProgress(state: CatanState, seat: Int, track: Track): CatanState {
        val ck = state.ck!!
        val deck = ck.decks[track].orEmpty()
        if (deck.isEmpty()) return state
        val card = deck.first()
        val decks = ck.decks + (track to deck.drop(1))
        if (card.kind.scoresAtOnce) {
            // A victory-point card is laid face up at once and never held.
            val vp = ck.progressVp.toMutableList().also { it[seat] += 1 }
            return state.copy(
                ck = ck.copy(decks = decks, progressVp = vp),
                log = state.log + "Seat $seat draws and lays down ${progressName(card.kind)} — one point.",
            )
        }
        val hands = ck.progressHands.toMutableList().also { it[seat] = it[seat] + card }
        var s = state.copy(
            ck = ck.copy(decks = decks, progressHands = hands, progressCounts = hands.map { it.size }),
            log = state.log + "Seat $seat draws a ${trackName(track)} progress card.",
        )
        if (hands[seat].size > PROGRESS_HAND_MAX) {
            s = enqueue(s, listOf(DropProgressChore(seat)))
        }
        return s
    }

    private fun applyProgress(state: CatanState, seat: Int, move: PlayProgress): CatanState {
        val ck = state.ck!!
        val card = ck.progressHands[seat].first { it.id == move.card }
        val back = backFor(state.phase)

        // The card leaves the hand for the bottom of its deck, and the play resolves.
        val hands = ck.progressHands.toMutableList().also {
            it[seat] = it[seat].filter { c -> c.id != card.id }
        }
        val track = card.kind.track
        var s = state.copy(
            ck = ck.copy(
                progressHands = hands,
                progressCounts = hands.map { it.size },
                decks = ck.decks + (track to (ck.decks[track].orEmpty() + card)),
                back = back,
            ),
            log = state.log + "Seat $seat plays ${progressName(card.kind)}.",
        )
        val vp = publicVictoryPoints(s)
        val others = (0 until s.playerCount).filter { it != seat }
        // Opponents in the order they would act: clockwise from the player.
        val clockwise = (1 until s.playerCount).map { (seat + it) % s.playerCount }

        when (card.kind) {
            ProgressType.ALCHEMIST -> s = s.copy(ck = s.ck!!.copy(alchemist = move.dice))

            ProgressType.CRANE -> s = s.copy(ck = s.ck!!.copy(crane = true))

            ProgressType.ENGINEER -> s = applyWall(s, seat, move.vertex!!, free = true)

            ProgressType.INVENTOR -> {
                val a = move.hexA!!
                val b = move.hexB!!
                val numbers = s.numbers.toMutableList().also {
                    val tmp = it[a]
                    it[a] = it[b]
                    it[b] = tmp
                }
                s = s.copy(numbers = numbers, log = s.log + "The tokens on two hexes trade places.")
            }

            ProgressType.IRRIGATION -> s = harvest(s, seat, Terrain.FIELDS, Good.GRAIN)

            ProgressType.MINING -> s = harvest(s, seat, Terrain.MOUNTAINS, Good.ORE)

            ProgressType.MEDICINE -> {
                s = pay(s, seat, MEDICINE_COST)
                s = s.copy(
                    buildings = s.buildings.toMutableList().also {
                        it[move.vertex!!] = CatanBuilding(BuildingType.CITY, seat)
                    },
                    log = s.log + "Seat $seat raises a city at ${move.vertex} at a discount.",
                )
                s = claimMetropolises(s, seat, back)
            }

            ProgressType.ROAD_BUILDING ->
                s = s.copy(phase = CatanPhase.FREE_ROADS, pendingFreeRoads = 2)

            ProgressType.SMITH -> s = enqueue(s, listOf(SmithChore(seat, 2)), back)

            ProgressType.BISHOP ->
                s = s.copy(phase = CatanPhase.ROBBER, ck = s.ck!!.copy(bishop = true))

            ProgressType.DESERTER -> s = enqueue(s, listOf(RemoveKnightChore(move.target!!, seat)), back)

            ProgressType.DIPLOMAT -> {
                val edge = move.edge!!
                val owner = s.roads[edge]
                s = s.copy(roads = s.roads.toMutableList().also { it[edge] = NO_PLAYER })
                s = CatanRules.refreshLongestRoad(s)
                s = s.copy(log = s.log + "A road of seat $owner is removed.")
                if (owner == seat && CatanRules.roadMoves(s, seat).isNotEmpty()) {
                    s = s.copy(phase = CatanPhase.FREE_ROADS, pendingFreeRoads = 1)
                }
            }

            ProgressType.INTRIGUE -> {
                val driven = knightAt(s, move.vertex!!)!!
                s = withKnights(s, s.ck!!.knights.filter { it.vertex != driven.vertex })
                s = s.copy(log = s.log + "Seat $seat's intrigue drives off a knight of seat ${driven.owner}.")
                s = enqueue(s, listOf(RelocateChore(driven.owner, driven)), back)
            }

            ProgressType.SABOTEUR -> {
                val chores = clockwise.filter { vp[it] >= vp[seat] }
                    .map { DiscardChore(it, goodsCount(s, it) / 2) }
                s = enqueue(s, chores, back)
            }

            ProgressType.SPY -> s = enqueue(s, listOf(SpyChore(seat, move.target!!)), back)

            ProgressType.WARLORD -> {
                val knights = s.ck!!.knights.map {
                    if (it.owner == seat && !it.active) it.copy(active = true, activatedTurn = s.turnNumber) else it
                }
                s = withKnights(s, knights)
            }

            ProgressType.WEDDING -> {
                val chores = clockwise.filter { vp[it] > vp[seat] }
                    .map { GiveChore(it, minOf(2, goodsCount(s, it)), to = seat) }
                s = enqueue(s, chores, back)
            }

            ProgressType.COMMERCIAL_HARBOR -> {
                val reward = move.good!!
                val takers = clockwise.filter { commodityCount(s, it) > 0 }
                    .take(goodsOf(s, seat)[reward] ?: 0)
                s = enqueue(
                    s,
                    takers.map { GiveChore(it, 1, to = seat, commoditiesOnly = true, reward = reward) },
                    back,
                )
            }

            ProgressType.MASTER_MERCHANT -> {
                s = give(s, move.target!!, seat, move.goods!!)
                s = s.copy(log = s.log + "Seat $seat takes ${describe(move.goods)} from seat ${move.target}.")
            }

            ProgressType.MERCHANT -> {
                s = s.copy(ck = s.ck!!.copy(merchant = MerchantAt(seat, move.hexA!!)))
                s = s.copy(log = s.log + "Seat $seat takes the merchant.")
            }

            ProgressType.MERCHANT_FLEET -> s = s.copy(ck = s.ck!!.copy(fleet = move.good))

            ProgressType.RESOURCE_MONOPOLY -> s = monopoly(s, seat, move.good!!, 2, others)

            ProgressType.TRADE_MONOPOLY -> s = monopoly(s, seat, move.good!!, 1, others)

            ProgressType.PRINTER, ProgressType.CONSTITUTION -> Unit
        }
        return s
    }

    /** Irrigation and Mining: two cards for each matching hex beside any building, as the bank allows. */
    private fun harvest(state: CatanState, seat: Int, terrain: Terrain, good: Good): CatanState {
        val want = 2 * hexesNextTo(state, seat, terrain).size
        val got = minOf(want, supply(state, good))
        if (got <= 0) return state
        return adjust(state, seat, mapOf(good to got), 1).let {
            it.copy(log = it.log + "Seat $seat takes $got ${good(good)} from the land.")
        }
    }

    private fun monopoly(state: CatanState, seat: Int, good: Good, each: Int, others: List<Int>): CatanState {
        var s = state
        var seized = 0
        for (other in others) {
            val take = minOf(each, goodsOf(s, other)[good] ?: 0)
            if (take == 0) continue
            s = give(s, other, seat, List(take) { good })
            seized += take
        }
        return s.copy(log = s.log + "Seat $seat seizes $seized ${good(good)}.")
    }

    // -----------------------------------------------------------------------
    // The roll
    // -----------------------------------------------------------------------

    /**
     * Rolls the two number dice and the event die, resolves the event, and goes
     * on to production (or the robber) once every chore the event raised is
     * answered.
     */
    fun applyRoll(state: CatanState, seat: Int, move: RollDice): CatanState {
        val ck = state.ck!!
        val rng = Random(state.seed * 1_000_003L + state.rngStep)
        val yellow = rng.nextInt(6) + 1
        val red = rng.nextInt(6) + 1
        val face = when (rng.nextInt(6)) {
            0, 1, 2 -> EventFace.SHIP
            3 -> EventFace.TRADE
            4 -> EventFace.POLITICS
            else -> EventFace.SCIENCE
        }
        val dice = ck.alchemist ?: move.forced ?: listOf(yellow, red)
        val event = move.event ?: face
        var s = state.copy(
            lastDice = dice,
            rngStep = state.rngStep + 1,
            ck = ck.copy(eventDie = event, alchemist = null, back = Back.AFTER_EVENT),
        )
        s = s.copy(log = s.log + "Seat $seat rolls ${dice.joinToString(" + ")} and the event die shows ${eventName(event)}.")

        s = when (event) {
            EventFace.SHIP -> advanceBarbarians(s)
            else -> drawForGate(s, Track.valueOf(event.name), red = dice[1])
        }
        return if (s.ck!!.chores.isNotEmpty()) s else afterEvent(s)
    }

    private fun drawForGate(state: CatanState, track: Track, red: Int): CatanState {
        var s = state
        val order = (0 until s.playerCount).map { (s.turn + it) % s.playerCount }
        for (seat in order) {
            val level = improvement(s, seat, track)
            if (level >= 1 && red <= level) s = drawProgress(s, seat, track)
        }
        return s
    }

    private fun advanceBarbarians(state: CatanState): CatanState {
        val ck = state.ck!!
        val left = ck.barbarians - 1
        if (left > 0) {
            return state.copy(
                ck = ck.copy(barbarians = left),
                log = state.log + "The barbarians sail nearer: $left ${if (left == 1) "step" else "steps"} away.",
            )
        }
        return attack(state)
    }

    private fun attack(state: CatanState): CatanState {
        val ck = state.ck!!
        val cities = state.buildings.count { it?.type == BuildingType.CITY }
        val strengths = (0 until state.playerCount).map { strength(state, it) }
        val defence = strengths.sum()
        var s = state.copy(
            ck = ck.copy(
                barbarians = BARBARIAN_STEPS,
                attacked = true,
                knights = ck.knights.map { it.copy(active = false) },
            ),
        )
        val chores = mutableListOf<Chore>()
        if (defence >= cities) {
            val top = strengths.max()
            val champions = strengths.indices.filter { strengths[it] == top && top > 0 }
            s = s.copy(
                ck = s.ck!!.copy(lastAttack = "Catan held: knights $defence against barbarians $cities."),
                log = s.log + "The barbarians land, $cities strong, against $defence in knights — Catan holds.",
            )
            if (champions.size == 1) {
                val seat = champions.first()
                val defenders = s.ck!!.defenderVp.toMutableList().also { it[seat] += 1 }
                s = s.copy(
                    ck = s.ck!!.copy(defenderVp = defenders),
                    log = s.log + "Seat $seat is named Defender of Catan — one point.",
                )
            } else {
                champions.forEach { chores += PickDeckChore(it) }
            }
        } else {
            s = s.copy(
                ck = s.ck!!.copy(lastAttack = "Catan fell: knights $defence against barbarians $cities."),
                log = s.log + "The barbarians land, $cities strong, against $defence in knights — Catan falls.",
            )
            val eligible = (0 until s.playerCount).filter { plainCities(s, it).isNotEmpty() }
            if (eligible.isNotEmpty()) {
                val weakest = eligible.minOf { strengths[it] }
                for (seat in eligible.filter { strengths[it] == weakest }) {
                    val cityList = plainCities(s, seat)
                    if (cityList.size == 1) {
                        s = pillage(s, seat, cityList.first())
                    } else {
                        chores += PillageChore(seat)
                    }
                }
            }
        }
        return enqueue(s, chores, Back.AFTER_EVENT)
    }

    /** The event is over (and any chores it raised answered): now the dice pay out, or the robber stirs. */
    private fun afterEvent(state: CatanState): CatanState {
        val total = state.lastDice.sum()
        return if (total == 7) seven(state) else production(state, total)
    }

    private fun seven(state: CatanState): CatanState {
        val chores = (0 until state.playerCount).mapNotNull { seat ->
            val held = goodsCount(state, seat)
            if (held > handLimit(state, seat)) DiscardChore(seat, held / 2) else null
        }
        val s = state.copy(log = state.log + "A seven — the robber rides.")
        val queued = enqueue(s, chores, Back.AFTER_DISCARDS)
        return if (queued.ck!!.chores.isNotEmpty()) queued else afterSevenDiscards(queued)
    }

    private fun afterSevenDiscards(state: CatanState): CatanState {
        val ck = state.ck!!
        return if (ck.attacked) {
            state.copy(phase = CatanPhase.ROBBER, ck = ck.copy(back = Back.PLAYING))
        } else {
            state.copy(
                phase = CatanPhase.PLAYING,
                ck = ck.copy(back = Back.PLAYING),
                log = state.log + "The robber has not yet been woken; nothing is stolen.",
            )
        }
    }

    private fun production(state: CatanState, number: Int): CatanState {
        val gains = List(state.playerCount) { mutableMapOf<Good, Int>() }
        for (h in 0 until state.topo.HEX_COUNT) {
            if (state.numbers[h] != number || h == state.robber) continue
            val terrain = state.terrains[h]
            val resource = terrain.produces ?: continue
            val commodity = commodityOf(terrain)
            for (v in state.topo.HEX_CORNERS[h]) {
                val building = state.buildings[v] ?: continue
                val mine = gains[building.owner]
                fun add(good: Good, n: Int) { mine[good] = (mine[good] ?: 0) + n }
                if (building.type == BuildingType.SETTLEMENT) {
                    add(Good.of(resource), 1)
                } else if (commodity == null) {
                    add(Good.of(resource), 2) // hills and fields pay a city double
                } else {
                    add(Good.of(resource), 1)
                    add(Good.of(commodity), 1)
                }
            }
        }
        // A bank short of a card pays it in full to nobody, unless exactly one
        // seat is owed it, who takes what is left.
        for (good in Good.entries) {
            val owed = gains.sumOf { it[good] ?: 0 }
            val bank = supply(state, good)
            if (owed <= bank) continue
            val due = gains.indices.filter { (gains[it][good] ?: 0) > 0 }
            if (due.size == 1) gains[due.first()][good] = bank else gains.forEach { it.remove(good) }
        }

        var s = state
        val notes = mutableListOf<String>()
        for (seat in 0 until s.playerCount) {
            val got = gains[seat].filterValues { it > 0 }
            if (got.isEmpty()) continue
            s = adjust(s, seat, got, 1)
            notes += "seat $seat takes ${describeCounts(got)}"
        }
        val said = if (notes.isEmpty()) "nothing for anyone" else notes.joinToString(", ")
        s = s.copy(log = s.log + "The dice pay: $said.")
        if (state.isSea) s = SeaRules.payCloth(s, number)

        // The aqueduct: a seat that was paid nothing may take a resource of its choice.
        val order = (0 until s.playerCount).map { (s.turn + it) % s.playerCount }
        val dry = order.filter { seat ->
            improvement(s, seat, Track.SCIENCE) >= IMPROVEMENT_POWER_LEVEL && gains[seat].values.sum() == 0
        }
        val queued = enqueue(s, dry.map { AqueductChore(it) }, Back.AFTER_PRODUCTION)
        val next = if (queued.ck!!.chores.isNotEmpty()) queued else queued.copy(phase = CatanPhase.PLAYING)
        // Gold is chosen before anything else; the chores (and then play) wait behind it.
        val gold = if (state.isSea) CatanRules.goldOwed(state, number) else emptyList()
        if (gold.isEmpty()) return next
        return SeaRules.settleGold(next.copy(sea = next.sea!!.copy(gold = gold, afterGold = next.phase)))
    }

    // -----------------------------------------------------------------------
    // Turn bookkeeping and the shared moves
    // -----------------------------------------------------------------------

    /** What carries over when the turn passes: nothing that was only good for one turn. */
    fun endTurn(state: CatanState): CatanState = state.copy(
        ck = state.ck!!.copy(crane = false, fleet = null, alchemist = null, bishop = false, goodsOffer = null),
    )

    /** Called after every move: a seat on the clock that has reached the target wins. */
    fun settle(state: CatanState): CatanState = when (state.phase) {
        CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND, CatanPhase.CHORE, CatanPhase.GAME_OVER -> state
        else -> CatanRules.checkWin(state)
    }

    /**
     * What the host may show [seat]: decks hidden, other seats' progress hands
     * emptied, except the one a spy is looking at.
     */
    fun viewFor(state: CatanState, seat: Int): CatanState {
        val ck = state.ck ?: return state
        val spied = (ck.chores.firstOrNull() as? SpyChore)?.takeIf { it.seat == seat }?.target
        return state.copy(
            ck = ck.copy(
                decks = ck.decks.mapValues { emptyList() },
                progressHands = ck.progressHands.mapIndexed { i, hand ->
                    if (i == seat || i == spied) hand else emptyList()
                },
            ),
        )
    }

    // -----------------------------------------------------------------------
    // Wording
    // -----------------------------------------------------------------------

    fun good(good: Good): String = good.name.lowercase()

    private fun describe(cards: List<Good>): String = describeCounts(countGoods(cards))

    private fun describeCounts(counts: Map<Good, Int>): String =
        counts.entries.joinToString(" + ") { (g, n) -> "$n ${good(g)}" }.ifEmpty { "nothing" }

    fun progressName(kind: ProgressType): String =
        kind.name.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

    private fun eventName(face: EventFace): String = when (face) {
        EventFace.SHIP -> "a ship"
        EventFace.TRADE -> "the yellow trade gate"
        EventFace.POLITICS -> "the blue politics gate"
        EventFace.SCIENCE -> "the green science gate"
    }

    private fun terrainName(terrain: Terrain): String = terrain.name.lowercase()
}
