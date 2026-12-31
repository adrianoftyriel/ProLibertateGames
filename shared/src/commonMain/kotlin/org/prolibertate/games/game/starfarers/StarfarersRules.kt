package org.prolibertate.games.game.starfarers

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig
import kotlin.random.Random

/**
 * Pure state machine implementing Starfarers of Katan (2019 revised edition).
 *
 * See `docs/RULES-starfarers.md` for full rules and documented digital adaptations.
 */
object StarfarersRules : GameRules<StarfarersState, SfMove> {

    override val gameId: String = "starfarers"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // -----------------------------------------------------------------------
    // Costs
    // -----------------------------------------------------------------------

    val COLONY_SHIP_COST: Map<SfResource, Int> = mapOf(
        SfResource.ORE to 1,
        SfResource.FUEL to 1,
        SfResource.CARBON to 1,
        SfResource.FOOD to 1,
    )

    val TRADE_SHIP_COST: Map<SfResource, Int> = mapOf(
        SfResource.ORE to 1,
        SfResource.FUEL to 1,
        SfResource.GOODS to 2,
    )

    val SPACEPORT_COST: Map<SfResource, Int> = mapOf(
        SfResource.CARBON to 3,
        SfResource.FOOD to 2,
    )

    val BOOSTER_COST: Map<SfResource, Int> = mapOf(SfResource.FUEL to 2)
    val CANNON_COST: Map<SfResource, Int> = mapOf(SfResource.CARBON to 2)
    val FREIGHT_POD_COST: Map<SfResource, Int> = mapOf(SfResource.ORE to 2)

    fun upgradeCost(kind: UpgradeKind): Map<SfResource, Int> = when (kind) {
        UpgradeKind.BOOSTER -> BOOSTER_COST
        UpgradeKind.CANNON -> CANNON_COST
        UpgradeKind.FREIGHT_POD -> FREIGHT_POD_COST
    }

    // -----------------------------------------------------------------------
    // Lifecycle
    // -----------------------------------------------------------------------

    override fun initialState(config: TableConfig): StarfarersState {
        val options = json.decodeFromString<StarfarersOptions>(config.optionsJson)
        require(config.seats.size == options.playerCount) {
            "Seat count ${config.seats.size} does not match playerCount ${options.playerCount}"
        }

        val gen = StarfarersBoard.generate(config.seed, options.variableBoard)
        val deckRng = Random(config.seed + 101L)

        // Build 40-card Reserve Pile (8 of each resource) and 60-card open Supply (12 each)
        val reserve = SfResource.entries
            .flatMap { r -> List(SF_RESERVE_PER_RESOURCE) { r } }
            .shuffled(deckRng)
        val supply = SfResource.entries.associateWith { SF_SUPPLY_PER_RESOURCE }

        // Shuffle 32-card Encounter deck
        val encDeck = StarfarersEncounters.shuffledDeck(Random(config.seed + 202L))

        // Shuffle 4 stacks of 5 Alien Friendship Cards
        val fDecks = AlienCiv.entries.associateWith { civ ->
            FriendshipCard.entries.filter { it.civ == civ }.shuffled(Random(config.seed + 303L + civ.ordinal))
        }
        val fDeckCounts = fDecks.mapValues { it.value.size }
        val fMarkers = AlienCiv.entries.associateWith { NO_PLAYER }

        // Starting pieces: 2 Colonies + 1 Spaceport (= 4 VP) and 1 Colony Ship facing deep space
        val players = ArrayList<SfPlayerState>(options.playerCount)
        val ships = ArrayList<SfShip>(options.playerCount)
        var shipId = 1
        for (seat in 0 until options.playerCount) {
            players.add(
                SfPlayerState(
                    seat = seat,
                    hand = emptyMap(),
                    handCount = 0,
                    colonies = gen.homeStartingColonies[seat],
                    spaceports = listOf(gen.homeStartingSpaceports[seat]),
                    stations = AlienCiv.entries.associateWith { 0 },
                ),
            )
            ships.add(
                SfShip(
                    id = shipId++,
                    owner = seat,
                    kind = ShipKind.COLONY,
                    nodeId = gen.homeStartingShipSpawns[seat],
                    mpLeft = 0,
                ),
            )
        }

        // In 3-player mode, block the 4th home system sites with dummy player pieces
        val dummySites: Set<Int> = if (options.playerCount == 3) {
            (gen.homeStartingColonies[3] + gen.homeStartingSpaceports[3]).toSet()
        } else {
            emptySet()
        }

        val firstSeat = Random(config.seed + 404L).nextInt(options.playerCount)
        val seatNames = config.seats.map { it.name }

        val init = StarfarersState(
            options = options,
            seed = config.seed,
            phase = SfPhase.AWAIT_ROLL,
            turn = firstSeat,
            turnNumber = 1,
            seatNames = seatNames,
            players = players,
            dummySites = dummySites,
            board = gen.board,
            supply = supply,
            reserveDeck = reserve,
            reserveCount = reserve.size,
            reserveDiscs = gen.reserveDiscs,
            reserveDiscCount = gen.reserveDiscs.size,
            encounterDeck = encDeck,
            encounterDiscard = emptyList(),
            encounterDeckCount = encDeck.size,
            friendshipDecks = fDecks,
            friendshipDeckCounts = fDeckCounts,
            friendshipMarkers = fMarkers,
            ships = ships,
            nextShipId = shipId,
            lastEvent = "${seatNames[firstSeat]} begins turn 1. Roll to produce!",
            log = listOf("Galaxy initialized (${options.playerCount} players, ${options.pointsToWin} VP to win)."),
        )
        // Official 2019 rules: deep-space exploration discs start face-down and
        // are only revealed once a ship moves adjacent to them.
        return init
    }

    override fun currentSeat(state: StarfarersState): Int? = when (state.phase) {
        SfPhase.GAME_OVER -> null
        SfPhase.DISCARDING -> state.pendingDiscards.keys.minOrNull()
        SfPhase.TRADE_PENDING -> {
            val offer = state.tradeOffer ?: return state.turn
            if (offer.targetSeat != null) {
                if (state.tradeResponses[offer.targetSeat] == SfTradeResponse.PENDING) offer.targetSeat else state.turn
            } else {
                state.tradeResponses.entries.firstOrNull { it.value == SfTradeResponse.PENDING }?.key ?: state.turn
            }
        }
        else -> state.turn
    }

    override fun isFinished(state: StarfarersState): Boolean = state.phase == SfPhase.GAME_OVER

