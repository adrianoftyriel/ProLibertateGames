package org.prolibertate.games.game.catan

import kotlin.random.Random

/**
 * Pure state-machine rules for Traders & Barbarians: all 4 variants and all 5 scenarios.
 * Called from [CatanRules] whenever `state.isTb`.
 *
 * See `docs/RULES-catan-tb.md`.
 */
internal object CatanTbRules {

    const val MAX_BRIDGES = 3
    const val MAX_FISH_TOKENS = 7
    const val MAX_GOLD_TRADES_PER_TURN = 2
    const val MAX_BARBARIANS_PER_HEX = 3
    const val MAX_TB_KNIGHTS_PER_PLAYER = 6
    const val MAX_CAMELS = 22

    val BRIDGE_COST: Map<Resource, Int> = mapOf(Resource.LUMBER to 1, Resource.BRICK to 2)

    fun upgradeCost(currentLevel: Int): Map<Resource, Int>? = when (currentLevel) {
        1, 2 -> mapOf(Resource.LUMBER to 1, Resource.ORE to 1, Resource.WOOL to 1)
        3, 4 -> mapOf(Resource.LUMBER to 2, Resource.ORE to 1, Resource.WOOL to 1)
        else -> null
    }

    fun wagonMpForLevel(level: Int): Int = when (level) {
        1 -> 4
        2 -> 5
        3 -> 6
        4 -> 7
        else -> 8
    }

    fun deliveryGoldForLevel(level: Int): Int = level.coerceIn(1, 5)

    fun driveOffTargetRoll(level: Int): Int = when (level) {
        2 -> 6
        3 -> 5
        4 -> 4
        5 -> 3
        else -> 7 // impossible on 1d6
    }

    // -----------------------------------------------------------------------
    // Turn / Seat ownership
    // -----------------------------------------------------------------------

    fun currentSeat(state: CatanState): Int? {
        val tb = state.tb ?: return null
        return when (state.phase) {
            CatanPhase.TB_CARAVAN_BID -> tb.caravanBidOrder.firstOrNull()
            CatanPhase.TB_CARAVAN_PLACE -> tb.caravanWinner
            CatanPhase.TB_EVENT_CHOICE -> tb.pendingEventChoice?.seatsPending?.firstOrNull()
            CatanPhase.TB_NEUTRAL_PLACE,
            CatanPhase.TB_FORCED_TRADE,
            CatanPhase.TB_WAGON_MOVE,
            CatanPhase.TB_KNIGHT_MOVE,
            -> state.turn
            else -> null
        }
    }

    // -----------------------------------------------------------------------
    // Legality
    // -----------------------------------------------------------------------

    fun isMoveStructurallyLegal(state: CatanState, seat: Int, move: CatanMove): Boolean? {
        val tb = state.tb ?: return null
        return when (move) {
            is CaravanBid -> {
                state.phase == CatanPhase.TB_CARAVAN_BID &&
                    tb.caravanBidOrder.firstOrNull() == seat &&
                    move.cards.all { it == Resource.WOOL || it == Resource.GRAIN } &&
                    state.holdsAll(seat, move.cards)
            }
            is GiveForcedTradeCards -> {
                state.phase == CatanPhase.TB_FORCED_TRADE &&
                    state.turn == seat &&
                    move.cards.size == tb.forcedTradeGiveCount &&
                    state.holdsAll(seat, move.cards)
            }
            else -> null
        }
    }

    fun legalMoves(state: CatanState, seat: Int): List<CatanMove> {
        val tb = state.tb ?: return emptyList()
        return when (state.phase) {
            CatanPhase.TB_CARAVAN_BID -> {
                // Enumerate simple canonical bids (0..min(3, held wool/grain)) for AI / move-list inspection;
                // CaravanBid is also structurally validated for arbitrary wool/grain multisets.
                val wool = state.resources[seat][Resource.WOOL] ?: 0
                val grain = state.resources[seat][Resource.GRAIN] ?: 0
                val moves = mutableListOf<CatanMove>(CaravanBid(emptyList()))
                for (w in 0..minOf(wool, 4)) {
                    for (g in 0..minOf(grain, 4)) {
                        if (w == 0 && g == 0) continue
                        moves += CaravanBid(List(w) { Resource.WOOL } + List(g) { Resource.GRAIN })
                    }
                }
                moves
            }

            CatanPhase.TB_CARAVAN_PLACE -> placeCamelMoves(state)

            CatanPhase.TB_NEUTRAL_PLACE -> neutralPlaceMoves(state)

            CatanPhase.TB_FORCED_TRADE -> {
                // Canonical combinations of size forcedTradeGiveCount
                enumerateCardChoices(state, seat, tb.forcedTradeGiveCount).map { GiveForcedTradeCards(it) }
            }

            CatanPhase.TB_EVENT_CHOICE -> eventChoiceMoves(state, seat)

            CatanPhase.TB_WAGON_MOVE -> wagonPhaseMoves(state, seat)

            CatanPhase.TB_KNIGHT_MOVE -> knightPhaseMoves(state, seat)

            else -> emptyList()
        }
    }

    fun playingExtras(state: CatanState, seat: Int): List<CatanMove> {
        val tb = state.tb ?: return emptyList()
        val moves = mutableListOf<CatanMove>()

        // Fishermen
        if (tb.scenario == TbScenario.FISHERMEN) {
            val totalFish = tb.fishTotal(seat)
            if (totalFish >= FishAction.MOVE_ROBBER.cost && state.robber != -1) {
                moves += SpendFish(FishAction.MOVE_ROBBER)
            }
            if (totalFish >= FishAction.STEAL_CARD.cost) {
                for (other in 0 until state.playerCount) {
                    if (other != seat && state.resourceCount(other) > 0) {
                        moves += SpendFish(FishAction.STEAL_CARD, targetSeat = other)
                    }
                }
            }
            if (totalFish >= FishAction.TAKE_RESOURCE.cost) {
                for (res in Resource.entries) {
                    if (CatanRules.bankSupply(state, res) > 0) {
                        moves += SpendFish(FishAction.TAKE_RESOURCE, resource = res)
                    }
                }
            }
            if (totalFish >= FishAction.FREE_ROAD.cost) {
                for (road in CatanRules.roadMoves(state, seat)) {
                    moves += SpendFish(FishAction.FREE_ROAD, edge = road.edge)
                }
            }
            if (totalFish >= FishAction.BUY_DEV_CARD.cost && state.devDeck.isNotEmpty()) {
                moves += SpendFish(FishAction.BUY_DEV_CARD)
            }
            if (tb.oldBootOwner == seat) {
                val pub = CatanRules.publicVictoryPoints(state)
                for (other in 0 until state.playerCount) {
                    if (other != seat && pub[other] >= pub[seat]) {
                        moves += PassOldBoot(other)
                    }
                }
            }
        }

        // Rivers
        if (tb.scenario == TbScenario.RIVERS) {
            if (CatanRules.affordable(state, seat, BRIDGE_COST)) {
                moves += bridgeMoves(state, seat)
            }
        }

        // Gold trading (Rivers, Barbarian Attack, Flagship)
        if (tb.scenario in setOf(TbScenario.RIVERS, TbScenario.BARBARIAN_ATTACK, TbScenario.TRADERS_AND_BARBARIANS)) {
            if (tb.gold[seat] >= 2 && tb.goldTradesThisTurn < MAX_GOLD_TRADES_PER_TURN) {
                for (res in Resource.entries) {
                    if (CatanRules.bankSupply(state, res) > 0) {
                        moves += TradeGoldForResource(res)
                    }
                }
            }
        }

        // Katan for Two trade tokens & knight discard
        if (TbVariant.TWO_PLAYER in tb.variants && state.playerCount == 2) {
            val other = 1 - seat
            val myVp = CatanRules.victoryPoints(state, seat)
            val otherVp = CatanRules.victoryPoints(state, other)
            val tokenCost = if (myVp <= otherVp) 1 else 2
            val desertHex = findReturnHex(state)
            if (tb.tradeTokens[seat] >= tokenCost) {
                if (state.resourceCount(other) > 0) {
                    moves += UseTradeTokenForcedTrade
                }
                if (desertHex >= 0 && state.robber != desertHex) {
                    moves += UseTradeTokenRobber
                }
            }
            if (!tb.knightDiscardedThisTurn && state.knightsPlayed[seat] > 0) {
                moves += DiscardKnightForTokens
            }
        }

        // Barbarian Attack scenario dev cards
        if (tb.scenario == TbScenario.BARBARIAN_ATTACK && !state.devCardPlayedThisTurn) {
            val castleHex = state.terrains.indexOf(Terrain.CASTLE)
            val occupiedEdges = tb.tbKnights.map { it.edge }.toSet()
            val canPlaceMore = tb.tbKnights.count { it.owner == seat } < MAX_TB_KNIGHTS_PER_PLAYER
            for (card in tb.tbDevHands[seat]) {
                if (card.boughtTurn == state.turnNumber) continue
                when (card.type) {
                    TbDevCardType.KNIGHTHOOD -> if (canPlaceMore && castleHex >= 0) {
                        hexEdges(state.topo, castleHex)
                            .filter { it !in occupiedEdges }
                            .forEach { e -> moves += PlayTbDevCard(card.id, edge = e) }
                    }
                    TbDevCardType.SWIFT_KNIGHT -> if (canPlaceMore) {
                        (0 until state.topo.EDGE_COUNT)
                            .filter { state.topo.edgeLand[it] && it !in occupiedEdges }
                            .forEach { e -> moves += PlayTbDevCard(card.id, edge = e) }
                    }
                    TbDevCardType.TREASON -> {
                        val occupiedHexes = tb.barbariansOnHex.filterValues { it > 0 }.keys.toList()
                        val openCoastal = tb.barbariansOnHex.filterValues { it < MAX_BARBARIANS_PER_HEX }.keys.toList()
                        if (occupiedHexes.size >= 2 && openCoastal.size >= 2) {
                            // Enumerate valid pairs cleanly (bounded: max 12 coastal hexes)
                            val rem1 = occupiedHexes[0]
                            val rem2 = occupiedHexes[1]
                            val dests = openCoastal.filter { it != rem1 && it != rem2 }
                            if (dests.size >= 2) {
                                moves += PlayTbDevCard(card.id, removeHexes = listOf(rem1, rem2), placeHexes = listOf(dests[0], dests[1]))
                            } else {
                                val anyTwo = openCoastal.take(2)
                                moves += PlayTbDevCard(card.id, removeHexes = listOf(rem1, rem2), placeHexes = anyTwo)
                            }
                        } else {
                            // Take from supply onto open coastal hexes
                            val anyTwo = openCoastal.take(2)
                            if (anyTwo.size == 2) {
                                moves += PlayTbDevCard(card.id, removeHexes = emptyList(), placeHexes = anyTwo)
                            }
                        }
                    }
                    TbDevCardType.VICTORY_POINT -> Unit
                }
            }
        }

        // Flagship T&B: upgrade baggage train
        if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS) {
            val wagon = tb.wagons.getOrNull(seat)
            if (wagon != null) {
                val cost = upgradeCost(wagon.level)
                if (cost != null && CatanRules.affordable(state, seat, cost)) {
                    moves += UpgradeBaggageTrain
                }
            }
        }