    override fun summary(state: StarfarersState): String {
        val w = state.winner
        return if (w != null) {
            "${state.seatNames.getOrElse(w) { "Seat $w" }} wins with ${state.victoryPoints(w)} VP!"
        } else {
            "Turn ${state.turnNumber} (${state.phase}): ${state.lastEvent}"
        }
    }

    // -----------------------------------------------------------------------
    // Hidden-info redaction
    // -----------------------------------------------------------------------

    override fun viewFor(state: StarfarersState, seat: Int): StarfarersState {
        val redactedPlayers = state.players.map { p ->
            if (p.seat == seat) p
            else p.copy(hand = emptyMap(), handCount = p.totalHand)
        }
        val redactedPlanets = state.board.planets.map { planet ->
            if (!planet.faceDown) planet
            else planet.copy(
                hiddenTrigger = PlanetTokenKind.FACE_DOWN,
                hiddenNumber = 0,
                challengeThreshold = 0,
            )
        }
        return state.copy(
            seed = 0L,
            players = redactedPlayers,
            board = state.board.copy(planets = redactedPlanets),
            reserveDeck = emptyList(),
            reserveCount = state.reserveDeck.size,
            reserveDiscs = emptyList(),
            reserveDiscCount = state.reserveDiscs.size,
            encounterDeck = emptyList(),
            encounterDeckCount = state.encounterDeck.size,
            friendshipDecks = emptyMap(),
            friendshipDeckCounts = state.friendshipDecks.mapValues { it.value.size },
            redacted = true,
        )
    }

    // -----------------------------------------------------------------------
    // Serialization
    // -----------------------------------------------------------------------

    override fun encodeState(state: StarfarersState): String = json.encodeToString(state)
    override fun decodeState(json: String): StarfarersState = this.json.decodeFromString(json)
    override fun encodeMove(move: SfMove): String = json.encodeToString(move)
    override fun decodeMove(json: String): SfMove = this.json.decodeFromString(json)

    // -----------------------------------------------------------------------
    // Move generation & structural validation
    // -----------------------------------------------------------------------

    override fun legalMoves(state: StarfarersState, seat: Int): List<SfMove> {
        if (currentSeat(state) != seat) return emptyList()
        val p = state.players[seat]
        return when (state.phase) {
            SfPhase.GAME_OVER -> emptyList()

            SfPhase.AWAIT_ROLL -> listOf(SfMove.RollProduction)

            SfPhase.DISCARDING -> {
                val need = state.pendingDiscards[seat] ?: return emptyList()
                buildSampleDiscards(p.hand, need).map { SfMove.DiscardResources(it) }
            }

            SfPhase.STEAL -> state.players
                .filter { it.seat != seat && it.handCount > 0 }
                .map { SfMove.StealResource(it.seat) }

            SfPhase.TRADE_BUILD -> {
                val moves = ArrayList<SfMove>()
                // Bank trades
                for (give in SfResource.entries) {
                    val ratio = p.bankTradeRatio(give)
                    if (p.countOf(give) >= ratio) {
                        for (receive in SfResource.entries) {
                            if (receive != give && (state.supply[receive] ?: 0) > 0) {
                                moves.add(SfMove.BankTrade(give, receive))
                            }
                        }
                    }
                }
                // Build Colony Ship
                if (canAfford(p, COLONY_SHIP_COST) && state.freeColonies(seat) > 0 && state.freeTransporters(seat) > 0) {
                    for (node in validSpawnNodes(state, seat)) {
                        moves.add(SfMove.BuildColonyShip(node))
                    }
                }
                // Build Trade Ship
                if (canAfford(p, TRADE_SHIP_COST) && state.freeStations(seat) > 0 && state.freeTransporters(seat) > 0) {
                    for (node in validSpawnNodes(state, seat)) {
                        moves.add(SfMove.BuildTradeShip(node))
                    }
                }
                // Upgrade Colony -> Spaceport
                if (canAfford(p, SPACEPORT_COST) && p.freeSpaceports > 0) {
                    for (col in p.colonies) {
                        moves.add(SfMove.BuildSpaceport(col))
                    }
                }
                // Mothership upgrades
                if (canAfford(p, BOOSTER_COST) && p.boosters < SF_MAX_BOOSTERS && state.boxBoostersLeft > 0) {
                    moves.add(SfMove.BuildUpgrade(UpgradeKind.BOOSTER))
                }
                if (canAfford(p, CANNON_COST) && p.cannons < SF_MAX_CANNONS && state.boxCannonsLeft > 0) {
                    moves.add(SfMove.BuildUpgrade(UpgradeKind.CANNON))
                }
                if (canAfford(p, FREIGHT_POD_COST) && p.freightPods < SF_MAX_FREIGHT_PODS && state.boxFreightPodsLeft > 0) {
                    moves.add(SfMove.BuildUpgrade(UpgradeKind.FREIGHT_POD))
                }
                // Always allow entering Flight Phase
                moves.add(SfMove.StartFlight)
                moves
            }

            SfPhase.TRADE_PENDING -> {
                val offer = state.tradeOffer ?: return listOf(SfMove.DeclineTrade)
                val out = ArrayList<SfMove>()
                if (canAfford(p, offer.want)) out.add(SfMove.AcceptTrade)
                out.add(SfMove.DeclineTrade)
                out
            }

            SfPhase.TRADE_COUNTERS -> {
                val out = ArrayList<SfMove>()
                for ((otherSeat, counter) in state.tradeCounters) {
                    val otherCanAfford = if (state.redacted) {
                        state.players[otherSeat].handCount >= counter.give.values.sum()
                    } else {
                        canAfford(state.players[otherSeat], counter.give)
                    }
                    if (canAfford(p, counter.want) && otherCanAfford) {
                        out.add(SfMove.AcceptCounter(otherSeat))
                    }
                }
                out.add(SfMove.CancelTrade)
                out
            }

            SfPhase.ENCOUNTER -> {
                val enc = state.activeEncounter ?: return emptyList()
                enc.choices.indices.map { SfMove.EncounterChoice(it) }
            }

            SfPhase.FLIGHT -> {
                val out = ArrayList<SfMove>()
                val myShips = state.shipsOf(seat)
                for (ship in myShips) {
                    // Landing Colony Ship
                    if (ship.kind == ShipKind.COLONY && canLandColonyAt(state, seat, ship.nodeId)) {
                        out.add(SfMove.LandColonyShip(ship.id, ship.nodeId))
                    }
                    // Docking Trade Ship
                    if (ship.kind == ShipKind.TRADE) {
                        val civ = state.board.node(ship.nodeId).outpostCiv
                        if (civ != null && canDockAtOutpost(state, seat, civ)) {
                            out.add(SfMove.LandTradeShip(ship.id, civ))
                        }
                    }
                    // Resolve adjacent Pirate Base or Ice Planet (deduplicated across neighboring sites)
                    val nearby = listOf(ship.nodeId) + state.board.neighborsOf(ship.nodeId)
                    val hazardIds = LinkedHashSet<Int>()
                    for (nodeId in nearby) {
                        for (planet in state.board.planetsAdjacentToSite(nodeId)) {
                            if (canAttemptHazard(state, seat, ship, planet)) {
                                hazardIds.add(planet.id)
                            }
                        }
                    }
                    for (planetId in hazardIds) {
                        out.add(SfMove.ResolveHazard(ship.id, planetId))
                    }
                    // Move Ship within remaining MP
                    if (ship.mpLeft > 0) {
                        val dists = state.board.bfsDistances(ship.nodeId)
                        for ((dest, d) in dists) {
                            if (d in 1..ship.mpLeft && !state.hasShipAt(dest)) {
                                out.add(SfMove.MoveShip(ship.id, dest))
                            }
                        }
                    }
                }
                out.add(SfMove.EndTurn)
                out
            }
        }
    }

    override fun isLegalMove(state: StarfarersState, seat: Int, move: SfMove): Boolean {
        if (currentSeat(state) != seat) return false
        val p = state.players[seat]
        return when (move) {
            is SfMove.DiscardResources -> {
                if (state.phase != SfPhase.DISCARDING) return false
                val need = state.pendingDiscards[seat] ?: return false
                move.cards.values.all { it >= 0 } &&
                    move.cards.values.sum() == need &&
                    move.cards.all { (res, cnt) -> p.countOf(res) >= cnt }
            }

            is SfMove.OfferTrade -> {
                if (state.phase != SfPhase.TRADE_BUILD) return false
                if (move.give.values.any { it < 0 } || move.want.values.any { it < 0 }) return false
                if (move.give.values.sum() == 0 || move.want.values.sum() == 0) return false
                if (move.give.keys.any { (move.want[it] ?: 0) > 0 }) return false
                if (move.targetSeat != null && (move.targetSeat == seat || move.targetSeat !in state.players.indices)) return false
                canAfford(p, move.give)
            }

            is SfMove.CounterTrade -> {
                if (state.phase != SfPhase.TRADE_PENDING) return false
                val offer = state.tradeOffer ?: return false
                if (move.give.values.any { it < 0 } || move.want.values.any { it < 0 }) return false
                if (move.give.values.sum() == 0 || move.want.values.sum() == 0) return false
                if (move.give.keys.any { (move.want[it] ?: 0) > 0 }) return false
                offer.fromSeat != seat && canAfford(p, move.give)
            }

            else -> move in legalMoves(state, seat)
        }
    }

    // -----------------------------------------------------------------------
    // Apply Move
    // -----------------------------------------------------------------------

    override fun applyMove(state: StarfarersState, seat: Int, move: SfMove): StarfarersState {
        require(isLegalMove(state, seat, move)) { "Illegal move $move for seat $seat in phase ${state.phase}" }
        val next = when (move) {
            SfMove.RollProduction -> applyRollProduction(state, seat)
            is SfMove.DiscardResources -> applyDiscard(state, seat, move.cards)
            is SfMove.StealResource -> applySteal(state, seat, move.targetSeat)
            is SfMove.BankTrade -> applyBankTrade(state, seat, move.give, move.receive)
            is SfMove.OfferTrade -> applyOfferTrade(state, seat, move)
            SfMove.AcceptTrade -> applyAcceptTrade(state, seat)
            SfMove.DeclineTrade -> applyDeclineTrade(state, seat)
            is SfMove.CounterTrade -> applyCounterTrade(state, seat, move)
            is SfMove.AcceptCounter -> applyAcceptCounter(state, seat, move.fromSeat)
            SfMove.CancelTrade -> state.copy(
                phase = SfPhase.TRADE_BUILD,
                tradeOffer = null,
                tradeResponses = emptyMap(),
                tradeCounters = emptyMap(),
            ).withEvent("${seatName(state, seat)} cancelled the trade offer.")
            is SfMove.BuildColonyShip -> applyBuildShip(state, seat, ShipKind.COLONY, move.spawnNode, COLONY_SHIP_COST)
            is SfMove.BuildTradeShip -> applyBuildShip(state, seat, ShipKind.TRADE, move.spawnNode, TRADE_SHIP_COST)
            is SfMove.BuildSpaceport -> applyBuildSpaceport(state, seat, move.colonyNode)
            is SfMove.BuildUpgrade -> applyBuildUpgrade(state, seat, move.kind)
            SfMove.StartFlight -> applyStartFlight(state, seat)
            is SfMove.EncounterChoice -> applyEncounterChoice(state, seat, move.choiceIndex)
            is SfMove.MoveShip -> applyMoveShip(state, seat, move.shipId, move.toNode)
            is SfMove.ResolveHazard -> applyResolveHazard(state, seat, move.shipId, move.planetId)
            is SfMove.LandColonyShip -> applyLandColonyShip(state, seat, move.shipId, move.siteNode)
            is SfMove.LandTradeShip -> applyLandTradeShip(state, seat, move.shipId, move.outpostCiv)
            SfMove.EndTurn -> applyEndTurn(state, seat)
        }
        return checkVictory(next)
    }

    // -----------------------------------------------------------------------
    // Phase handlers
    // -----------------------------------------------------------------------