        return moves
    }

    // -----------------------------------------------------------------------
    // Robber / Friendly Robber / Flagship Barbarian-Robber
    // -----------------------------------------------------------------------

    fun robberMoves(state: CatanState, seat: Int): List<CatanMove> {
        val tb = state.tb ?: return emptyList()
        // Flagship T&B replaces the robber with moving one of the 3 barbarians on edges.
        if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS) {
            return flagshipSevenMoves(state, seat)
        }

        val friendly = TbVariant.FRIENDLY_ROBBER in tb.variants
        val pub = if (friendly) CatanRules.publicVictoryPoints(state) else emptyList()
        val moves = mutableListOf<MoveRobber>()

        for (h in 0 until state.topo.HEX_COUNT) {
            if (h == state.robber || !state.topo.land[h] || state.terrains[h] == Terrain.FOG || state.terrains[h] == Terrain.FORTRESS) continue
            val adjacentOwners = state.topo.HEX_CORNERS[h].mapNotNull { state.buildings[it]?.owner }.distinct()
            if (friendly && adjacentOwners.any { it != seat && pub[it] <= 2 }) continue
            val victims = adjacentOwners
                .filter { it != seat && (!friendly || pub[it] > 2) && state.resourceCount(it) > 0 }
            if (victims.isEmpty()) {
                moves += MoveRobber(state.topo.HEXES[h])
            } else {
                victims.forEach { moves += MoveRobber(state.topo.HEXES[h], it) }
            }
        }

        // If Friendly Robber ruled out every hex, allow placing on desert/lake/oasis/castle/swamp or any non-current hex without stealing.
        if (moves.isEmpty()) {
            val fallback = findReturnHex(state).takeIf { it >= 0 && it != state.robber }
                ?: (0 until state.topo.HEX_COUNT).firstOrNull { it != state.robber && state.topo.land[it] }
                ?: 0
            moves += MoveRobber(state.topo.HEXES[fallback])
        }
        return moves
    }

    private fun flagshipSevenMoves(state: CatanState, seat: Int): List<CatanMove> {
        val tb = state.tb!!
        val friendly = TbVariant.FRIENDLY_ROBBER in tb.variants
        val pub = if (friendly) CatanRules.publicVictoryPoints(state) else emptyList()
        val emptyEdges = (0 until state.topo.EDGE_COUNT).filter {
            state.topo.edgeLand[it] && it !in tb.barbariansOnEdge
        }
        val moves = mutableListOf<MoveBarbarianSeven>()
        for (from in tb.barbariansOnEdge) {
            for (to in emptyEdges) {
                val (a, b) = state.topo.EDGE_VERTICES[to]
                val candidates = buildSet {
                    state.roads[to].takeIf { it != NO_PLAYER && it != seat }?.let(::add)
                    state.buildings[a]?.owner?.takeIf { it != seat }?.let(::add)
                    state.buildings[b]?.owner?.takeIf { it != seat }?.let(::add)
                }.filter { (!friendly || pub[it] > 2) && state.resourceCount(it) > 0 }
                if (candidates.isEmpty()) {
                    moves += MoveBarbarianSeven(from, to)
                } else {
                    candidates.forEach { moves += MoveBarbarianSeven(from, to, it) }
                }
            }
        }
        return moves
    }

    // -----------------------------------------------------------------------
    // Roll & Event Cards & Katan for Two double roll
    // -----------------------------------------------------------------------

    fun applyRoll(state: CatanState, seat: Int, move: RollDice): CatanState {
        val tb = state.tb!!
        val useEventCards = TbVariant.EVENT_CARDS in tb.variants && !state.isCk && move.forced == null

        if (useEventCards) {
            return applyEventCardRoll(state, seat)
        }

        val dice = move.forced ?: CatanRules.derivedDice(state)
        var total = dice[0] + dice[1]
        var step = state.rngStep + 1
        var finalDice = dice

        // Katan for Two: 2nd roll of the turn cannot equal the 1st roll's number.
        val isTwoP = TbVariant.TWO_PLAYER in tb.variants && state.playerCount == 2
        if (isTwoP && tb.twoPlayerRollsLeft == 1 && tb.firstRollNumber != null && move.forced == null) {
            var guard = 0
            while (total == tb.firstRollNumber && guard < 30) {
                val rng = Random(state.seed * 1_000_003L + step)
                finalDice = listOf(rng.nextInt(6) + 1, rng.nextInt(6) + 1)
                total = finalDice[0] + finalDice[1]
                step++
                guard++
            }
        }

        var s = state.copy(lastDice = finalDice, rngStep = step)
        if (isTwoP) {
            val nextRollsLeft = (tb.twoPlayerRollsLeft - 1).coerceAtLeast(0)
            s = s.copy(
                tb = tb.copy(
                    twoPlayerRollsLeft = nextRollsLeft,
                    firstRollNumber = if (tb.twoPlayerRollsLeft == 2) total else tb.firstRollNumber,
                ),
            )
        }

        return resolveNumberRoll(s, seat, total)
    }

    private fun applyEventCardRoll(state: CatanState, seat: Int): CatanState {
        var tb = state.tb!!
        var deck = tb.eventDeck.toMutableList()
        var discard = tb.eventDiscard.toMutableList()
        var step = state.rngStep

        val isTwoP = TbVariant.TWO_PLAYER in tb.variants && state.playerCount == 2
        var drawn: EventCard? = null
        var guard = 0
        while (guard < 45) {
            guard++
            if (deck.isEmpty()) {
                deck = CatanTbBoard.buildEventDeck(Random(state.seed + step)).toMutableList()
                discard.clear()
                step++
            }
            val top = deck.removeAt(0)
            if (top.isNewYear) {
                val combined = (deck + discard).filterNot { it.isNewYear }.shuffled(Random(state.seed + step))
                step++
                val newDeck = combined.toMutableList()
                val idx = (newDeck.size - 5).coerceAtLeast(0) + Random(state.seed + step).nextInt(minOf(6, newDeck.size + 1))
                step++
                newDeck.add(idx.coerceIn(0, newDeck.size), top)
                deck = newDeck
                discard.clear()
                continue
            }
            discard += top
            if (isTwoP && tb.twoPlayerRollsLeft == 1 && tb.firstRollNumber != null && top.number == tb.firstRollNumber && deck.isNotEmpty()) {
                continue
            }
            drawn = top
            break
        }
        val card = drawn ?: EventCard(0, 6, EventCardType.NONE)
        val nextRollsLeft = if (isTwoP) (tb.twoPlayerRollsLeft - 1).coerceAtLeast(0) else 0
        val nextFirstRoll = if (isTwoP && tb.twoPlayerRollsLeft == 2) card.number else tb.firstRollNumber
        val dicePair = numberToDicePair(card.number)

        var s = state.copy(
            lastDice = dicePair,
            rngStep = step,
            tb = tb.copy(
                eventDeck = deck,
                eventDiscard = discard,
                lastEvent = card,
                twoPlayerRollsLeft = nextRollsLeft,
                firstRollNumber = nextFirstRoll,
            ),
            log = state.log + "Event card: ${card.type.title} (${card.number}).",
        )

        return applyEventEffectAndThenProduce(s, seat, card)
    }

    private fun applyEventEffectAndThenProduce(state: CatanState, seat: Int, card: EventCard): CatanState {
        val n = state.playerCount
        when (card.type) {
            EventCardType.NONE, EventCardType.EPIDEMIC -> {
                return resolveNumberRoll(state, seat, card.number, epidemic = card.type == EventCardType.EPIDEMIC)
            }

            EventCardType.ROBBER_FLEES -> {
                val home = findReturnHex(state)
                val moved = if (home >= 0) state.copy(robber = home, log = state.log + "The robber flees back to the desert.") else state
                return resolveNumberRoll(moved, seat, card.number)
            }

            EventCardType.EARTHQUAKE -> {
                var s = state
                for (p in 0 until n) {
                    val ownRoads = s.roads.indices.filter { s.roads[it] == p }
                    if (ownRoads.size <= 2) continue
                    val openRoad = ownRoads.firstOrNull { e ->
                        val (a, b) = s.topo.EDGE_VERTICES[e]
                        (s.buildings[a]?.owner != p && s.topo.VERTEX_EDGES[a].none { it != e && s.roads[it] == p }) ||
                            (s.buildings[b]?.owner != p && s.topo.VERTEX_EDGES[b].none { it != e && s.roads[it] == p })
                    } ?: ownRoads.last()
                    s = s.copy(
                        roads = s.roads.toMutableList().also { it[openRoad] = NO_PLAYER },
                        log = s.log + "Earthquake destroys seat $p's road on $openRoad.",
                    )
                }
                s = CatanRules.refreshLongestRoad(s)
                return resolveNumberRoll(s, seat, card.number)
            }

            EventCardType.CALM_SEA -> {
                val scores = (0 until n).map { CatanRules.harbourPoints(state, it) }
                val best = scores.maxOrNull() ?: 0
                val winners = if (best > 0) (0 until n).filter { scores[it] == best } else emptyList()
                return startEventChoiceOrProduce(state, seat, card, winners, needsTarget = false, needsRes = true)
            }

            EventCardType.TRADE_ADVANTAGE -> {
                val winners = listOfNotNull(state.longestRoadOwner)
                return startEventChoiceOrProduce(state, seat, card, winners, needsTarget = false, needsRes = true)
            }

            EventCardType.TOURNAMENT -> {
                val best = state.knightsPlayed.maxOrNull() ?: 0
                val winners = if (best > 0) (0 until n).filter { state.knightsPlayed[it] == best } else emptyList()
                return startEventChoiceOrProduce(state, seat, card, winners, needsTarget = false, needsRes = true)
            }

            EventCardType.PLENTIFUL_YEAR -> {
                val order = (0 until n).map { (seat + it) % n }
                return startEventChoiceOrProduce(state, seat, card, order, needsTarget = false, needsRes = true)
            }

            EventCardType.GOOD_NEIGHBORS -> {
                val givers = (0 until n).map { (seat + it) % n }.filter { state.resourceCount(it) > 0 }
                return startEventChoiceOrProduce(state, seat, card, givers, needsTarget = false, needsRes = true)
            }

            EventCardType.NEIGHBORLY_ASSISTANCE -> {
                val pub = CatanRules.publicVictoryPoints(state)
                val minVp = pub.min()
                val maxVp = pub.max()
                val targetsExist = (0 until n).any { pub[it] > minVp && state.resourceCount(it) > 0 }
                val takers = if (minVp < maxVp && targetsExist) (0 until n).filter { pub[it] == minVp } else emptyList()
                return startEventChoiceOrProduce(state, seat, card, takers, needsTarget = true, needsRes = false)
            }

            EventCardType.CONFLICT -> {
                val best = state.knightsPlayed.maxOrNull() ?: 0
                val leaders = (0 until n).filter { state.knightsPlayed[it] == best }
                val unique = leaders.singleOrNull()?.takeIf { best > 0 }
                val victimsExist = unique != null && (0 until n).any { it != unique && state.resourceCount(it) > 0 }
                val choosers = if (unique != null && victimsExist) listOf(unique) else emptyList()
                return startEventChoiceOrProduce(state, seat, card, choosers, needsTarget = true, needsRes = false)
            }
        }
    }

    private fun startEventChoiceOrProduce(
        state: CatanState,
        turnSeat: Int,
        card: EventCard,
        seats: List<Int>,
        needsTarget: Boolean,
        needsRes: Boolean,
    ): CatanState {
        val bankHasAny = Resource.entries.any { CatanRules.bankSupply(state, it) > 0 }
        if (seats.isEmpty() || (needsRes && card.type != EventCardType.GOOD_NEIGHBORS && !bankHasAny)) {
            return resolveNumberRoll(state, turnSeat, card.number)
        }
        return state.copy(
            phase = CatanPhase.TB_EVENT_CHOICE,
            tb = state.tb!!.copy(
                pendingEventChoice = PendingEventChoice(
                    card = card,
                    type = card.type,
                    seatsPending = seats,
                    needsTargetSeat = needsTarget,
                    needsResource = needsRes,
                ),
            ),
        )
    }

    private fun eventChoiceMoves(state: CatanState, seat: Int): List<ResolveEventChoice> {
        val pending = state.tb?.pendingEventChoice ?: return emptyList()
        if (pending.seatsPending.firstOrNull() != seat) return emptyList()
        return when {
            pending.needsTargetSeat -> {
                val pub = CatanRules.publicVictoryPoints(state)
                val maxVp = pub.max()
                val targets = (0 until state.playerCount).filter { other ->
                    other != seat && state.resourceCount(other) > 0 &&
                        (pending.type != EventCardType.NEIGHBORLY_ASSISTANCE || pub[other] == maxVp)
                }
                if (targets.isEmpty()) listOf(ResolveEventChoice())
                else targets.map { ResolveEventChoice(targetSeat = it) }
            }
            pending.type == EventCardType.GOOD_NEIGHBORS -> {
                Resource.entries.filter { (state.resources[seat][it] ?: 0) > 0 }
                    .map { ResolveEventChoice(resource = it) }
                    .ifEmpty { listOf(ResolveEventChoice()) }
            }
            else -> {
                Resource.entries.filter { CatanRules.bankSupply(state, it) > 0 }
                    .map { ResolveEventChoice(resource = it) }
                    .ifEmpty { listOf(ResolveEventChoice()) }
            }
        }
    }

    fun applyEventChoice(state: CatanState, seat: Int, move: ResolveEventChoice): CatanState {
        val tb = state.tb!!
        val pending = tb.pendingEventChoice!!
        var s = state

        when (pending.type) {
            EventCardType.CALM_SEA,
            EventCardType.TRADE_ADVANTAGE,
            EventCardType.PLENTIFUL_YEAR,
            EventCardType.TOURNAMENT,
            -> {
                val res = move.resource
                if (res != null && CatanRules.bankSupply(s, res) > 0) {
                    s = s.copy(
                        resources = CatanRules.withCounts(s.resources, seat, mapOf(res to 1), 1),
                        log = s.log + "Seat $seat takes 1 ${res.name.lowercase()} (${pending.type.title}).",
                    )
                }
            }
            EventCardType.GOOD_NEIGHBORS -> {
                val res = move.resource
                val nextSeat = (seat + 1) % s.playerCount
                if (res != null && (s.resources[seat][res] ?: 0) > 0) {
                    val less = CatanRules.withCards(s.resources, seat, listOf(res), -1)
                    s = s.copy(
                        resources = CatanRules.withCards(less, nextSeat, listOf(res), 1),
                        log = s.log + "Seat $seat gives 1 ${res.name.lowercase()} to seat $nextSeat.",
                    )
                }
            }
            EventCardType.NEIGHBORLY_ASSISTANCE, EventCardType.CONFLICT -> {
                val target = move.targetSeat
                if (target != null && s.resourceCount(target) > 0) {
                    val rng = Random(s.seed * 1_000_003L + s.rngStep)
                    val targetHand = s.handOf(target)
                    val picked = targetHand[rng.nextInt(targetHand.size)]
                    val less = CatanRules.withCards(s.resources, target, listOf(picked), -1)
                    s = s.copy(
                        resources = CatanRules.withCards(less, seat, listOf(picked), 1),
                        rngStep = s.rngStep + 1,
                        log = s.log + "Seat $seat takes 1 ${picked.name.lowercase()} from seat $target (${pending.type.title}).",
                    )
                }
            }
            else -> Unit
        }

        val remaining = pending.seatsPending.drop(1)
        if (remaining.isNotEmpty()) {
            return s.copy(tb = s.tb!!.copy(pendingEventChoice = pending.copy(seatsPending = remaining)))
        }
        val cleared = s.copy(tb = s.tb!!.copy(pendingEventChoice = null))
        return resolveNumberRoll(cleared, cleared.turn, pending.card.number)
    }

    fun resolveNumberRoll(state: CatanState, seat: Int, total: Int, epidemic: Boolean = false): CatanState {
        if (total == 7) {
            val firstDiscarder = (0 until state.playerCount).firstOrNull { state.resourceCount(it) > 7 }
            val next = if (firstDiscarder != null) {
                state.copy(phase = CatanPhase.DISCARDING, discardSeat = firstDiscarder)
            } else {
                state.copy(phase = CatanPhase.ROBBER)
            }
            return next.copy(log = next.log + "Seat $seat rolls 7 — the robber rides.")
        }

        val s = applyTbProduction(state, total, epidemic)
        val tb = s.tb!!
        val nextPhase = if (TbVariant.TWO_PLAYER in tb.variants && s.playerCount == 2 && tb.twoPlayerRollsLeft > 0) {
            CatanPhase.AWAIT_ROLL
        } else {
            CatanPhase.PLAYING
        }
        return s.copy(phase = nextPhase)
    }

    fun phaseAfterRobber(state: CatanState): CatanPhase {
        val tb = state.tb ?: return CatanPhase.PLAYING
        return if (TbVariant.TWO_PLAYER in tb.variants && state.playerCount == 2 && tb.twoPlayerRollsLeft > 0) {
            CatanPhase.AWAIT_ROLL
        } else {
            CatanPhase.PLAYING
        }
    }

    private fun hexMatchesNumber(hexNumber: Int, rolled: Int): Boolean =
        hexNumber == rolled || (hexNumber == CatanTbBoard.TOKEN_2_12 && (rolled == 2 || rolled == 12))

    private fun applyTbProduction(state: CatanState, number: Int, epidemic: Boolean): CatanState {
        val tb = state.tb!!
        val gains = List(state.playerCount) { mutableMapOf<Resource, Int>() }
        for (resource in Resource.entries) {
            var demand = 0
            for (h in 0 until state.topo.HEX_COUNT) {
                if (!hexMatchesNumber(state.numbers[h], number)) continue
                if (h == state.robber) continue
                if (h in tb.conqueredHexes) continue
                if (state.terrains[h].produces != resource) continue
                for (v in state.topo.HEX_CORNERS[h]) {
                    val building = state.buildings[v] ?: continue
                    val amount = if (building.type == BuildingType.CITY && !epidemic) 2 else 1
                    gains[building.owner][resource] = (gains[building.owner][resource] ?: 0) + amount
                    demand += amount
                }
            }
            if (demand > CatanRules.bankSupply(state, resource)) {
                for (perSeat in gains) perSeat.remove(resource)
            }
        }

        var s = state
        val whoGot = mutableListOf<String>()
        for (seat in 0 until s.playerCount) {
            val got = gains[seat].filterValues { it > 0 }
            if (got.isEmpty()) continue
            s = s.copy(resources = CatanRules.withCounts(s.resources, seat, got, 1))
            whoGot += "seat $seat takes ${CatanRules.describe(got)}"
        }

        val said = if (whoGot.isEmpty()) "nothing for anyone" else whoGot.joinToString(", ")
        s = s.copy(log = s.log + "Seat ${state.turn} rolls ${state.lastDice.joinToString(" + ")} — $said.")

        // Fishermen: draw fish tokens from Lake (2, 3, 11, 12) and Fishing Grounds (4, 5, 6, 8, 9, 10)
        if (tb.scenario == TbScenario.FISHERMEN) {
            s = drawFishForRoll(s, number)
        }
        if (s.isSea) {
            s = SeaRules.payCloth(s, number)
            val goldOwed = CatanRules.goldOwed(s, number)
            if (goldOwed.isNotEmpty()) {
                return SeaRules.settleGold(s.copy(sea = s.sea!!.copy(gold = goldOwed)))
            }
        }
        return s
    }

    // -----------------------------------------------------------------------
    // Fishermen of Katan
    // -----------------------------------------------------------------------

    private fun drawFishForRoll(state: CatanState, number: Int): CatanState {
        var tb = state.tb!!
        val draws = IntArray(state.playerCount)
        // Lake produces on 2, 3, 11, 12 unless blocked by robber
        if (number in setOf(2, 3, 11, 12)) {
            val lakeIdx = state.terrains.indexOf(Terrain.LAKE)
            if (lakeIdx >= 0 && lakeIdx != state.robber) {
                for (v in state.topo.HEX_CORNERS[lakeIdx]) {
                    val b = state.buildings[v] ?: continue
                    draws[b.owner] += if (b.type == BuildingType.CITY) 2 else 1
                }
            }
        }
        // Coastal fishing grounds
        for (fg in tb.fishingGrounds) {
            if (fg.number != number) continue
            val verts = fg.edges.flatMap { e ->
                val (a, b) = state.topo.EDGE_VERTICES[e]
                listOf(a, b)
            }.distinct()
            for (v in verts) {
                val b = state.buildings[v] ?: continue
                draws[b.owner] += if (b.type == BuildingType.CITY) 2 else 1
            }
        }

        if (draws.all { it == 0 } || tb.fishPool.isEmpty()) return state
        val pool = tb.fishPool.toMutableList()
        val hands = tb.fishHands.map { it.toMutableList() }.toMutableList()
        var bootOwner = tb.oldBootOwner
        val notes = mutableListOf<String>()

        for (i in 0 until state.playerCount) {
            val seat = (state.turn + i) % state.playerCount
            var count = draws[seat]
            while (count > 0 && pool.isNotEmpty() && hands[seat].size < MAX_FISH_TOKENS) {
                val tok = pool.removeAt(0)
                if (tok.isBoot) {
                    bootOwner = seat
                    notes += "seat $seat hooks the Old Boot!"
                } else {
                    hands[seat] += tok
                    notes += "seat $seat catches fish"
                }
                count--
            }
        }
        if (notes.isEmpty()) return state
        return state.copy(
            tb = tb.copy(
                fishPool = pool,
                fishHands = hands,
                fishHandCounts = hands.map { it.size },
                oldBootOwner = bootOwner,
            ),
            log = state.log + notes.distinct().joinToString("; "),
        )
    }

    private fun spendFishTokens(hand: List<FishToken>, cost: Int): Pair<List<FishToken>, List<FishToken>> {
        // Choose minimal set of tokens with sum >= cost, preferring minimal overshoot.
        val n = hand.size
        var bestMask = -1
        var bestSum = Int.MAX_VALUE
        var bestCount = Int.MAX_VALUE
        for (mask in 1 until (1 shl n)) {
            var sum = 0
            var cnt = 0
            for (i in 0 until n) {
                if ((mask and (1 shl i)) != 0) {
                    sum += hand[i].value
                    cnt++
                }
            }
            if (sum >= cost && (sum < bestSum || (sum == bestSum && cnt < bestCount))) {
                bestSum = sum
                bestCount = cnt
                bestMask = mask
            }
        }
        if (bestMask < 0) return emptyList<FishToken>() to hand
        val spent = mutableListOf<FishToken>()
        val kept = mutableListOf<FishToken>()
        for (i in 0 until n) {
            if ((bestMask and (1 shl i)) != 0) spent += hand[i] else kept += hand[i]
        }
        return spent to kept
    }

    // -----------------------------------------------------------------------
    // Setup & Building Hooks
    // -----------------------------------------------------------------------

    fun afterSetupPlace(state: CatanState, seat: Int, vertex: Int, edge: Int): CatanState {
        var s = state
        val tb = s.tb ?: return s
        // Rivers: gold on river road / settlement during setup
        if (tb.scenario == TbScenario.RIVERS) {
            var goldEarned = 0
            if (vertexTouchesRiver(s, vertex)) goldEarned += 1
            if (edge in tb.riverEdges) goldEarned += 1
            if (goldEarned > 0) s = addGold(s, seat, goldEarned)
        }
        // Katan for Two: trade tokens for coast / desert
        if (TbVariant.TWO_PLAYER in tb.variants && s.playerCount == 2) {
            val tokens = settlementTradeTokens(s, vertex)
            if (tokens > 0) s = addTradeTokens(s, seat, tokens)
        }
        return s
    }

    fun afterBuildRoad(state: CatanState, seat: Int, edge: Int, wasFreeRoad: Boolean): CatanState {
        var s = state
        val tb = s.tb ?: return s
        if (tb.scenario == TbScenario.RIVERS && edge in tb.riverEdges) {
            s = addGold(s, seat, 1)
        }
        if (!wasFreeRoad && TbVariant.TWO_PLAYER in tb.variants && s.playerCount == 2 && s.phase == CatanPhase.PLAYING) {
            if (neutralRoadSites(s).isNotEmpty()) {
                s = s.copy(
                    phase = CatanPhase.TB_NEUTRAL_PLACE,
                    tb = s.tb!!.copy(pendingNeutralKind = NeutralPlaceKind.ROAD),
                )
            }
        }
        return s
    }

    fun afterBuildSettlement(state: CatanState, seat: Int, vertex: Int): CatanState {
        var s = state
        val tb = s.tb ?: return s
        if (tb.scenario == TbScenario.RIVERS && vertexTouchesRiver(s, vertex)) {
            s = addGold(s, seat, 1)
        }
        if (TbVariant.TWO_PLAYER in tb.variants && s.playerCount == 2) {
            val tokens = settlementTradeTokens(s, vertex)
            if (tokens > 0) s = addTradeTokens(s, seat, tokens)
        }
        if (tb.scenario == TbScenario.BARBARIAN_ATTACK) {
            s = spawnBarbarians(s, 3)
        }
        if (tb.scenario == TbScenario.CARAVANS) {
            val curTb = s.tb!!
            s = s.copy(tb = curTb.copy(caravanPendingCount = curTb.caravanPendingCount + 1))
        }
        // Katan for Two neutral settlement + road triggers before caravan bid (then caravan bid chains after).
        if (TbVariant.TWO_PLAYER in tb.variants && s.playerCount == 2 && neutralSettlementMoves(s).isNotEmpty()) {
            val curTb = s.tb!!
            return s.copy(
                phase = CatanPhase.TB_NEUTRAL_PLACE,
                tb = curTb.copy(pendingNeutralKind = NeutralPlaceKind.SETTLEMENT_AND_ROAD),
            )
        }
        if ((s.tb?.caravanPendingCount ?: 0) > 0 && hasAnyCamelSpot(s)) {
            return startCaravanBid(s)
        }
        return s
    }

    fun afterBuildCity(state: CatanState, seat: Int): CatanState {
        var s = state
        val tb = s.tb ?: return s
        if (tb.scenario == TbScenario.BARBARIAN_ATTACK) {
            s = spawnBarbarians(s, 3)
        }
        if (tb.scenario == TbScenario.CARAVANS) {
            val curTb = s.tb!!
            s = s.copy(tb = curTb.copy(caravanPendingCount = curTb.caravanPendingCount + 1))
            if (hasAnyCamelSpot(s)) {
                return startCaravanBid(s)
            }
        }
        return s
    }

    // -----------------------------------------------------------------------
    // Move Application
    // -----------------------------------------------------------------------

    fun apply(state: CatanState, seat: Int, move: CatanMove): CatanState {
        val tb = state.tb ?: throw IllegalStateException("Not a Traders & Barbarians game")
        return when (move) {
            is SpendFish -> applySpendFish(state, seat, move)
            is PassOldBoot -> {
                state.copy(
                    tb = tb.copy(oldBootOwner = move.toSeat),
                    log = state.log + "Seat $seat passes the Old Boot to seat ${move.toSeat}.",
                )
            }
            is BuildBridge -> applyBuildBridge(state, seat, move)
            is TradeGoldForResource -> applyGoldTrade(state, seat, move)
            is CaravanBid -> applyCaravanBid(state, seat, move)
            is PlaceCamel -> applyPlaceCamel(state, seat, move)
            is PlaceNeutralRoad -> applyNeutralRoad(state, seat, move)
            is PlaceNeutralSettlement -> applyNeutralSettlement(state, seat, move)
            UseTradeTokenForcedTrade -> applyUseForcedTrade(state, seat)
            is GiveForcedTradeCards -> applyGiveForcedTradeCards(state, seat, move)
            UseTradeTokenRobber -> applyUseTokenRobber(state, seat)
            DiscardKnightForTokens -> applyDiscardKnightForTokens(state, seat)
            is ResolveEventChoice -> applyEventChoice(state, seat, move)
            is PlayTbDevCard -> applyPlayTbDevCard(state, seat, move)
            is MoveTbKnight -> applyMoveTbKnight(state, seat, move)
            EndTbKnightPhase -> resolveKnightBattlesAndEndTurn(state, seat)
            UpgradeBaggageTrain -> applyUpgradeBaggageTrain(state, seat)
            is MoveWagon -> applyMoveWagon(state, seat, move)
            BoostWagonWithGrain -> applyBoostWagon(state, seat)
            is DriveOffBarbarian -> applyDriveOffBarbarian(state, seat, move)
            EndWagonPhase -> CatanRules.finishTurnTransition(state)
            is MoveBarbarianSeven -> applyMoveBarbarianSeven(state, seat, move)
            else -> throw IllegalArgumentException("Unhandled T&B move: $move")
        }
    }

    private fun applySpendFish(state: CatanState, seat: Int, move: SpendFish): CatanState {
        val tb = state.tb!!
        val (spent, kept) = spendFishTokens(tb.fishHands[seat], move.action.cost)
        val newPool = (tb.fishPool + spent).shuffled(Random(state.seed + state.rngStep))
        val newHands = tb.fishHands.toMutableList().also { it[seat] = kept }
        var s = state.copy(
            rngStep = state.rngStep + 1,
            tb = tb.copy(
                fishPool = newPool,
                fishHands = newHands,
                fishHandCounts = newHands.map { it.size },
            ),
        )
        when (move.action) {
            FishAction.MOVE_ROBBER -> {
                s = s.copy(robber = -1, log = s.log + "Seat $seat spends 2 fish to move the robber off the island.")
            }
            FishAction.STEAL_CARD -> {
                val target = move.targetSeat!!
                val rng = Random(s.seed * 1_000_003L + s.rngStep)
                val hand = s.handOf(target)
                val card = hand[rng.nextInt(hand.size)]
                val less = CatanRules.withCards(s.resources, target, listOf(card), -1)
                s = s.copy(
                    resources = CatanRules.withCards(less, seat, listOf(card), 1),
                    rngStep = s.rngStep + 1,
                    log = s.log + "Seat $seat spends 3 fish to steal a ${card.name.lowercase()} from seat $target.",
                )
            }
            FishAction.TAKE_RESOURCE -> {
                val res = move.resource!!
                s = s.copy(
                    resources = CatanRules.withCounts(s.resources, seat, mapOf(res to 1), 1),
                    log = s.log + "Seat $seat spends 4 fish for 1 ${res.name.lowercase()}.",
                )
            }
            FishAction.FREE_ROAD -> {
                val edge = move.edge!!
                s = s.copy(
                    roads = s.roads.toMutableList().also { it[edge] = seat },
                    log = s.log + "Seat $seat spends 5 fish to build a road on $edge.",
                )
                s = CatanRules.refreshLongestRoad(s)
            }
            FishAction.BUY_DEV_CARD -> {
                val card = s.devDeck.first().copy(boughtTurn = s.turnNumber)
                val devHands = s.devHands.toMutableList().also { it[seat] = it[seat] + card }
                s = s.copy(
                    devDeck = s.devDeck.drop(1),
                    devHands = devHands,
                    devHandCounts = devHands.map { it.size },
                    log = s.log + "Seat $seat spends 7 fish to draw a development card.",
                )
            }
        }
        return CatanRules.checkWin(s)
    }

    private fun applyBuildBridge(state: CatanState, seat: Int, move: BuildBridge): CatanState {
        val tb = state.tb!!
        var s = CatanRules.payCost(state, seat, BRIDGE_COST).copy(
            tb = tb.copy(
                bridges = tb.bridges.toMutableList().also { it[move.edge] = seat },
            ),
            log = state.log + "Seat $seat builds a bridge on ${move.edge} (+3 gold).",
        )
        s = addGold(s, seat, 3)
        s = CatanRules.refreshLongestRoad(s)
        return CatanRules.checkWin(s)
    }

    private fun applyGoldTrade(state: CatanState, seat: Int, move: TradeGoldForResource): CatanState {
        val tb = state.tb!!
        var s = state.copy(
            resources = CatanRules.withCounts(state.resources, seat, mapOf(move.resource to 1), 1),
            tb = tb.copy(goldTradesThisTurn = tb.goldTradesThisTurn + 1),
            log = state.log + "Seat $seat trades 2 gold for 1 ${move.resource.name.lowercase()}.",
        )
        s = addGold(s, seat, -2)
        return CatanRules.checkWin(s)
    }

    // --- Caravans ------------------------------------------------------------

    private fun startCaravanBid(state: CatanState): CatanState {
        val order = (0 until state.playerCount).map { (state.turn + it) % state.playerCount }
        return state.copy(
            phase = CatanPhase.TB_CARAVAN_BID,
            tb = state.tb!!.copy(
                caravanBids = emptyMap(),
                caravanBidOrder = order,
                caravanWinner = null,
            ),
            log = state.log + "A caravan auction begins!",
        )
    }

    private fun applyCaravanBid(state: CatanState, seat: Int, move: CaravanBid): CatanState {
        val tb = state.tb!!
        val bids = tb.caravanBids + (seat to move.cards)
        val remaining = tb.caravanBidOrder.drop(1)
        if (remaining.isNotEmpty()) {
            return state.copy(
                tb = tb.copy(caravanBids = bids, caravanBidOrder = remaining),
                log = state.log + "Seat $seat bids ${move.cards.size} card(s) for the caravan.",
            )
        }
        // Determine winner (ties broken in favor of active turn seat, then clockwise).
        val order = (0 until state.playerCount).map { (state.turn + it) % state.playerCount }
        val winner = order.maxByOrNull { s -> bids[s]?.size ?: 0 } ?: state.turn
        val winCards = bids[winner].orEmpty()
        var s = state.copy(
            resources = if (winCards.isEmpty()) state.resources else CatanRules.withCards(state.resources, winner, winCards, -1),
            phase = CatanPhase.TB_CARAVAN_PLACE,
            tb = tb.copy(
                caravanBids = bids,
                caravanBidOrder = emptyList(),
                caravanWinner = winner,
            ),
            log = state.log + "Seat $winner wins the caravan bid (${winCards.size} card(s)).",
        )
        return if (hasAnyCamelSpot(s)) s else finishCaravanStep(s)
    }

    private fun placeCamelMoves(state: CatanState): List<PlaceCamel> {
        val tb = state.tb ?: return emptyList()
        if (tb.caravans.sumOf { it.size } >= MAX_CAMELS) return emptyList()
        val oasisIdx = state.terrains.indexOf(Terrain.OASIS)
        if (oasisIdx < 0) return emptyList()
        val origins = listOf(0, 2, 4).map { state.topo.HEX_CORNERS[oasisIdx][it] }
        val usedByAny = tb.caravans.flatten().toSet()

        val moves = mutableListOf<PlaceCamel>()
        for (cIdx in tb.caravans.indices) {
            val trail = tb.caravans[cIdx]
            val headVertex = if (trail.isEmpty()) {
                origins[cIdx]
            } else {
                camelHeadVertex(state.topo, origins[cIdx], trail)
            }
            for (e in state.topo.VERTEX_EDGES[headVertex]) {
                if (e in usedByAny) continue
                if (!state.topo.edgeLand[e]) continue
                // Never go backward onto oasis boundary if starting from origin? All edges from headVertex are fine as long as not already visited.
                val nextV = state.topo.otherEnd(e, headVertex)
                val visitedVertices = camelVisitedVertices(state.topo, origins[cIdx], trail)
                if (nextV in visitedVertices) continue
                moves += PlaceCamel(cIdx, e)
            }
        }
        return moves
    }

    private fun hasAnyCamelSpot(state: CatanState): Boolean = placeCamelMoves(state).isNotEmpty()

    private fun camelHeadVertex(topo: Topology, origin: Int, trail: List<Int>): Int {
        var cur = origin
        for (e in trail) {
            cur = topo.otherEnd(e, cur)
        }
        return cur
    }

    private fun camelVisitedVertices(topo: Topology, origin: Int, trail: List<Int>): Set<Int> {
        val set = mutableSetOf(origin)
        var cur = origin
        for (e in trail) {
            cur = topo.otherEnd(e, cur)
            set += cur
        }
        return set
    }

    private fun applyPlaceCamel(state: CatanState, seat: Int, move: PlaceCamel): CatanState {
        val tb = state.tb!!
        val updated = tb.caravans.toMutableList().also {
            it[move.caravanIndex] = it[move.caravanIndex] + move.edge
        }
        var s = state.copy(
            tb = tb.copy(caravans = updated),
            log = state.log + "Seat $seat places a camel on edge ${move.edge}.",
        )
        s = CatanRules.refreshLongestRoad(s)
        return finishCaravanStep(s)
    }

    private fun finishCaravanStep(state: CatanState): CatanState {
        val tb = state.tb!!
        val left = (tb.caravanPendingCount - 1).coerceAtLeast(0)
        val s = state.copy(
            tb = tb.copy(
                caravanPendingCount = left,
                caravanBids = emptyMap(),
                caravanBidOrder = emptyList(),
                caravanWinner = null,
            ),
        )
        if (left > 0 && hasAnyCamelSpot(s)) {
            return startCaravanBid(s)
        }
        return CatanRules.checkWin(s.copy(phase = CatanPhase.PLAYING, tb = s.tb!!.copy(caravanPendingCount = 0)))
    }

    // --- Katan for Two -------------------------------------------------------

    private fun settlementTradeTokens(state: CatanState, vertex: Int): Int {
        val hexes = state.topo.VERTEX_HEXES[vertex]
        val coastal = hexes.size < 3 || state.topo.VERTEX_EDGES[vertex].any { it in state.topo.COASTAL }
        val desert = hexes.any { state.terrains[it] in setOf(Terrain.DESERT, Terrain.LAKE, Terrain.OASIS) }
        return (if (coastal) 1 else 0) + (if (desert) 2 else 0)
    }

    private fun neutralRoadSites(state: CatanState): List<Int> {
        val tb = state.tb ?: return emptyList()
        return (0 until state.topo.EDGE_COUNT).filter { e ->
            state.topo.edgeLand[e] &&
                state.roads[e] == NO_PLAYER &&
                tb.neutralRoads.getOrNull(e) == NO_PLAYER &&
                state.topo.EDGE_VERTICES[e].let { (a, b) ->
                    tb.neutralBuildings.getOrNull(a) != null ||
                        tb.neutralBuildings.getOrNull(b) != null ||
                        state.topo.VERTEX_EDGES[a].any { tb.neutralRoads.getOrNull(it) != NO_PLAYER } ||
                        state.topo.VERTEX_EDGES[b].any { tb.neutralRoads.getOrNull(it) != NO_PLAYER }
                }
        }
    }

    private fun neutralSettlementMoves(state: CatanState): List<PlaceNeutralSettlement> {
        val tb = state.tb ?: return emptyList()
        val moves = mutableListOf<PlaceNeutralSettlement>()
        for (v in 0 until state.topo.VERTEX_COUNT) {
            if (!CatanRules.vertexOpenForSettlement(state, v)) continue
            for (e in state.topo.VERTEX_EDGES[v]) {
                if (state.topo.edgeLand[e] && state.roads[e] == NO_PLAYER && tb.neutralRoads.getOrNull(e) == NO_PLAYER) {
                    moves += PlaceNeutralSettlement(v, e)
                }
            }
        }
        return moves
    }

    private fun neutralPlaceMoves(state: CatanState): List<CatanMove> {
        val kind = state.tb?.pendingNeutralKind ?: return emptyList()
        return when (kind) {
            NeutralPlaceKind.ROAD -> neutralRoadSites(state).map { PlaceNeutralRoad(it) }
            NeutralPlaceKind.SETTLEMENT_AND_ROAD -> neutralSettlementMoves(state)
        }
    }

    private fun applyNeutralRoad(state: CatanState, seat: Int, move: PlaceNeutralRoad): CatanState {
        val tb = state.tb!!
        val roads = tb.neutralRoads.toMutableList().also { it[move.edge] = CatanTbBoard.NEUTRAL_SEAT_A }
        val s = state.copy(
            phase = CatanPhase.PLAYING,
            tb = tb.copy(neutralRoads = roads, pendingNeutralKind = null),
            log = state.log + "Seat $seat places a neutral road on ${move.edge}.",
        )
        return CatanRules.checkWin(s)
    }

    private fun applyNeutralSettlement(state: CatanState, seat: Int, move: PlaceNeutralSettlement): CatanState {
        val tb = state.tb!!
        val b = tb.neutralBuildings.toMutableList().also { it[move.vertex] = CatanTbBoard.NEUTRAL_SEAT_B }
        val r = tb.neutralRoads.toMutableList().also { it[move.edge] = CatanTbBoard.NEUTRAL_SEAT_B }
        var s = state.copy(
            phase = CatanPhase.PLAYING,
            tb = tb.copy(neutralBuildings = b, neutralRoads = r, pendingNeutralKind = null),
            log = state.log + "Seat $seat places a neutral settlement at ${move.vertex} and road on ${move.edge}.",
        )
        s = CatanRules.refreshLongestRoad(s)
        if ((s.tb?.caravanPendingCount ?: 0) > 0 && hasAnyCamelSpot(s)) {
            return startCaravanBid(s)
        }
        return CatanRules.checkWin(s)
    }

    private fun applyUseForcedTrade(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val other = 1 - seat
        val cost = if (CatanRules.victoryPoints(state, seat) <= CatanRules.victoryPoints(state, other)) 1 else 2
        val takeCount = minOf(2, state.resourceCount(other))
        var resources = state.resources
        var step = state.rngStep
        val taken = mutableListOf<Resource>()
        repeat(takeCount) {
            val hand = resources[other].entries.flatMap { (r, c) -> List(c) { r } }
            val pick = hand[Random(state.seed * 1_000_003L + step).nextInt(hand.size)]
            step++
            taken += pick
            resources = CatanRules.withCards(resources, other, listOf(pick), -1)
            resources = CatanRules.withCards(resources, seat, listOf(pick), 1)
        }
        val tokens = tb.tradeTokens.toMutableList().also { it[seat] = it[seat] - cost }
        return state.copy(
            phase = CatanPhase.TB_FORCED_TRADE,
            resources = resources,
            rngStep = step,
            tb = tb.copy(tradeTokens = tokens, forcedTradeGiveCount = takeCount),
            log = state.log + "Seat $seat spends $cost trade token(s) for Forced Trade ($takeCount card(s)).",
        )
    }

    private fun applyGiveForcedTradeCards(state: CatanState, seat: Int, move: GiveForcedTradeCards): CatanState {
        val tb = state.tb!!
        val other = 1 - seat
        val less = CatanRules.withCards(state.resources, seat, move.cards, -1)
        val updated = CatanRules.withCards(less, other, move.cards, 1)
        return state.copy(
            phase = CatanPhase.PLAYING,
            resources = updated,
            tb = tb.copy(forcedTradeGiveCount = 0),
            log = state.log + "Seat $seat gives back ${move.cards.size} card(s) to seat $other.",
        )
    }

    private fun applyUseTokenRobber(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val other = 1 - seat
        val cost = if (CatanRules.victoryPoints(state, seat) <= CatanRules.victoryPoints(state, other)) 1 else 2
        val tokens = tb.tradeTokens.toMutableList().also { it[seat] = it[seat] - cost }
        val home = findReturnHex(state).coerceAtLeast(0)
        return state.copy(
            robber = home,
            tb = tb.copy(tradeTokens = tokens),
            log = state.log + "Seat $seat spends $cost trade token(s) to return the robber to the desert.",
        )
    }

    private fun applyDiscardKnightForTokens(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val played = state.knightsPlayed.toMutableList().also { it[seat] = (it[seat] - 1).coerceAtLeast(0) }
        val tokens = tb.tradeTokens.toMutableList().also { it[seat] = it[seat] + 2 }
        // Recompute Largest Army cleanly (if holder drops below 3 or loses strict lead, set aside / transfer)
        val best = played.max()
        val leaders = played.indices.filter { played[it] == best }
        val newOwner = if (best >= LARGEST_ARMY_MIN && leaders.size == 1) leaders.single() else null
        return state.copy(
            knightsPlayed = played,
            largestArmyOwner = newOwner,
            tb = tb.copy(tradeTokens = tokens, knightDiscardedThisTurn = true),
            log = state.log + "Seat $seat discards 1 knight card for 2 trade tokens.",
        )
    }

    // --- Barbarian Attack ----------------------------------------------------

    private fun spawnBarbarians(state: CatanState, count: Int): CatanState {
        var tb = state.tb!!
        val onHex = tb.barbariansOnHex.toMutableMap()
        val conquered = tb.conqueredHexes.toMutableSet()
        var step = state.rngStep
        val spawnedAt = mutableListOf<Int>()

        repeat(count) {
            var total = 7
            var guard = 0
            while (total == 7 && guard < 30) {
                val rng = Random(state.seed * 1_000_003L + step)
                total = (rng.nextInt(6) + 1) + (rng.nextInt(6) + 1)
                step++
                guard++
            }
            val targetHex = onHex.keys.firstOrNull { h ->
                hexMatchesNumber(state.numbers[h], total) && (onHex[h] ?: 0) < MAX_BARBARIANS_PER_HEX
            } ?: onHex.keys.firstOrNull { (onHex[it] ?: 0) < MAX_BARBARIANS_PER_HEX }
            if (targetHex != null) {
                val nextCount = (onHex[targetHex] ?: 0) + 1
                onHex[targetHex] = nextCount
                if (nextCount >= MAX_BARBARIANS_PER_HEX) conquered += targetHex
                spawnedAt += targetHex
            }
        }
        if (spawnedAt.isEmpty()) return state.copy(rngStep = step)
        return state.copy(
            rngStep = step,
            tb = tb.copy(barbariansOnHex = onHex, conqueredHexes = conquered),
            log = state.log + "Barbarians raid coastal hex(es) ${spawnedAt.joinToString(", ")}!",
        )
    }

    fun applyBuyTbDevCard(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val card = tb.tbDevDeck.first().copy(boughtTurn = state.turnNumber)
        val hands = tb.tbDevHands.toMutableList().also { it[seat] = it[seat] + card }
        return CatanRules.payCost(state, seat, CatanRules.DEV_COST).copy(
            tb = tb.copy(
                tbDevDeck = tb.tbDevDeck.drop(1),
                tbDevHands = hands,
                tbDevHandCounts = hands.map { it.size },
            ),
            log = state.log + "Seat $seat buys a scenario card.",
        ).let { CatanRules.checkWin(it) }
    }

    private fun applyPlayTbDevCard(state: CatanState, seat: Int, move: PlayTbDevCard): CatanState {
        val tb = state.tb!!
        val card = tb.tbDevHands[seat].first { it.id == move.cardId }
        val newHands = tb.tbDevHands.toMutableList().also { h -> h[seat] = h[seat].filterNot { it.id == move.cardId } }
        var s = state.copy(
            devCardPlayedThisTurn = true,
            tb = tb.copy(tbDevHands = newHands, tbDevHandCounts = newHands.map { it.size }),
        )
        when (card.type) {
            TbDevCardType.KNIGHTHOOD, TbDevCardType.SWIFT_KNIGHT -> {
                val nextId = (s.tb!!.tbKnights.maxOfOrNull { it.id } ?: 0) + 1
                val knight = TbKnight(id = nextId, owner = seat, edge = move.edge!!, builtThisTurn = true)
                s = s.copy(
                    tb = s.tb!!.copy(tbKnights = s.tb!!.tbKnights + knight),
                    log = s.log + "Seat $seat plays ${card.type.title} and deploys a knight on ${move.edge}.",
                )
            }
            TbDevCardType.TREASON -> {
                val onHex = s.tb!!.barbariansOnHex.toMutableMap()
                for (rh in move.removeHexes) {
                    val cur = onHex[rh] ?: 0
                    if (cur > 0) onHex[rh] = cur - 1
                }
                for (ph in move.placeHexes) {
                    val cur = onHex[ph] ?: 0
                    if (cur < MAX_BARBARIANS_PER_HEX) onHex[ph] = cur + 1
                }
                val conquered = onHex.filterValues { it >= MAX_BARBARIANS_PER_HEX }.keys.toSet()
                s = addGold(s.copy(tb = s.tb!!.copy(barbariansOnHex = onHex, conqueredHexes = conquered)), seat, 2)
                s = s.copy(log = s.log + "Seat $seat plays Treason (+2 gold) and redirects 2 barbarians.")
            }
            TbDevCardType.VICTORY_POINT -> Unit
        }
        return CatanRules.checkWin(s)
    }

    private fun knightPhaseMoves(state: CatanState, seat: Int): List<CatanMove> {
        val tb = state.tb ?: return emptyList()
        val moves = mutableListOf<CatanMove>(EndTbKnightPhase)
        val occupied = tb.tbKnights.map { it.edge }.toSet()
        val hasGrain = (state.resources[seat][Resource.GRAIN] ?: 0) > 0

        for (k in tb.tbKnights) {
            if (k.owner != seat || k.id in tb.knightMovedThisTurn) continue
            val dist = edgeDistances(state.topo, k.edge, maxSteps = if (hasGrain) 5 else 3)
            for ((edge, steps) in dist) {
                if (steps == 0 || edge in occupied || !state.topo.edgeLand[edge]) continue
                if (steps <= 3) {
                    moves += MoveTbKnight(k.id, edge, useGrain = false)
                } else if (hasGrain) {
                    moves += MoveTbKnight(k.id, edge, useGrain = true)
                }
            }
        }
        return moves
    }

    private fun applyMoveTbKnight(state: CatanState, seat: Int, move: MoveTbKnight): CatanState {
        val tb = state.tb!!
        var s = state
        if (move.useGrain) {
            s = s.copy(resources = CatanRules.withCards(s.resources, seat, listOf(Resource.GRAIN), -1))
        }
        val knights = tb.tbKnights.map { if (it.id == move.knightId) it.copy(edge = move.toEdge, movedThisTurn = true) else it }
        return s.copy(
            tb = s.tb!!.copy(
                tbKnights = knights,
                knightMovedThisTurn = tb.knightMovedThisTurn + move.knightId,
            ),
            log = s.log + "Seat $seat moves knight #${move.knightId} to edge ${move.toEdge}.",
        )
    }

    private fun resolveKnightBattlesAndEndTurn(state: CatanState, seat: Int): CatanState {
        var tb = state.tb!!
        val onHex = tb.barbariansOnHex.toMutableMap()
        val conquered = tb.conqueredHexes.toMutableSet()
        val prisoners = tb.prisoners.toMutableList()
        val goldGains = IntArray(state.playerCount)
        val participatingKnightIds = mutableSetOf<Int>()
        val logs = mutableListOf<String>()

        for ((h, barCount) in onHex.entries.toList()) {
            if (barCount <= 0) continue
            val adjEdges = hexEdges(state.topo, h).toSet()
            val fighters = tb.tbKnights.filter { it.edge in adjEdges }
            if (fighters.size > barCount) {
                // Victory! Capture all barbarians on this hex.
                onHex[h] = 0
                conquered.remove(h)
                fighters.forEach { participatingKnightIds += it.id }

                // Distribute prisoners clockwise starting from active turn seat
                val owners = fighters.map { it.owner }.distinct()
                    .sortedBy { (it - seat + state.playerCount) % state.playerCount }
                for (i in 0 until barCount) {
                    val winner = owners[i % owners.size]
                    prisoners[winner] += 1
                    goldGains[winner] += 1
                }
                logs += "Knights liberate hex $h and capture $barCount barbarian(s)!"
            }
        }

        // Casualty roll (1..3 = defeated, 4..6 = survives)
        var step = state.rngStep
        val survivors = mutableListOf<TbKnight>()
        for (k in tb.tbKnights) {
            if (k.id !in participatingKnightIds) {
                survivors += k.copy(movedThisTurn = false, builtThisTurn = false)
            } else {
                val roll = Random(state.seed * 1_000_003L + step).nextInt(6) + 1
                step++
                if (roll >= 4) {
                    survivors += k.copy(movedThisTurn = false, builtThisTurn = false)
                } else {
                    logs += "Seat ${k.owner}'s knight #${k.id} fell in battle (rolled $roll)."
                }
            }
        }

        var s = state.copy(
            rngStep = step,
            tb = tb.copy(
                barbariansOnHex = onHex,
                conqueredHexes = conquered,
                tbKnights = survivors,
                prisoners = prisoners,
                knightMovedThisTurn = emptySet(),
            ),
            log = state.log + logs,
        )
        for (p in 0 until state.playerCount) {
            if (goldGains[p] > 0) s = addGold(s, p, goldGains[p])
        }
        s = CatanRules.checkWin(s)
        if (s.phase == CatanPhase.GAME_OVER) return s
        return CatanRules.finishTurnTransition(s)
    }

    // --- Flagship Traders & Barbarians ---------------------------------------

    private fun applyUpgradeBaggageTrain(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val wagon = tb.wagons[seat]
        val cost = upgradeCost(wagon.level)!!
        val nextLevel = wagon.level + 1
        val wagons = tb.wagons.toMutableList().also { it[seat] = wagon.copy(level = nextLevel) }
        val s = CatanRules.payCost(state, seat, cost).copy(
            tb = tb.copy(wagons = wagons),
            log = state.log + "Seat $seat upgrades baggage train to Level $nextLevel.",
        )
        return CatanRules.checkWin(s)
    }

    fun startWagonPhase(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val wagon = tb.wagons[seat]
        val mp = wagonMpForLevel(wagon.level)
        val wagons = tb.wagons.toMutableList().also {
            it[seat] = wagon.copy(mpLeft = mp, grainBoostUsed = false, driveOffUsed = false)
        }
        return state.copy(
            phase = CatanPhase.TB_WAGON_MOVE,
            tb = tb.copy(wagons = wagons),
        )
    }

    private fun wagonStepCost(state: CatanState, seat: Int, edge: Int): Pair<Int, Int?> {
        val tb = state.tb!!
        val roadOwner = state.roads[edge]
        val base = when {
            roadOwner == seat -> 1
            roadOwner != NO_PLAYER -> 1
            else -> 2
        }
        val tollOwner = roadOwner.takeIf { it != NO_PLAYER && it != seat }
        val barbExtra = if (edge in tb.barbariansOnEdge) 2 else 0
        return (base + barbExtra) to tollOwner
    }

    private fun wagonPhaseMoves(state: CatanState, seat: Int): List<CatanMove> {
        val tb = state.tb ?: return emptyList()
        val wagon = tb.wagons.getOrNull(seat) ?: return listOf(EndWagonPhase)
        val moves = mutableListOf<CatanMove>(EndWagonPhase)

        for (e in state.topo.VERTEX_EDGES[wagon.vertex]) {
            if (!state.topo.edgeLand[e]) continue
            val (cost, tollOwner) = wagonStepCost(state, seat, e)
            val canPayToll = tollOwner == null || tb.gold[seat] >= 1
            if (wagon.mpLeft >= cost && canPayToll) {
                moves += MoveWagon(state.topo.otherEnd(e, wagon.vertex))
            }
            if (!wagon.driveOffUsed && wagon.level >= 2 && e in tb.barbariansOnEdge) {
                moves += DriveOffBarbarian(e)
            }
        }
        if (!wagon.grainBoostUsed && (state.resources[seat][Resource.GRAIN] ?: 0) > 0) {
            moves += BoostWagonWithGrain
        }
        return moves
    }

    private fun applyMoveWagon(state: CatanState, seat: Int, move: MoveWagon): CatanState {
        var tb = state.tb!!
        var wagon = tb.wagons[seat]
        val edge = state.topo.VERTEX_EDGES[wagon.vertex].first { state.topo.otherEnd(it, wagon.vertex) == move.toVertex }
        val (cost, tollOwner) = wagonStepCost(state, seat, edge)

        var s = state
        if (tollOwner != null) {
            s = addGold(s, seat, -1)
            s = addGold(s, tollOwner, 1)
            tb = s.tb!!
        }

        val oldTrade = tradeTerrainAtVertex(s, wagon.vertex)
        val newTrade = tradeTerrainAtVertex(s, move.toVertex)
        var newMp = wagon.mpLeft - cost
        var cargo = wagon.cargo
        var dest = wagon.destination
        var deliveries = wagon.deliveries
        var stacks = tb.tradeStacks.toMutableMap()
        val logs = mutableListOf("Seat $seat drives wagon to ${move.toVertex}.")
        var goldGain = 0

        if (newTrade != null && (newTrade != oldTrade || newTrade == dest)) {
            if (cargo != null && newTrade == dest) {
                deliveries += 1
                goldGain = deliveryGoldForLevel(wagon.level)
                logs += "Seat $seat delivers ${cargo.title} to ${newTrade.name.lowercase()} (+1 VP, +$goldGain gold)!"
                val next = drawCommodity(stacks, newTrade)
                cargo = next.first
                dest = cargo?.destination
                stacks = next.second
                newMp = 0
            } else if (cargo == null) {
                val next = drawCommodity(stacks, newTrade)
                cargo = next.first
                dest = cargo?.destination
                stacks = next.second
                logs += "Seat $seat loads ${cargo?.title ?: "cargo"} at ${newTrade.name.lowercase()}."
                newMp = 0
            }
        }

        val updatedWagon = wagon.copy(
            vertex = move.toVertex,
            cargo = cargo,
            destination = dest,
            mpLeft = newMp,
            deliveries = deliveries,
        )
        val wagons = tb.wagons.toMutableList().also { it[seat] = updatedWagon }
        s = s.copy(
            tb = s.tb!!.copy(wagons = wagons, tradeStacks = stacks),
            log = s.log + logs,
        )
        if (goldGain > 0) s = addGold(s, seat, goldGain)
        return CatanRules.checkWin(s)
    }

    private fun drawCommodity(
        stacks: MutableMap<Terrain, List<TbCommodity>>,
        terrain: Terrain,
    ): Pair<TbCommodity?, MutableMap<Terrain, List<TbCommodity>>> {
        val list = stacks[terrain].orEmpty()
        val picked = list.firstOrNull() ?: when (terrain) {
            Terrain.CASTLE -> TbCommodity.TOOLS
            Terrain.GLASSWORKS -> TbCommodity.GLASS
            Terrain.QUARRY -> TbCommodity.MARBLE
            else -> null
        }
        if (list.isNotEmpty()) {
            stacks[terrain] = list.drop(1) + list.first()
        }
        return picked to stacks
    }

    private fun tradeTerrainAtVertex(state: CatanState, vertex: Int): Terrain? =
        state.topo.VERTEX_HEXES[vertex]
            .map { state.terrains[it] }
            .firstOrNull { it in setOf(Terrain.CASTLE, Terrain.GLASSWORKS, Terrain.QUARRY) }

    private fun applyBoostWagon(state: CatanState, seat: Int): CatanState {
        val tb = state.tb!!
        val wagon = tb.wagons[seat]
        val wagons = tb.wagons.toMutableList().also {
            it[seat] = wagon.copy(mpLeft = wagon.mpLeft + 2, grainBoostUsed = true)
        }
        return state.copy(
            resources = CatanRules.withCards(state.resources, seat, listOf(Resource.GRAIN), -1),
            tb = tb.copy(wagons = wagons),
            log = state.log + "Seat $seat spends 1 grain for +2 wagon movement.",
        )
    }

    private fun applyDriveOffBarbarian(state: CatanState, seat: Int, move: DriveOffBarbarian): CatanState {
        val tb = state.tb!!
        val wagon = tb.wagons[seat]
        val roll = Random(state.seed * 1_000_003L + state.rngStep).nextInt(6) + 1
        val target = driveOffTargetRoll(wagon.level)
        val wagons = tb.wagons.toMutableList().also { it[seat] = wagon.copy(driveOffUsed = true) }

        if (roll < target) {
            return state.copy(
                rngStep = state.rngStep + 1,
                tb = tb.copy(wagons = wagons),
                log = state.log + "Seat $seat tries to drive off barbarian (rolled $roll, needed $target+) — failed.",
            )
        }
        val destEdge = (0 until state.topo.EDGE_COUNT)
            .filter { state.topo.edgeLand[it] && it !in tb.barbariansOnEdge && it != move.edge && state.roads[it] != seat }
            .randomOrNull(Random(state.seed + state.rngStep))
        val newBarbs = tb.barbariansOnEdge - move.edge + listOfNotNull(destEdge)
        return state.copy(
            rngStep = state.rngStep + 1,
            tb = tb.copy(wagons = wagons, barbariansOnEdge = newBarbs),
            log = state.log + "Seat $seat drives off a barbarian (rolled $roll)!",
        )
    }

    private fun applyMoveBarbarianSeven(state: CatanState, seat: Int, move: MoveBarbarianSeven): CatanState {
        val tb = state.tb!!
        val newBarbs = tb.barbariansOnEdge - move.fromEdge + move.toEdge
        var s = state.copy(
            rngStep = state.rngStep + 1,
            tb = tb.copy(barbariansOnEdge = newBarbs),
        )
        var stolen = ""
        if (move.victim != null) {
            val rng = Random(state.seed * 1_000_003L + state.rngStep)
            val hand = s.handOf(move.victim)
            val card = hand[rng.nextInt(hand.size)]
            val less = CatanRules.withCards(s.resources, move.victim, listOf(card), -1)
            s = s.copy(resources = CatanRules.withCards(less, seat, listOf(card), 1))
            stolen = " and steals 1 ${card.name.lowercase()} from seat ${move.victim}"
        }
        return s.copy(
            phase = phaseAfterRobber(s),
            log = s.log + "Seat $seat moves a barbarian to edge ${move.toEdge}$stolen.",
        )
    }

    // -----------------------------------------------------------------------
    // Scoring, Longest Road, Victory Check, Redaction
    // -----------------------------------------------------------------------

    fun publicVictoryPoints(state: CatanState): List<Int> {
        val tb = state.tb ?: return emptyList()
        val points = IntArray(state.playerCount)

        for (v in 0 until state.topo.VERTEX_COUNT) {
            val b = state.buildings[v] ?: continue
            // Barbarian Attack: a building touching ONLY conquered hexes is captured and scores 0 VP until liberated.
            if (tb.scenario == TbScenario.BARBARIAN_ATTACK) {
                val adjHexes = state.topo.VERTEX_HEXES[v]
                if (adjHexes.isNotEmpty() && adjHexes.all { it in tb.conqueredHexes }) continue
            }
            points[b.owner] += if (b.type == BuildingType.CITY) 2 else 1
        }

        state.longestRoadOwner?.let { points[it] += 5 }
        state.largestArmyOwner?.let { points[it] += 5 }
        state.harbormaster?.let { points[it] += CatanRules.HARBORMASTER_POINTS }

        when (tb.scenario) {
            TbScenario.RIVERS -> {
                tb.wealthiestSettler?.let { points[it] += 1 }
                tb.poorSettlers.forEach { points[it] -= 2 }
            }
            TbScenario.CARAVANS -> {
                val camelEdges = tb.caravans.flatten().toSet()
                for (v in 0 until state.topo.VERTEX_COUNT) {
                    val b = state.buildings[v] ?: continue
                    val touchingCamels = state.topo.VERTEX_EDGES[v].count { it in camelEdges }
                    if (touchingCamels >= 2) points[b.owner] += 1
                }
            }
            TbScenario.BARBARIAN_ATTACK -> {
                for (seat in 0 until state.playerCount) {
                    points[seat] += tb.prisoners.getOrElse(seat) { 0 } / 2
                }
            }
            TbScenario.TRADERS_AND_BARBARIANS -> {
                for (seat in 0 until state.playerCount) {
                    val wagon = tb.wagons.getOrNull(seat) ?: continue
                    points[seat] += wagon.deliveries
                    if (wagon.level >= 5) points[seat] += 1
                }
            }
            else -> Unit
        }
        return points.toList()
    }

    fun secretVictoryPoints(state: CatanState, seat: Int): Int {
        val tb = state.tb ?: return 0
        return if (tb.scenario == TbScenario.BARBARIAN_ATTACK) {
            tb.tbDevHands.getOrNull(seat)?.count { it.type == TbDevCardType.VICTORY_POINT } ?: 0
        } else {
            0
        }
    }

    fun pointsRequiredToWin(state: CatanState, seat: Int): Int {
        val base = state.options.pointsToWin
        val tb = state.tb ?: return base
        return if (tb.scenario == TbScenario.FISHERMEN && tb.oldBootOwner == seat) base + 1 else base
    }

    /** Longest road length accounting for bridges (Rivers) and double-value camel edges (Caravans). */
    fun longestRoadFor(state: CatanState, seat: Int): Int {
        val tb = state.tb ?: return 0
        val camelEdges = if (tb.scenario == TbScenario.CARAVANS) tb.caravans.flatten().toSet() else emptySet()
        val blocked = BooleanArray(state.topo.VERTEX_COUNT)
        for (v in 0 until state.topo.VERTEX_COUNT) {
            val building = state.buildings[v]
            if (building != null && building.owner != seat) blocked[v] = true
            if (tb.neutralBuildings.getOrNull(v) != null) blocked[v] = true
        }
        var best = 0
        for (start in 0 until state.topo.VERTEX_COUNT) {
            if (state.topo.VERTEX_EDGES[start].none { ownsSegment(state, tb, seat, it) }) continue
            val visited = BooleanArray(state.topo.VERTEX_COUNT)
            best = maxOf(best, roadDfsTb(state, tb, seat, start, blocked, visited, camelEdges))
        }
        return best
    }

    private fun ownsSegment(state: CatanState, tb: TbState, seat: Int, edge: Int): Boolean =
        state.roads[edge] == seat || (tb.scenario == TbScenario.RIVERS && tb.bridges.getOrNull(edge) == seat)

    private fun roadDfsTb(
        state: CatanState,
        tb: TbState,
        seat: Int,
        v: Int,
        blocked: BooleanArray,
        visited: BooleanArray,
        camelEdges: Set<Int>,
    ): Int {
        visited[v] = true
        var best = 0
        for (e in state.topo.VERTEX_EDGES[v]) {
            if (!ownsSegment(state, tb, seat, e)) continue
            val weight = if (e in camelEdges) 2 else 1
            val w = state.topo.otherEnd(e, v)
            if (visited[w]) continue
            best = if (blocked[w]) {
                maxOf(best, weight)
            } else {
                maxOf(best, weight + roadDfsTb(state, tb, seat, w, blocked, visited, camelEdges))
            }
        }
        visited[v] = false
        return best
    }

    fun endTurnReset(state: CatanState): TbState? {
        val tb = state.tb ?: return null
        val isTwoP = TbVariant.TWO_PLAYER in tb.variants && state.playerCount == 2
        return tb.copy(
            goldTradesThisTurn = 0,
            twoPlayerRollsLeft = if (isTwoP) 2 else 0,
            firstRollNumber = null,
            knightDiscardedThisTurn = false,
            knightMovedThisTurn = emptySet(),
            knightGrainUsed = emptySet(),
        )
    }

    fun viewFor(state: CatanState, seat: Int): CatanState {
        val tb = state.tb ?: return state
        return state.copy(
            tb = tb.copy(
                eventDeck = emptyList(),
                fishPool = emptyList(),
                fishHands = tb.fishHands.mapIndexed { idx, hand -> if (idx == seat) hand else emptyList() },
                tbDevDeck = emptyList(),
                tbDevHands = tb.tbDevHands.mapIndexed { idx, hand -> if (idx == seat) hand else emptyList() },
            ),
        )
    }

    // -----------------------------------------------------------------------
    // Internal helpers
    // -----------------------------------------------------------------------

    internal fun bridgeMoves(state: CatanState, seat: Int): List<BuildBridge> {
        val tb = state.tb ?: return emptyList()
        if (tb.scenario != TbScenario.RIVERS) return emptyList()
        if (tb.bridges.count { it == seat } >= MAX_BRIDGES) return emptyList()
        return tb.bridgeEdges.filter { e ->
            tb.bridges[e] == NO_PLAYER && state.roads[e] == NO_PLAYER &&
                state.topo.EDGE_VERTICES[e].let { (a, b) ->
                    networkReachesTb(state, tb, seat, a) || networkReachesTb(state, tb, seat, b)
                }
        }.map { BuildBridge(it) }
    }

    internal fun networkReachesTb(state: CatanState, tb: TbState, seat: Int, vertex: Int): Boolean {
        if (tb.neutralBuildings.getOrNull(vertex) != null) return false
        val building = state.buildings[vertex]
        if (building != null) return building.owner == seat
        return state.topo.VERTEX_EDGES[vertex].any { ownsSegment(state, tb, seat, it) }
    }

    private fun vertexTouchesRiver(state: CatanState, vertex: Int): Boolean {
        val tb = state.tb ?: return false
        val rSet = tb.riverHexes.toSet()
        return state.topo.VERTEX_HEXES[vertex].any { it in rSet }
    }

    private fun addGold(state: CatanState, seat: Int, delta: Int): CatanState {
        val tb = state.tb!!
        val gold = tb.gold.toMutableList().also { it[seat] = (it[seat] + delta).coerceAtLeast(0) }
        var updated = tb.copy(gold = gold)
        if (tb.scenario == TbScenario.RIVERS) {
            val maxG = gold.max()
            val minG = gold.min()
            val wealthiest = if (maxG > 0) gold.indices.filter { gold[it] == maxG }.singleOrNull() else null
            val poor = gold.indices.filter { gold[it] == minG }.toSet()
            updated = updated.copy(wealthiestSettler = wealthiest, poorSettlers = poor)
        }
        return state.copy(tb = updated)
    }

    private fun addTradeTokens(state: CatanState, seat: Int, delta: Int): CatanState {
        val tb = state.tb!!
        val tokens = tb.tradeTokens.toMutableList().also { it[seat] = (it[seat] + delta).coerceAtLeast(0) }
        return state.copy(
            tb = tb.copy(tradeTokens = tokens),
            log = state.log + "Seat $seat gains $delta trade token(s).",
        )
    }

    private fun findReturnHex(state: CatanState): Int =
        state.terrains.indexOfFirst {
            it in setOf(Terrain.DESERT, Terrain.LAKE, Terrain.OASIS, Terrain.SWAMP, Terrain.CASTLE)
        }

    private fun numberToDicePair(number: Int): List<Int> {
        val a = (number / 2).coerceIn(1, 6)
        val b = (number - a).coerceIn(1, 6)
        return listOf(number - b, b)
    }

    private fun hexEdges(topo: Topology, hex: Int): List<Int> {
        val corners = topo.HEX_CORNERS[hex]
        return (0..5).map { k ->
            val a = corners[k]
            val b = corners[(k + 1) % 6]
            val key = minOf(a, b) to maxOf(a, b)
            topo.EDGE_VERTICES.indexOf(key)
        }
    }

    private fun edgeDistances(topo: Topology, startEdge: Int, maxSteps: Int): Map<Int, Int> {
        val dist = mutableMapOf(startEdge to 0)
        val queue = ArrayDeque<Int>()
        queue += startEdge
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val d = dist.getValue(cur)
            if (d >= maxSteps) continue
            for (next in topo.EDGE_NEIGHBORS[cur]) {
                if (next !in dist) {
                    dist[next] = d + 1
                    queue += next
                }
            }
        }
        return dist
    }

    private fun enumerateCardChoices(state: CatanState, seat: Int, count: Int): List<List<Resource>> {
        if (count <= 0) return listOf(emptyList())
        val held = state.resources[seat]
        val out = mutableListOf<List<Resource>>()
        fun walk(idx: Int, rem: Int, acc: MutableList<Resource>) {
            if (idx == Resource.entries.size) {
                if (rem == 0) out += acc.toList()
                return
            }
            val res = Resource.entries[idx]
            val have = held[res] ?: 0
            for (take in 0..minOf(have, rem)) {
                repeat(take) { acc += res }
                walk(idx + 1, rem - take, acc)
                repeat(take) { acc.removeAt(acc.size - 1) }
            }
        }
        walk(0, count, mutableListOf())
        return out
    }
}