    private fun applyRollProduction(state: StarfarersState, seat: Int): StarfarersState {
        val (rng1, step1) = nextRng(state)
        val die1 = rng1.nextInt(1, 7)
        val die2 = rng1.nextInt(1, 7)
        val roll = DiceRoll(die1, die2)
        var s = state.copy(lastDice = roll, rngStep = step1)

        val name = seatName(s, seat)
        if (roll.sum == 7) {
            // Official 2019 sequence on 7: 1. No production, 2. Discard, 3. Steal, 4. Supplies from Earth.
            val discards = LinkedHashMap<Int, Int>()
            for (p in s.players) {
                val limit = SF_HAND_DISCARD_LIMIT + p.extraDiscardLimit
                if (p.totalHand > limit) {
                    discards[p.seat] = p.totalHand / 2
                }
            }
            val withPending = s.copy(pendingEarthSupply = true)
            val msg = "$name rolled 7! No production."
            return if (discards.isNotEmpty()) {
                withPending.copy(phase = SfPhase.DISCARDING, pendingDiscards = discards).withEvent(msg)
            } else {
                afterDiscardsPhase(withPending, seat, msg)
            }
        }

        // Non-7 production: every colony/spaceport sits between 2 planets and
        // produces 1 (colony) or 2 (spaceport) for EACH adjacent matching planet.
        val demands = Array(s.players.size) { HashMap<SfResource, Int>() }
        for (planet in s.board.planets) {
            if (planet.faceDown) continue
            if (planet.tokenKind != PlanetTokenKind.NUMBER && planet.tokenKind != PlanetTokenKind.CLEARED_NUMBER) continue
            if (planet.number != roll.sum) continue
            for (siteId in s.board.sitesForPlanet(planet)) {
                val owner = s.siteOwner(siteId)
                if (owner < 0) continue
                val p = s.players[owner]
                val amt = if (siteId in p.spaceports) 2 else 1
                demands[owner][planet.resource] = (demands[owner][planet.resource] ?: 0) + amt
            }
        }
        // Add Green Folk Friendship Card bonuses whenever a player produces that resource
        for (owner in s.players.indices) {
            val p = s.players[owner]
            for (res in SfResource.entries) {
                val base = demands[owner][res] ?: 0
                if (base > 0) {
                    val bonus = p.productionBonus(res)
                    if (bonus > 0) demands[owner][res] = base + bonus
                }
            }
        }

        val newSupply = s.supply.toMutableMap()
        val newPlayers = s.players.toMutableList()
        var totalProduced = 0
        for (res in SfResource.entries) {
            val totalReq = demands.sumOf { it[res] ?: 0 }
            if (totalReq == 0) continue
            val avail = newSupply[res] ?: 0
            val playersWanting = demands.count { (it[res] ?: 0) > 0 }
            if (totalReq <= avail) {
                for (owner in newPlayers.indices) {
                    val gain = demands[owner][res] ?: 0
                    if (gain > 0) {
                        newPlayers[owner] = addToHand(newPlayers[owner], res, gain)
                        totalProduced += gain
                    }
                }
                newSupply[res] = avail - totalReq
            } else if (playersWanting == 1 && avail > 0) {
                val owner = demands.indexOfFirst { (it[res] ?: 0) > 0 }
                newPlayers[owner] = addToHand(newPlayers[owner], res, avail)
                newSupply[res] = 0
                totalProduced += avail
            }
            // Otherwise if multiple players compete for insufficient supply, nobody receives that resource.
        }
        s = s.copy(players = newPlayers, supply = newSupply)

        val (afterEarth, drawnCount) = grantEarthSupplies(s, seat)
        return afterEarth.copy(phase = SfPhase.TRADE_BUILD)
            .withEvent("$name rolled ${roll.sum} ($die1+$die2): +$totalProduced resource(s), +$drawnCount Earth supply.")
    }

    private fun grantEarthSupplies(state: StarfarersState, seat: Int): Pair<StarfarersState, Int> {
        val want = state.earthSupplyCount(seat)
        if (want <= 0 || state.reserveDeck.isEmpty()) return state to 0
        val drawn = state.reserveDeck.take(want)
        val remaining = state.reserveDeck.drop(drawn.size)
        var p = state.players[seat]
        for (r in drawn) p = addToHand(p, r, 1)
        val next = state.copy(
            players = state.players.map { if (it.seat == seat) p else it },
            reserveDeck = remaining,
            reserveCount = remaining.size,
        )
        return next to drawn.size
    }

    private fun applyDiscard(state: StarfarersState, seat: Int, cards: Map<SfResource, Int>): StarfarersState {
        var p = state.players[seat]
        val newSupply = state.supply.toMutableMap()
        var dropped = 0
        for ((res, cnt) in cards) {
            if (cnt <= 0) continue
            p = removeFromHand(p, res, cnt)
            newSupply[res] = (newSupply[res] ?: 0) + cnt
            dropped += cnt
        }
        val remDiscards = state.pendingDiscards - seat
        val s = state.copy(
            players = state.players.map { if (it.seat == seat) p else it },
            supply = newSupply,
            pendingDiscards = remDiscards,
        )
        val msg = "${seatName(s, seat)} discarded $dropped card(s)."
        return if (remDiscards.isNotEmpty()) {
            s.withEvent(msg)
        } else {
            afterDiscardsPhase(s, s.turn, msg)
        }
    }

    private fun afterDiscardsPhase(state: StarfarersState, activeSeat: Int, msg: String): StarfarersState {
        val stealTargets = state.players.filter { it.seat != activeSeat && it.handCount > 0 }
        return if (stealTargets.isNotEmpty()) {
            state.copy(phase = SfPhase.STEAL).withEvent("$msg Choose a rival to steal 1 card from.")
        } else {
            finishSevenToTradeBuild(state, activeSeat, msg)
        }
    }

    private fun finishSevenToTradeBuild(state: StarfarersState, activeSeat: Int, msg: String): StarfarersState {
        return if (state.pendingEarthSupply) {
            val (afterEarth, drawnCount) = grantEarthSupplies(state.copy(pendingEarthSupply = false), activeSeat)
            afterEarth.copy(phase = SfPhase.TRADE_BUILD).withEvent("$msg +$drawnCount Earth supply.")
        } else {
            state.copy(phase = SfPhase.TRADE_BUILD).withEvent(msg)
        }
    }

    private fun applySteal(state: StarfarersState, seat: Int, targetSeat: Int): StarfarersState {
        val (rng, step) = nextRng(state)
        val victim = state.players[targetSeat]
        val bag = victim.hand.flatMap { (res, cnt) -> List(cnt) { res } }
        if (bag.isEmpty()) {
            return finishSevenToTradeBuild(state.copy(rngStep = step), seat, "${seatName(state, seat)} had nothing to steal.")
        }
        val stolen = bag[rng.nextInt(bag.size)]
        val newVictim = removeFromHand(victim, stolen, 1)
        val newThief = addToHand(state.players[seat], stolen, 1)
        val s = state.copy(
            players = state.players.map {
                when (it.seat) {
                    seat -> newThief
                    targetSeat -> newVictim
                    else -> it
                }
            },
            rngStep = step,
        )
        return finishSevenToTradeBuild(s, seat, "${seatName(state, seat)} stole 1 card from ${seatName(state, targetSeat)}.")
    }

    private fun applyBankTrade(state: StarfarersState, seat: Int, give: SfResource, receive: SfResource): StarfarersState {
        val p = state.players[seat]
        val ratio = p.bankTradeRatio(give)
        val newPlayer = addToHand(removeFromHand(p, give, ratio), receive, 1)
        val newSupply = state.supply.toMutableMap()
        newSupply[give] = (newSupply[give] ?: 0) + ratio
        newSupply[receive] = ((newSupply[receive] ?: 0) - 1).coerceAtLeast(0)
        return state.copy(
            players = state.players.map { if (it.seat == seat) newPlayer else it },
            supply = newSupply,
        ).withEvent("${seatName(state, seat)} traded $ratio ${give.label} for 1 ${receive.label}.")
    }

    private fun applyOfferTrade(state: StarfarersState, seat: Int, move: SfMove.OfferTrade): StarfarersState {
        val offer = SfTradeOffer(
            fromSeat = seat,
            give = move.give.filterValues { it > 0 },
            want = move.want.filterValues { it > 0 },
            targetSeat = move.targetSeat,
        )
        val responses = LinkedHashMap<Int, SfTradeResponse>()
        for (p in state.players) {
            if (p.seat == seat) continue
            if (offer.targetSeat == null || offer.targetSeat == p.seat) {
                responses[p.seat] = SfTradeResponse.PENDING
            }
        }
        return state.copy(
            phase = SfPhase.TRADE_PENDING,
            tradeOffer = offer,
            tradeResponses = responses,
            tradeCounters = emptyMap(),
        ).withEvent("${seatName(state, seat)} proposed a trade.")
    }

    private fun applyAcceptTrade(state: StarfarersState, responder: Int): StarfarersState {
        val offer = state.tradeOffer ?: return state
        return executeSwap(state, offer.fromSeat, responder, offer.give, offer.want)
            .copy(
                phase = SfPhase.TRADE_BUILD,
                tradeOffer = null,
                tradeResponses = emptyMap(),
                tradeCounters = emptyMap(),
            )
            .withEvent("${seatName(state, responder)} accepted ${seatName(state, offer.fromSeat)}'s trade.")
    }

    private fun applyDeclineTrade(state: StarfarersState, responder: Int): StarfarersState {
        val newResponses = state.tradeResponses.toMutableMap()
        newResponses[responder] = SfTradeResponse.DECLINED
        val anyPending = newResponses.values.any { it == SfTradeResponse.PENDING }
        if (anyPending) {
            return state.copy(tradeResponses = newResponses)
        }
        return if (state.tradeCounters.isNotEmpty()) {
            state.copy(phase = SfPhase.TRADE_COUNTERS, tradeResponses = newResponses)
                .withEvent("Review counter-offers.")
        } else {
            state.copy(
                phase = SfPhase.TRADE_BUILD,
                tradeOffer = null,
                tradeResponses = emptyMap(),
                tradeCounters = emptyMap(),
            ).withEvent("Trade offer declined.")
        }
    }

    private fun applyCounterTrade(state: StarfarersState, responder: Int, move: SfMove.CounterTrade): StarfarersState {
        val offer = state.tradeOffer ?: return state
        val newResponses = state.tradeResponses.toMutableMap()
        newResponses[responder] = SfTradeResponse.COUNTERED
        val newCounters = state.tradeCounters.toMutableMap()
        newCounters[responder] = SfTradeOffer(
            fromSeat = responder,
            give = move.give.filterValues { it > 0 },
            want = move.want.filterValues { it > 0 },
            targetSeat = offer.fromSeat,
        )
        val anyPending = newResponses.values.any { it == SfTradeResponse.PENDING }
        return if (anyPending) {
            state.copy(tradeResponses = newResponses, tradeCounters = newCounters)
        } else {
            state.copy(phase = SfPhase.TRADE_COUNTERS, tradeResponses = newResponses, tradeCounters = newCounters)
                .withEvent("${seatName(state, responder)} sent a counter-offer.")
        }
    }

    private fun applyAcceptCounter(state: StarfarersState, activeSeat: Int, fromSeat: Int): StarfarersState {
        val counter = state.tradeCounters[fromSeat] ?: return state
        // In a counter-offer, `fromSeat` gives `counter.give` and wants `counter.want`.
        return executeSwap(state, fromSeat, activeSeat, counter.give, counter.want)
            .copy(
                phase = SfPhase.TRADE_BUILD,
                tradeOffer = null,
                tradeResponses = emptyMap(),
                tradeCounters = emptyMap(),
            )
            .withEvent("${seatName(state, activeSeat)} accepted ${seatName(state, fromSeat)}'s counter-offer.")
    }

    private fun executeSwap(
        state: StarfarersState,
        seatA: Int,
        seatB: Int,
        aGives: Map<SfResource, Int>,
        bGives: Map<SfResource, Int>,
    ): StarfarersState {
        var pA = state.players[seatA]
        var pB = state.players[seatB]
        for ((res, cnt) in aGives) {
            if (cnt > 0) {
                pA = removeFromHand(pA, res, cnt)
                pB = addToHand(pB, res, cnt)
            }
        }
        for ((res, cnt) in bGives) {
            if (cnt > 0) {
                pB = removeFromHand(pB, res, cnt)
                pA = addToHand(pA, res, cnt)
            }
        }
        return state.copy(
            players = state.players.map {
                when (it.seat) {
                    seatA -> pA
                    seatB -> pB
                    else -> it
                }
            },
        )
    }

    private fun applyBuildShip(
        state: StarfarersState,
        seat: Int,
        kind: ShipKind,
        spawnNode: Int,
        cost: Map<SfResource, Int>,
    ): StarfarersState {
        val (p, supply) = payCost(state.players[seat], state.supply, cost)
        val ship = SfShip(id = state.nextShipId, owner = seat, kind = kind, nodeId = spawnNode, mpLeft = 0)
        val s = state.copy(
            players = state.players.map { if (it.seat == seat) p else it },
            supply = supply,
            ships = state.ships + ship,
            nextShipId = state.nextShipId + 1,
        )
        return discoverAdjacentForShip(s, ship)
            .withEvent("${seatName(s, seat)} launched a ${kind.label}.")
    }

    private fun applyBuildSpaceport(state: StarfarersState, seat: Int, colonyNode: Int): StarfarersState {
        val (paid, supply) = payCost(state.players[seat], state.supply, SPACEPORT_COST)
        val updated = paid.copy(
            colonies = paid.colonies - colonyNode,
            spaceports = paid.spaceports + colonyNode,
        )
        return state.copy(
            players = state.players.map { if (it.seat == seat) updated else it },
            supply = supply,
        ).withEvent("${seatName(state, seat)} upgraded a Colony to a Spaceport (+1 VP).")
    }

    private fun applyBuildUpgrade(state: StarfarersState, seat: Int, kind: UpgradeKind): StarfarersState {
        val (paid, supply) = payCost(state.players[seat], state.supply, upgradeCost(kind))
        val updated = when (kind) {
            UpgradeKind.BOOSTER -> paid.copy(boosters = paid.boosters + 1)
            UpgradeKind.CANNON -> paid.copy(cannons = paid.cannons + 1)
            UpgradeKind.FREIGHT_POD -> paid.copy(freightPods = paid.freightPods + 1)
        }
        return state.copy(
            players = state.players.map { if (it.seat == seat) updated else it },
            supply = supply,
            boxBoostersLeft = if (kind == UpgradeKind.BOOSTER) state.boxBoostersLeft - 1 else state.boxBoostersLeft,
            boxCannonsLeft = if (kind == UpgradeKind.CANNON) state.boxCannonsLeft - 1 else state.boxCannonsLeft,
            boxFreightPodsLeft = if (kind == UpgradeKind.FREIGHT_POD) state.boxFreightPodsLeft - 1 else state.boxFreightPodsLeft,
        ).withEvent("${seatName(state, seat)} installed a ${kind.label}.")
    }

    private fun applyStartFlight(state: StarfarersState, seat: Int): StarfarersState {
        val (rng, step) = nextRng(state)
        // Exact 5-ball mothership shaker: 2 Yellow (2), 1 Red (3), 1 Blue (1), 1 Black (Encounter)
        val bag = listOf(SfBall.YELLOW, SfBall.YELLOW, SfBall.RED, SfBall.BLUE, SfBall.BLACK).shuffled(rng)
        val drawn = bag.take(2)
        val encounter = drawn.any { it.isEncounter }
        val baseSpeed = if (encounter) 3 else drawn.sumOf { it.value }
        val p = state.players[seat]
        val totalSpeed = baseSpeed + p.effectiveSpeedBonus

        var s = state.copy(
            lastBalls = drawn,
            lastBaseSpeed = baseSpeed,
            lastTotalSpeed = totalSpeed,
            rngStep = step,
        )

        if (encounter) {
            // Draw encounter card (reshuffle discard if deck is empty)
            var deck = s.encounterDeck
            var discard = s.encounterDiscard
            if (deck.isEmpty()) {
                deck = (if (discard.isNotEmpty()) discard else (1..SF_ENCOUNTER_DECK_SIZE).toList()).shuffled(rng)
                discard = emptyList()
            }
            val cardId = deck.first()
            val restDeck = deck.drop(1)
            val activeEnc = StarfarersEncounters.toActive(cardId)
            s = s.copy(
                phase = SfPhase.ENCOUNTER,
                encounterDeck = restDeck,
                encounterDiscard = discard + cardId,
                encounterDeckCount = restDeck.size,
                activeEncounter = activeEnc,
            ).withEvent("${seatName(s, seat)} drew Black ball! Encounter: ${activeEnc.title}.")
            return s
        }

        // Apply full total speed to every active ship of `seat`
        val poweredShips = s.ships.map { ship ->
            if (ship.owner == seat) ship.copy(mpLeft = totalSpeed) else ship
        }
        return s.copy(
            phase = SfPhase.FLIGHT,
            ships = poweredShips,
        ).withEvent("${seatName(s, seat)} shook ${drawn.joinToString("+")} -> Speed $totalSpeed per ship.")
    }

    private fun applyEncounterChoice(state: StarfarersState, seat: Int, choiceIndex: Int): StarfarersState {
        val enc = state.activeEncounter ?: return state
        val (rng, step) = nextRng(state)
        val res = StarfarersEncounters.resolve(state.copy(rngStep = step), seat, enc.cardId, choiceIndex, rng)
        val totalSpeed = res.state.lastTotalSpeed + res.bonusMovement
        val poweredShips = res.state.ships.map { ship ->
            if (ship.owner == seat) ship.copy(mpLeft = totalSpeed) else ship
        }
        val next = res.state.copy(
            phase = SfPhase.FLIGHT,
            activeEncounter = null,
            lastTotalSpeed = totalSpeed,
            ships = poweredShips,
        )
        return discoverAdjacentForAllShips(next).withEvent(res.message)
    }

    private fun applyMoveShip(state: StarfarersState, seat: Int, shipId: Int, toNode: Int): StarfarersState {
        val ship = state.ships.first { it.id == shipId }
        val path = state.board.shortestPath(ship.nodeId, toNode)
        val cost = (path.size - 1).coerceAtLeast(0)
        val movedShip = ship.copy(nodeId = toNode, mpLeft = (ship.mpLeft - cost).coerceAtLeast(0))
        var s = state.copy(ships = state.ships.map { if (it.id == shipId) movedShip else it })
        // Auto-discover any face-down system adjacent to every node traversed along the path!
        for (node in path) {
            s = discoverAdjacentAtNode(s, node)
        }
        return s.withEvent("${seatName(s, seat)} moved Ship #$shipId ($cost MP, ${movedShip.mpLeft} left).")
    }

    private fun applyResolveHazard(state: StarfarersState, seat: Int, shipId: Int, planetId: Int): StarfarersState {
        val planet = state.board.planets[planetId]
        val p = state.players[seat]
        val ship = state.ships.first { it.id == shipId }
        if (planet.tokenKind == PlanetTokenKind.ICE_PLANET) {
            // Requires Freight Pods >= threshold (guaranteed clear)
            return clearHazardPlanet(state, seat, planetId, "terraformed an Ice Planet")
        }
        // Pirate Base: guaranteed if effectiveCombat >= threshold; else combat shake
        val combat = p.effectiveCombat
        return if (combat >= planet.challengeThreshold) {
            clearHazardPlanet(state, seat, planetId, "defeated a Pirate Base")
        } else {
            val (rng, step) = nextRng(state)
            val bag = listOf(SfBall.YELLOW, SfBall.YELLOW, SfBall.RED, SfBall.BLUE, SfBall.BLACK).shuffled(rng)
            val drawn = bag.take(2)
            val total = drawn.sumOf { it.value } + combat
            val withStep = state.copy(rngStep = step, lastBalls = drawn)
            if (total >= planet.challengeThreshold) {
                clearHazardPlanet(withStep, seat, planetId, "defeated a Pirate Base (rolled $total)")
            } else {
                // Failed raid: lose 1 random resource if any, and ship ends movement for this turn
                val newSupply = withStep.supply.toMutableMap()
                var newPlayer = withStep.players[seat]
                val handList = newPlayer.hand.flatMap { (r, c) -> List(c) { r } }
                var lostMsg = ""
                if (handList.isNotEmpty()) {
                    val lost = handList[rng.nextInt(handList.size)]
                    newPlayer = removeFromHand(newPlayer, lost, 1)
                    newSupply[lost] = (newSupply[lost] ?: 0) + 1
                    lostMsg = " Lost 1 ${lost.label}."
                }
                val exhaustedShips = withStep.ships.map {
                    if (it.id == ship.id) it.copy(mpLeft = 0) else it
                }
                withStep.copy(
                    players = withStep.players.map { if (it.seat == seat) newPlayer else it },
                    supply = newSupply,
                    ships = exhaustedShips,
                ).withEvent("${seatName(withStep, seat)} repelled by Pirates (rolled $total < ${planet.challengeThreshold}).$lostMsg")
            }
        }
    }

    private fun clearHazardPlanet(state: StarfarersState, seat: Int, planetId: Int, verb: String): StarfarersState {
        val planet = state.board.planets[planetId]
        val isPirate = planet.tokenKind == PlanetTokenKind.PIRATE_BASE
        val reserveNum = state.reserveDiscs.firstOrNull() ?: 6
        val remainingDiscs = if (state.reserveDiscs.isNotEmpty()) state.reserveDiscs.drop(1) else emptyList()
        val updatedPlanet = planet.copy(
            faceDown = false,
            tokenKind = PlanetTokenKind.CLEARED_NUMBER,
            number = reserveNum,
            challengeThreshold = 0,
        )
        val newPlanets = state.board.planets.map { if (it.id == planetId) updatedPlanet else it }
        val newBoard = state.board.copy(
            planets = newPlanets,
            pirateBasesRemaining = if (isPirate) (state.board.pirateBasesRemaining - 1).coerceAtLeast(0) else state.board.pirateBasesRemaining,
            icePlanetsRemaining = if (!isPirate) (state.board.icePlanetsRemaining - 1).coerceAtLeast(0) else state.board.icePlanetsRemaining,
        )
        val p = state.players[seat].copy(fameMedals = state.players[seat].fameMedals + 1)
        return state.copy(
            board = newBoard,
            players = state.players.map { if (it.seat == seat) p else it },
            reserveDiscs = remainingDiscs,
            reserveDiscCount = remainingDiscs.size,
        ).withEvent("${seatName(state, seat)} $verb! +1 VP Fame Medal; disc #$reserveNum placed.")
    }

    private fun applyLandColonyShip(state: StarfarersState, seat: Int, shipId: Int, siteNode: Int): StarfarersState {
        val p = state.players[seat]
        val updatedPlayer = p.copy(colonies = p.colonies + siteNode)
        val remainingShips = state.ships.filterNot { it.id == shipId }
        val next = state.copy(
            players = state.players.map { if (it.seat == seat) updatedPlayer else it },
            ships = remainingShips,
        )
        return discoverAdjacentAtNode(next, siteNode)
            .withEvent("${seatName(next, seat)} founded a Colony (+1 VP)!")
    }

    private fun applyLandTradeShip(state: StarfarersState, seat: Int, shipId: Int, civ: AlienCiv): StarfarersState {
        var p = state.players[seat]
        val newStations = p.stations.toMutableMap()
        val myCount = (newStations[civ] ?: 0) + 1
        newStations[civ] = myCount
        p = p.copy(stations = newStations)

        // Grant top Friendship Card from that civilization's stack if available
        val deck = state.friendshipDecks[civ] ?: emptyList()
        val newDecks = state.friendshipDecks.toMutableMap()
        val newDeckCounts = state.friendshipDeckCounts.toMutableMap()
        var cardMsg = ""
        if (deck.isNotEmpty()) {
            val card = deck.first()
            val rest = deck.drop(1)
            newDecks[civ] = rest
            newDeckCounts[civ] = rest.size
            p = p.copy(
                friendshipCards = p.friendshipCards + card,
                famePieces = p.famePieces + card.instantFamePieces,
            )
            cardMsg = " Earned ${card.title}!"
        }

        // Refresh 2 VP Friendship Marker (strictly more stations steals it)
        val newMarkers = state.friendshipMarkers.toMutableMap()
        val curHolder = newMarkers[civ] ?: NO_PLAYER
        var markerMsg = ""
        if (curHolder == NO_PLAYER) {
            newMarkers[civ] = seat
            markerMsg = " Claimed ${civ.label} Marker (+2 VP)!"
        } else if (curHolder != seat) {
            val holderCount = state.players[curHolder].stations[civ] ?: 0
            if (myCount > holderCount) {
                newMarkers[civ] = seat
                markerMsg = " Stole ${civ.label} Marker (+2 VP) from ${seatName(state, curHolder)}!"
            }
        }

        val remainingShips = state.ships.filterNot { it.id == shipId }
        return state.copy(
            players = state.players.map { if (it.seat == seat) p else it },
            friendshipDecks = newDecks,
            friendshipDeckCounts = newDeckCounts,
            friendshipMarkers = newMarkers,
            ships = remainingShips,
        ).withEvent("${seatName(state, seat)} built a Trade Station at ${civ.label}.$cardMsg$markerMsg")
    }

    private fun applyEndTurn(state: StarfarersState, seat: Int): StarfarersState {
        val resetShips = state.ships.map { if (it.owner == seat) it.copy(mpLeft = 0) else it }
        val nextSeat = (seat + 1) % state.options.playerCount
        return state.copy(
            phase = SfPhase.AWAIT_ROLL,
            turn = nextSeat,
            turnNumber = state.turnNumber + 1,
            ships = resetShips,
            activeEncounter = null,
            tradeOffer = null,
            tradeResponses = emptyMap(),
            tradeCounters = emptyMap(),
        ).withEvent("${seatName(state, nextSeat)}'s turn.")
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private fun checkVictory(state: StarfarersState): StarfarersState {
        if (state.phase == SfPhase.GAME_OVER) return state
        for (seat in state.players.indices) {
            if (state.victoryPoints(seat) >= state.options.pointsToWin) {
                return state.copy(
                    phase = SfPhase.GAME_OVER,
                    winner = seat,
                ).withEvent("${seatName(state, seat)} wins with ${state.victoryPoints(seat)} VP!")
            }
        }
        return state
    }

    private fun discoverAdjacentForAllShips(state: StarfarersState): StarfarersState {
        var s = state
        for (ship in s.ships) s = discoverAdjacentAtNode(s, ship.nodeId)
        return s
    }

    private fun discoverAdjacentForShip(state: StarfarersState, ship: SfShip): StarfarersState =
        discoverAdjacentAtNode(state, ship.nodeId)

    private fun discoverAdjacentAtNode(state: StarfarersState, nodeId: Int): StarfarersState {
        val touchNodes = (listOf(nodeId) + state.board.neighborsOf(nodeId)).toSet()
        var changed = false
        val newPlanets = state.board.planets.map { planet ->
            if (planet.faceDown && state.board.sitesForPlanet(planet).any { it in touchNodes }) {
                changed = true
                when (planet.hiddenTrigger) {
                    PlanetTokenKind.PIRATE_BASE -> planet.copy(
                        faceDown = false,
                        tokenKind = PlanetTokenKind.PIRATE_BASE,
                        number = 0,
                    )
                    PlanetTokenKind.ICE_PLANET -> planet.copy(
                        faceDown = false,
                        tokenKind = PlanetTokenKind.ICE_PLANET,
                        number = 0,
                    )
                    else -> planet.copy(
                        faceDown = false,
                        tokenKind = PlanetTokenKind.NUMBER,
                        number = planet.hiddenNumber.takeIf { it in 2..12 } ?: 6,
                    )
                }
            } else planet
        }
        return if (!changed) state else state.copy(board = state.board.copy(planets = newPlanets))
    }

    private fun canLandColonyAt(state: StarfarersState, seat: Int, nodeId: Int): Boolean {
        val node = state.board.node(nodeId)
        if (node.kind != NodeKind.PLANET_SITE && node.kind != NodeKind.HOME_SITE) return false
        if (state.siteOwner(nodeId) != NO_PLAYER) return false
        val adjPlanets = state.board.planetsAdjacentToSite(nodeId)
        if (adjPlanets.isEmpty()) return false
        if (adjPlanets.any { it.faceDown }) return false
        if (adjPlanets.any { it.tokenKind == PlanetTokenKind.PIRATE_BASE || it.tokenKind == PlanetTokenKind.ICE_PLANET }) {
            return false
        }
        val sysId = adjPlanets.first().systemId
        if (state.coloniesInSystem(sysId) >= state.options.maxColoniesPerSystem) return false
        return true
    }

    private fun canDockAtOutpost(state: StarfarersState, seat: Int, civ: AlienCiv): Boolean {
        val existing = state.totalStationsAt(civ)
        if (existing >= SF_MAX_STATIONS_PER_OUTPOST) return false
        return state.players[seat].freightPods > existing
    }

    private fun canAttemptHazard(state: StarfarersState, seat: Int, ship: SfShip, planet: SfPlanet): Boolean {
        if (planet.faceDown) return false
        val p = state.players[seat]
        return when (planet.tokenKind) {
            PlanetTokenKind.ICE_PLANET -> p.freightPods >= planet.challengeThreshold
            PlanetTokenKind.PIRATE_BASE -> {
                if (p.effectiveCombat >= planet.challengeThreshold) true
                else ship.mpLeft > 0 && p.effectiveCombat + 5 >= planet.challengeThreshold
            }
            else -> false
        }
    }

    private fun validSpawnNodes(state: StarfarersState, seat: Int): List<Int> {
        val p = state.players[seat]
        val candidates = LinkedHashSet<Int>()
        for (port in p.spaceports) {
            for (nb in state.board.neighborsOf(port)) {
                if (!state.hasShipAt(nb)) candidates.add(nb)
            }
            if (state.board.neighborsOf(port).all { state.hasShipAt(it) } && !state.hasShipAt(port)) {
                candidates.add(port)
            }
        }
        return candidates.toList()
    }

    private fun canAfford(p: SfPlayerState, cost: Map<SfResource, Int>): Boolean =
        cost.all { (res, need) -> p.countOf(res) >= need }

    private fun payCost(
        p: SfPlayerState,
        supply: Map<SfResource, Int>,
        cost: Map<SfResource, Int>,
    ): Pair<SfPlayerState, Map<SfResource, Int>> {
        var cur = p
        val newSupply = supply.toMutableMap()
        for ((res, need) in cost) {
            if (need > 0) {
                cur = removeFromHand(cur, res, need)
                newSupply[res] = (newSupply[res] ?: 0) + need
            }
        }
        return cur to newSupply
    }

    private fun addToHand(p: SfPlayerState, res: SfResource, amount: Int): SfPlayerState {
        if (amount <= 0) return p
        val h = p.hand.toMutableMap()
        h[res] = (h[res] ?: 0) + amount
        return p.copy(hand = h, handCount = h.values.sum())
    }

    private fun removeFromHand(p: SfPlayerState, res: SfResource, amount: Int): SfPlayerState {
        if (amount <= 0) return p
        val h = p.hand.toMutableMap()
        val rem = (h[res] ?: 0) - amount
        if (rem > 0) h[res] = rem else h.remove(res)
        return p.copy(hand = h, handCount = h.values.sum())
    }

    private fun buildSampleDiscards(hand: Map<SfResource, Int>, need: Int): List<Map<SfResource, Int>> {
        val sortedByCount = hand.entries.filter { it.value > 0 }.sortedByDescending { it.value }
        val result = ArrayList<Map<SfResource, Int>>()

        fun pickFrom(entries: List<Map.Entry<SfResource, Int>>): Map<SfResource, Int> {
            val out = LinkedHashMap<SfResource, Int>()
            var rem = need
            for (e in entries) {
                if (rem <= 0) break
                val take = minOf(e.value, rem)
                if (take > 0) {
                    out[e.key] = take
                    rem -= take
                }
            }
            return out
        }

        if (sortedByCount.isNotEmpty()) {
            result.add(pickFrom(sortedByCount))
            val reversed = sortedByCount.reversed()
            val alt = pickFrom(reversed)
            if (alt != result.first()) result.add(alt)
        }
        return result
    }

    private fun nextRng(state: StarfarersState): Pair<Random, Long> {
        val nextStep = state.rngStep + 1L
        return Random(state.seed * 6364136223846793005L + nextStep * 1442695040888963407L) to nextStep
    }

    private fun seatName(state: StarfarersState, seat: Int): String =
        state.seatNames.getOrElse(seat) { "Seat ${seat + 1}" }

    private fun StarfarersState.withEvent(msg: String): StarfarersState =
        copy(lastEvent = msg, log = (log + msg).takeLast(20))
}
