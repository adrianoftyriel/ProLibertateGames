package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.TableConfig
import kotlin.random.Random

/**
 * Catan as a pure state machine. See RULES-catan.md for the ruleset and the
 * choices made where the published rules leave room.
 *
 * The rules the engine enforces come from the base game as published for
 * three to four players: setup in snake order, one roll per turn,
 * production weighted by number tokens, the robber on a seven, domestic
 * and bank trade, building, development cards, Longest Road, Largest Army
 * and victory at ten points.
 */
object CatanRules : GameRules<CatanState, CatanMove> {

    override val gameId: String = GameCatalog.CATAN

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // -----------------------------------------------------------------------
    // Public constants the AI and the UI plan with
    // -----------------------------------------------------------------------

    val ROAD_COST: Map<Resource, Int> = mapOf(Resource.LUMBER to 1, Resource.BRICK to 1)
    val SETTLEMENT_COST: Map<Resource, Int> = mapOf(
        Resource.LUMBER to 1, Resource.BRICK to 1, Resource.WOOL to 1, Resource.GRAIN to 1,
    )
    val CITY_COST: Map<Resource, Int> = mapOf(Resource.GRAIN to 2, Resource.ORE to 3)
    val DEV_COST: Map<Resource, Int> = mapOf(Resource.WOOL to 1, Resource.GRAIN to 1, Resource.ORE to 1)

    /** The 25 development cards in the bank's deck: 14 knights, two of each progress card, five victory points. */
    val DEV_DECK: List<DevCardType> = List(14) { DevCardType.KNIGHT } +
        List(2) { DevCardType.ROAD_BUILDING } +
        List(2) { DevCardType.MONOPOLY } +
        List(2) { DevCardType.YEAR_OF_PLENTY } +
        List(5) { DevCardType.VICTORY_POINT }

    // -----------------------------------------------------------------------
    // Life cycle
    // -----------------------------------------------------------------------

    override fun initialState(config: TableConfig): CatanState {
        val options = json.decodeFromString<CatanOptions>(config.optionsJson)
        require(config.seats.size == options.playerCount) {
            "Seat count ${config.seats.size} does not match ${options.playerCount} players"
        }

        val sea = options.seafarers
        val scenario = options.scenario
        val seaBoard = if (sea) SeaBoards.generate(scenario, config.seed) else null
        val topo = if (seaBoard != null) SeaBoards.topology(scenario) else CatanBoard.base
        val baseGenerated = if (seaBoard != null) {
            CatanBoard.Generated(seaBoard.terrains, seaBoard.numbers, seaBoard.robber, seaBoard.ports)
        } else {
            CatanBoard.generate(
                if (options.baseScenario == BaseScenario.FIRST_ISLAND) CatanBoard.FIRST_ISLAND_SEED else config.seed,
            )
        }
        val tbGenerated = if (options.tradersAndBarbarians) {
            CatanTbBoard.generate(options, config.seed, if (seaBoard == null) baseGenerated else null)
        } else {
            null
        }
        val board = if (seaBoard == null && tbGenerated != null) tbGenerated.board else baseGenerated
        // A different random stream than the island, so the same seed still
        // produces both a fixed island and a fixed deck.
        val ck = options.citiesAndKnights
        val tbBarbarianAttack = tbGenerated?.tb?.scenario == TbScenario.BARBARIAN_ATTACK
        // Cities & Knights and Barbarian Attack replace standard development cards.
        val devDeck = if (ck || tbBarbarianAttack) {
            emptyList()
        } else {
            DEV_DECK
                .mapIndexed { id, type -> DevCard(id, type) }
                .shuffled(Random(config.seed + 1))
        }

        // Seat 0 used to lead every game; a separate stream from the board and
        // the deck keeps the same seed giving the same table.
        val firstSeat = Random(config.seed + 2).nextInt(options.playerCount)

        val tbTag = tbGenerated?.tb?.let { tb ->
            if (tb.scenario != TbScenario.NONE) " — ${tb.scenario.title}" else " — Traders & Barbarians"
        }.orEmpty()

        return CatanState(
            options = options,
            seed = config.seed,
            phase = CatanPhase.SETUP_FIRST,
            turn = firstSeat,
            setupIndex = 0,
            firstSeat = firstSeat,
            turnNumber = 0,
            terrains = board.terrains,
            numbers = board.numbers,
            robber = board.robber,
            ports = board.ports,
            buildings = List(topo.VERTEX_COUNT) { null },
            roads = List(topo.EDGE_COUNT) { NO_PLAYER },
            resources = List(options.playerCount) {
                Resource.entries.associateWith { 0 }
            },
            devDeck = devDeck,
            devHands = List(options.playerCount) { emptyList() },
            devHandCounts = List(options.playerCount) { 0 },
            knightsPlayed = List(options.playerCount) { 0 },
            devCardPlayedThisTurn = false,
            pendingTrade = null,
            pendingFreeRoads = 0,
            discardSeat = null,
            longestRoadOwner = null,
            largestArmyOwner = null,
            lastDice = emptyList(),
            rngStep = 0,
            winner = null,
            log = listOf(
                "Catan${if (ck) " — Cities & Knights" else if (sea) " — Seafarers: ${scenario.title}" else tbTag} — ${options.playerCount} players, " +
                    "first to ${options.pointsToWin} victory points.",
            ),
            ck = if (ck) CatanCk.initial(options, config.seed) else null,
            sea = seaBoard?.let {
                SeaState(
                    scenario = scenario,
                    ships = List(topo.EDGE_COUNT) { NO_PLAYER },
                    pirate = it.pirate,
                    islandBonus = List(topo.islandCount) { NO_PLAYER },
                    home = it.home,
                    starts = it.starts,
                    fogDeck = it.fogDeck,
                    cloth = if (it.villageCloth.isEmpty()) emptyList() else List(options.playerCount) { 0 },
                    villageCloth = it.villageCloth,
                    chips = it.chips,
                    fortress = it.fortress,
                    treasures = it.treasures,
                    canalUnits = if (it.canalNumbers.isEmpty()) emptyList() else List(topo.HEX_COUNT) { 0 },
                    canalNumbers = it.canalNumbers,
                    canalDug = if (it.canalNumbers.isEmpty()) emptyList() else List(options.playerCount) { 0 },
                    wonders = if (scenario == SeaScenario.WONDERS_OF_CATAN) List(options.playerCount) { 0 } else emptyList(),
                )
            },
            tb = tbGenerated?.tb,
        )
    }

    override fun currentSeat(state: CatanState): Int? = CatanTbRules.currentSeat(state) ?: when (state.phase) {
        CatanPhase.GAME_OVER -> null
        CatanPhase.SETUP_FIRST -> (state.firstSeat + state.setupIndex) % state.playerCount
        CatanPhase.SETUP_SECOND ->
            (state.firstSeat + 2 * state.playerCount - 1 - state.setupIndex) % state.playerCount
        CatanPhase.DISCARDING -> state.discardSeat
        CatanPhase.TRADE_PENDING -> state.pendingTrade?.asking?.takeIf { it >= 0 }
            ?: state.ck?.goodsOffer?.asking?.takeIf { it >= 0 }
        CatanPhase.TRADE_COUNTERS -> state.turn
        CatanPhase.CHORE -> state.ck?.chores?.firstOrNull()?.seat
        CatanPhase.GOLD -> state.sea?.gold?.firstOrNull()?.seat
        CatanPhase.AWAIT_ROLL, CatanPhase.ROBBER,
        CatanPhase.PLAYING, CatanPhase.FREE_ROADS,
        -> state.turn
        CatanPhase.TB_CARAVAN_BID,
        CatanPhase.TB_CARAVAN_PLACE,
        CatanPhase.TB_NEUTRAL_PLACE,
        CatanPhase.TB_FORCED_TRADE,
        CatanPhase.TB_WAGON_MOVE,
        CatanPhase.TB_KNIGHT_MOVE,
        CatanPhase.TB_EVENT_CHOICE,
        -> null
    }

    // -----------------------------------------------------------------------
    // Legality
    // -----------------------------------------------------------------------

    /**
     * Structural legality, the form the network driver and the UI should
     * gate through.
     *
     * Two moves are free-form intents rather than members of the enumerated
     * move list, because enumerating them would explode combinatorially:
     * a dice roll may carry forced values (tests and offline reviews only —
     * over the network the driver's membership check rejects it), and a
     * domestic trade offer names any two multisets of resource cards.
     */
    override fun isLegalMove(state: CatanState, seat: Int, move: CatanMove): Boolean {
        if (currentSeat(state) != seat) return false
        return when (move) {
            is RollDice -> state.phase == CatanPhase.AWAIT_ROLL &&
                (move.forced == null ||
                    (move.forced.size == 2 && move.forced.all { it in 1..6 }))

            is OfferTrade -> offerLegal(state, seat, move)

            is CounterTrade -> counterLegal(state, seat, move)

            else -> {
                val tbLegal = CatanTbRules.isMoveStructurallyLegal(state, seat, move)
                when {
                    tbLegal != null -> tbLegal
                    state.isCk -> CatanCk.structurallyLegal(state, seat, move) ?: (move in legalMoves(state, seat))
                    else -> move in legalMoves(state, seat)
                }
            }
        }
    }

    override fun legalMoves(state: CatanState, seat: Int): List<CatanMove> {
        if (currentSeat(state) != seat) return emptyList()
        if (state.isCk) return CatanCk.legalMoves(state, seat)
        return when (state.phase) {
            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND -> setupMoves(state)

            CatanPhase.AWAIT_ROLL -> listOf(RollDice())

            CatanPhase.DISCARDING -> discardMoves(state, seat)

            CatanPhase.ROBBER -> robberMoves(state, seat) +
                (if (state.isSea) SeaRules.pirateMoves(state, seat) else emptyList())

            CatanPhase.PLAYING -> playingMoves(state, seat)

            CatanPhase.FREE_ROADS ->
                roadMoves(state, seat) +
                    (if (state.isSea) SeaRules.buildShipMoves(state, seat) else emptyList()) +
                    listOf<CatanMove>(EndFreeRoads)

            CatanPhase.GOLD -> SeaRules.goldMoves(state)

            CatanPhase.TRADE_PENDING -> tradeResponses(state, seat)

            CatanPhase.TRADE_COUNTERS -> counterChoices(state)

            CatanPhase.TB_CARAVAN_BID,
            CatanPhase.TB_CARAVAN_PLACE,
            CatanPhase.TB_NEUTRAL_PLACE,
            CatanPhase.TB_FORCED_TRADE,
            CatanPhase.TB_WAGON_MOVE,
            CatanPhase.TB_KNIGHT_MOVE,
            CatanPhase.TB_EVENT_CHOICE,
            -> CatanTbRules.legalMoves(state, seat)

            CatanPhase.CHORE, CatanPhase.GAME_OVER -> emptyList()
        }
    }

    internal fun setupMoves(state: CatanState): List<SetupPlace> {
        val moves = mutableListOf<SetupPlace>()
        val tb = state.tb
        for (v in 0 until state.topo.VERTEX_COUNT) {
            if (!vertexOpenForSettlement(state, v)) continue
            // Seafarers: the starting settlements go on a starting island.
            if (state.sea != null && !state.sea.isStart(state.topo.vertexIsland[v])) continue
            // Nobody starts beside land that has not been found.
            if (state.topo.VERTEX_HEXES[v].any { state.terrains[it] == Terrain.FOG }) continue
            for (e in state.topo.VERTEX_EDGES[v]) {
                if (state.roads[e] != NO_PLAYER || !state.topo.edgeLand[e]) continue
                if (tb != null && (e in tb.bridgeEdges || tb.neutralRoads.getOrNull(e).let { it != null && it != NO_PLAYER })) continue
                moves += SetupPlace(v, e)
            }
        }
        return moves
    }

    private fun discardMoves(state: CatanState, seat: Int): List<Discard> {
        val total = state.resourceCount(seat)
        if (total <= 7) return emptyList()
        val half = total / 2
        val held = state.resources[seat]
        val moves = mutableListOf<Discard>()

        fun walk(resourceIndex: Int, remaining: Int, acc: MutableList<Resource>) {
            if (resourceIndex == Resource.entries.size) {
                if (remaining == 0) moves += Discard(acc.toList())
                return
            }
            val resource = Resource.entries[resourceIndex]
            val have = held[resource] ?: 0
            for (take in 0..minOf(have, remaining)) {
                repeat(take) { acc += resource }
                walk(resourceIndex + 1, remaining - take, acc)
                repeat(take) { acc.removeAt(acc.size - 1) }
            }
        }
        walk(0, half, mutableListOf())
        return moves
    }

    private fun robberMoves(state: CatanState, seat: Int): List<CatanMove> {
        if (state.isTb) return CatanTbRules.robberMoves(state, seat)
        val moves = mutableListOf<MoveRobber>()
        for (h in 0 until state.topo.HEX_COUNT) {
            if (h == state.robber || !state.topo.land[h] || state.terrains[h] == Terrain.FOG || state.terrains[h] == Terrain.FORTRESS) continue
            val victims = state.topo.HEX_CORNERS[h]
                .mapNotNull { state.buildings[it] }
                .map { it.owner }
                .filter { it != seat }
                .distinct()
                .filter { state.resourceCount(it) > 0 }
            if (victims.isEmpty()) {
                moves += MoveRobber(state.topo.HEXES[h])
            } else {
                victims.forEach { moves += MoveRobber(state.topo.HEXES[h], it) }
            }
        }
        return moves
    }

    private fun playingMoves(state: CatanState, seat: Int): List<CatanMove> {
        val moves = mutableListOf<CatanMove>()

        if (affordable(state, seat, ROAD_COST)) moves += roadMoves(state, seat)
        if (affordable(state, seat, SETTLEMENT_COST)) {
            moves += settlementVertices(state, seat).map { BuildSettlement(it) }
        }
        if (affordable(state, seat, CITY_COST)) {
            moves += cityVertices(state, seat).map { BuildCity(it) }
        }
        val canBuyDev = if (state.tb?.scenario == TbScenario.BARBARIAN_ATTACK) {
            state.tb.tbDevDeck.isNotEmpty()
        } else {
            state.devDeck.isNotEmpty()
        }
        if (canBuyDev && affordable(state, seat, DEV_COST)) {
            moves += BuyDevCard
        }
        if (state.isSea) {
            if (affordable(state, seat, SeaRules.SHIP_COST)) moves += SeaRules.buildShipMoves(state, seat)
            moves += SeaRules.moveShipMoves(state, seat)
            moves += SeaRules.scenarioMoves(state, seat)
        }
        if (state.isTb) {
            moves += CatanTbRules.playingExtras(state, seat)
        }

        if (!state.devCardPlayedThisTurn) {
            for (card in state.devHands[seat]) {
                if (card.boughtTurn == state.turnNumber) continue
                when (card.type) {
                    DevCardType.KNIGHT -> moves += PlayKnight(card.id)
                    DevCardType.ROAD_BUILDING -> moves += PlayRoadBuilding(card.id)
                    DevCardType.MONOPOLY -> Resource.entries.forEach {
                        moves += PlayMonopoly(card.id, it)
                    }

                    DevCardType.YEAR_OF_PLENTY -> moves += plentyTakes(state).map {
                        PlayYearOfPlenty(card.id, it)
                    }

                    DevCardType.VICTORY_POINT -> Unit // revealed by winning, never played
                }
            }
        }

        for (give in Resource.entries) {
            if ((state.resources[seat][give] ?: 0) < bestPortRatio(state, seat, give)) continue
            for (get in Resource.entries) {
                if (get == give || bankSupply(state, get) < 1) continue
                moves += MaritimeTrade(give, get)
            }
        }

        moves += EndTurn
        return moves
    }

    /** Every take a Year of Plenty card could name: one card, or two. */
    private fun plentyTakes(state: CatanState): List<List<Resource>> {
        val takes = mutableListOf<List<Resource>>()
        for (a in Resource.entries) {
            if (bankSupply(state, a) >= 1) takes += listOf(a)
            for (b in Resource.entries) {
                // Two of a kind needs a bank that can pay both, not just one.
                val needOfB = if (a == b) 2 else 1
                if (bankSupply(state, a) >= 1 && bankSupply(state, b) >= needOfB) {
                    takes += listOf(a, b)
                }
            }
        }
        return takes
    }

    /**
     * Road placements that connect to [seat]'s network, cost aside. A player
     * with all fifteen roads laid has none.
     */
    internal fun roadMoves(state: CatanState, seat: Int): List<BuildRoad> =
        if (state.roads.count { it == seat } >= MAX_ROADS) {
            emptyList()
        } else {
            val tb = state.tb
            (0 until state.topo.EDGE_COUNT)
                .filter {
                    state.roads[it] == NO_PLAYER && state.topo.edgeLand[it] &&
                        state.sea?.ships?.get(it).let { ship -> ship == null || ship == NO_PLAYER } &&
                        (tb == null || (it !in tb.bridgeEdges && tb.neutralRoads.getOrNull(it).let { nr -> nr == null || nr == NO_PLAYER })) &&
                        roadConnects(state, seat, it)
                }
                .map { BuildRoad(it) }
        }

    /**
     * Settlement placements: an open vertex at least two edges from every
     * building, connected to [seat]'s road network. (During setup the
     * connection requirement does not apply — that is why setup uses its
     * own move.)
     */
    internal fun settlementVertices(state: CatanState, seat: Int): List<Int> =
        if (piecesOf(state, seat, BuildingType.SETTLEMENT) >= MAX_SETTLEMENTS) {
            emptyList()
        } else {
            (0 until state.topo.VERTEX_COUNT).filter { v ->
                vertexOpenForSettlement(state, v) &&
                    state.topo.VERTEX_EDGES[v].any {
                        state.roads[it] == seat ||
                            state.sea?.ships?.get(it) == seat ||
                            state.tb?.bridges?.getOrNull(it) == seat
                    }
            }
        }

    internal fun cityVertices(state: CatanState, seat: Int): List<Int> =
        if (piecesOf(state, seat, BuildingType.CITY) >= MAX_CITIES) {
            emptyList()
        } else {
            (0 until state.topo.VERTEX_COUNT).filter { v ->
                state.buildings[v] == CatanBuilding(BuildingType.SETTLEMENT, seat)
            }
        }

    private fun hasKnight(state: CatanState, vertex: Int): Boolean =
        state.ck?.knights?.any { it.vertex == vertex } == true

    /** How many settlements or cities [seat] currently has standing. */
    private fun piecesOf(state: CatanState, seat: Int, type: BuildingType): Int =
        state.buildings.count { it?.owner == seat && it.type == type }

    internal fun tradeResponses(state: CatanState, seat: Int): List<CatanMove> {
        val offer = state.pendingTrade ?: return emptyList()
        val responses = mutableListOf<CatanMove>()
        if (state.holdsAll(seat, offer.get) && state.holdsAll(offer.by, offer.give)) {
            responses += AcceptTrade
        }
        responses += DeclineTrade
        return responses
    }

    /** What the offerer may do with the counters: take one that is still affordable, or none. */
    internal fun counterChoices(state: CatanState): List<CatanMove> {
        val offer = state.pendingTrade ?: return emptyList()
        val moves = mutableListOf<CatanMove>()
        for (counter in offer.counters) {
            if (state.holdsAll(counter.by, counter.give) && state.holdsAll(offer.by, counter.get)) {
                moves += AcceptCounter(counter.by)
            }
        }
        moves += DismissCounters
        return moves
    }

    private fun counterLegal(state: CatanState, seat: Int, move: CounterTrade): Boolean {
        val offer = state.pendingTrade ?: return false
        if (state.phase != CatanPhase.TRADE_PENDING || offer.asking != seat) return false
        if (move.give.isEmpty() || move.get.isEmpty()) return false
        if (countOf(move.give) == countOf(move.get)) return false
        // Taking the offer as made is Accept, not a counter.
        if (countOf(move.give) == countOf(offer.get) && countOf(move.get) == countOf(offer.give)) return false
        return state.holdsAll(seat, move.give) && state.holdsAll(offer.by, move.get)
    }

    /** An empty vertex with no building on it or one edge away. */
    internal fun vertexOpenForSettlement(state: CatanState, v: Int): Boolean {
        val tb = state.tb
        return state.buildings[v] == null &&
            (tb == null || tb.neutralBuildings.getOrNull(v) == null) &&
            !hasKnight(state, v) && state.topo.vertexLand[v] &&
            !SeaRules.fortressHolds(state, v) &&
            state.topo.VERTEX_NEIGHBORS[v].all {
                state.buildings[it] == null && (tb == null || tb.neutralBuildings.getOrNull(it) == null)
            }
    }

    /**
     * A road on [edge] would join [seat]'s network of roads and buildings.
     *
     * It must start from a crossing the network actually reaches. An opponent's
     * settlement or city on a crossing breaks the network there: roads on either
     * side of it do not join, so a road cannot be laid *past* it, even with one
     * of your own roads ending at the same crossing.
     */
    private fun roadConnects(state: CatanState, seat: Int, edge: Int): Boolean {
        val (a, b) = state.topo.EDGE_VERTICES[edge]
        return networkReaches(state, seat, a) || networkReaches(state, seat, b)
    }

    /** Whether [seat]'s roads and buildings reach [vertex] so a road may start there. */
    private fun networkReaches(state: CatanState, seat: Int, vertex: Int): Boolean {
        if (state.isTb) return CatanTbRules.networkReachesTb(state, state.tb!!, seat, vertex)
        val building = state.buildings[vertex]
        // A knight is a wall to everyone but its owner, like a building.
        val knight = state.ck?.knights?.firstOrNull { it.vertex == vertex }
        if (knight != null && knight.owner != seat) return false
        // Your own building is always a way in; anyone else's is a wall.
        if (building != null) return building.owner == seat
        return state.topo.VERTEX_EDGES[vertex].any { state.roads[it] == seat }
    }

    private fun offerLegal(state: CatanState, seat: Int, move: OfferTrade): Boolean {
        if (state.phase != CatanPhase.PLAYING || state.turn != seat) return false
        if (move.to != null && (move.to !in 0 until state.playerCount || move.to == seat)) return false
        if (move.give.isEmpty() || move.get.isEmpty()) return false
        // Like-for-like is not a trade; the published game rejects it too.
        if (countOf(move.give) == countOf(move.get)) return false
        return state.holdsAll(seat, move.give)
    }

    // -----------------------------------------------------------------------
    // Move application
    // -----------------------------------------------------------------------

    override fun applyMove(state: CatanState, seat: Int, move: CatanMove): CatanState {
        require(currentSeat(state) == seat) {
            "Not seat $seat's move in phase ${state.phase}"
        }
        require(isLegalMove(state, seat, move)) { "Illegal move $move for seat $seat" }
        return when (move) {
            is SetupPlace -> applySetup(state, seat, move)
            is RollDice -> applyRoll(state, seat, move)
            is Discard -> applyDiscard(state, seat, move)
            is MoveRobber -> applyRobber(state, seat, move)
            is BuildShip -> applyBuildShip(state, seat, move)
            is MoveShip -> applyMoveShip(state, seat, move)
            is MovePirate -> applyMovePirate(state, seat, move)
            is PickGold -> applyPickGold(state, seat, move)
            is RaidFortress -> SeaRules.applyRaid(state, seat, move)
            is DigCanal -> SeaRules.applyDig(state, seat, move)
            BuildWonder -> SeaRules.applyWonder(state, seat)
            is BuildRoad -> applyBuildRoad(state, seat, move)
            is BuildSettlement -> applyBuildSettlement(state, seat, move)
            is BuildCity -> applyBuildCity(state, seat, move)
            BuyDevCard -> applyBuyDevCard(state, seat)
            is PlayKnight -> applyPlayKnight(state, seat, move)
            is PlayRoadBuilding -> applyPlayRoadBuilding(state, seat, move)
            is PlayMonopoly -> applyPlayMonopoly(state, seat, move)
            is PlayYearOfPlenty -> applyPlayYearOfPlenty(state, seat, move)
            is OfferTrade -> applyOfferTrade(state, seat, move)
            AcceptTrade -> applyAcceptTrade(state, seat)
            DeclineTrade -> applyDeclineTrade(state, seat)
            is CounterTrade -> applyCounterTrade(state, seat, move)
            is AcceptCounter -> applyAcceptCounter(state, move)
            DismissCounters -> applyDismissCounters(state)
            is MaritimeTrade -> applyMaritimeTrade(state, seat, move)
            EndTurn -> applyEndTurn(state, seat)
            EndFreeRoads -> applyEndFreeRoads(state, seat)
            is SpendFish,
            is PassOldBoot,
            is BuildBridge,
            is TradeGoldForResource,
            is CaravanBid,
            is PlaceCamel,
            is PlaceNeutralRoad,
            is PlaceNeutralSettlement,
            UseTradeTokenForcedTrade,
            is GiveForcedTradeCards,
            UseTradeTokenRobber,
            DiscardKnightForTokens,
            is ResolveEventChoice,
            is PlayTbDevCard,
            is MoveTbKnight,
            EndTbKnightPhase,
            UpgradeBaggageTrain,
            is MoveWagon,
            BoostWagonWithGrain,
            is DriveOffBarbarian,
            EndWagonPhase,
            is MoveBarbarianSeven,
            -> CatanTbRules.apply(state, seat, move)
            else -> CatanCk.apply(state, seat, move)
        }.let { if (it.isCk) CatanCk.settle(it) else it }
    }

    private fun applySetup(state: CatanState, seat: Int, move: SetupPlace): CatanState {
        val n = state.playerCount
        val second = state.phase == CatanPhase.SETUP_SECOND
        // In Cities & Knights the second placement is a city.
        val first = if (state.isCk && second) BuildingType.CITY else BuildingType.SETTLEMENT
        var s = state.copy(
            buildings = state.buildings.toMutableList().also {
                it[move.vertex] = CatanBuilding(first, seat)
            },
            roads = state.roads.toMutableList().also { it[move.edge] = seat },
            log = state.log + ("Seat $seat ${if (first == BuildingType.CITY) "raises a city" else "settles"} " +
                "at ${move.vertex} and lays a road on ${move.edge}."),
        )

        if (second) {
            // The second settlement earns one card from each adjacent
            // producing hex, supply permitting.
            val adjacent = state.topo.VERTEX_HEXES[move.vertex].mapNotNull { state.terrains[it].produces }
            val granted = adjacent.groupingBy { it }.eachCount().filter { (res, need) ->
                need <= bankSupply(state, res)
            }
            if (granted.isNotEmpty()) {
                s = s.copy(
                    resources = withCounts(s.resources, seat, granted, 1),
                    log = s.log + "Seat $seat banks ${describe(granted)} from the new lands.",
                )
            }
        }

        s = CatanTbRules.afterSetupPlace(s, seat, move.vertex, move.edge)
        val newIndex = state.setupIndex + 1
        s = refreshHarbormaster(s.copy(setupIndex = newIndex))
        return when {
            newIndex >= 2 * n -> s.copy(
                phase = CatanPhase.AWAIT_ROLL,
                turn = state.firstSeat,
                turnNumber = 1,
                log = s.log + "Setup done — seat ${state.firstSeat} leads.",
            )

            newIndex == n -> s.copy(phase = CatanPhase.SETUP_SECOND)
            else -> s
        }
    }

    private fun applyRoll(state: CatanState, seat: Int, move: RollDice): CatanState {
        if (state.isCk) return CatanCk.applyRoll(state, seat, move)
        if (state.isTb) return CatanTbRules.applyRoll(state, seat, move)
        val dice = move.forced ?: derivedDice(state)
        val total = dice[0] + dice[1]
        val s = state.copy(lastDice = dice, rngStep = state.rngStep + 1)
        return if (total == 7) {
            val firstDiscarder = (0 until s.playerCount)
                .firstOrNull { s.resourceCount(it) > 7 }
            val robbed = if (firstDiscarder != null) {
                s.copy(phase = CatanPhase.DISCARDING, discardSeat = firstDiscarder)
            } else {
                s.copy(phase = CatanPhase.ROBBER)
            }
            robbed.copy(log = robbed.log + "Seat $seat rolls 7 — the robber rides.")
        } else {
            applyProduction(s, total)
        }
    }

    /** Dice derived from the seed and the count of random events so far. */
    internal fun derivedDice(state: CatanState): List<Int> {
        val rng = Random(state.seed * 1_000_003L + state.rngStep)
        return listOf(rng.nextInt(6) + 1, rng.nextInt(6) + 1)
    }

    private fun applyProduction(state: CatanState, number: Int): CatanState {
        val gains = List(state.playerCount) { mutableMapOf<Resource, Int>() }
        for (resource in Resource.entries) {
            var demand = 0
            for (h in 0 until state.topo.HEX_COUNT) {
                if (state.numbers[h] != number) continue
                if (h == state.robber) continue
                if (state.terrains[h].produces != resource) continue
                for (v in state.topo.HEX_CORNERS[h]) {
                    val building = state.buildings[v] ?: continue
                    val amount = if (building.type == BuildingType.CITY) 2 else 1
                    gains[building.owner][resource] = (gains[building.owner][resource] ?: 0) + amount
                    demand += amount
                }
            }
            // Official ruling: when the bank cannot meet the demand, nobody
            // receives that resource this roll.
            if (demand > bankSupply(state, resource)) {
                for (perSeat in gains) perSeat.remove(resource)
            }
        }

        // Seafarers: gold fields pay a card of the owner's choice, asked for after the rest is dealt.
        val goldOwed = if (state.isSea) goldOwed(state, number) else emptyList()

        var s = state.copy(phase = CatanPhase.PLAYING)
        val whoGot = mutableListOf<String>()
        for (seat in 0 until s.playerCount) {
            val got = gains[seat].filterValues { it > 0 }
            if (got.isEmpty()) continue
            s = s.copy(resources = withCounts(s.resources, seat, got, 1))
            whoGot += "seat $seat takes ${describe(got)}"
        }
        val goldLine = goldOwed.joinToString("") { ", seat ${it.seat} is owed ${it.count} gold" }
        val said = if (whoGot.isEmpty() && goldOwed.isEmpty()) "nothing for anyone" else
            (whoGot.joinToString(", ") + goldLine).trimStart(',', ' ')
        s = s.copy(
            log = s.log + "Seat ${state.turn} rolls ${state.lastDice.joinToString(" + ")} — $said.",
        )
        if (state.isSea) s = SeaRules.payCloth(s, number)
        if (goldOwed.isEmpty()) return s
        return SeaRules.settleGold(s.copy(sea = s.sea!!.copy(gold = goldOwed)))
    }

    /** What each seat is owed for gold fields showing [number], in seat order from the roller. */
    internal fun goldOwed(state: CatanState, number: Int): List<GoldOwed> {
        val topo = state.topo
        val owed = IntArray(state.playerCount)
        for (h in 0 until topo.HEX_COUNT) {
            if (state.terrains[h] != Terrain.GOLD || state.numbers[h] != number || h == state.robber) continue
            for (v in topo.HEX_CORNERS[h]) {
                val building = state.buildings[v] ?: continue
                owed[building.owner] += if (building.type == BuildingType.CITY) 2 else 1
            }
        }
        return (0 until state.playerCount)
            .map { (state.turn + it) % state.playerCount }
            .filter { owed[it] > 0 }
            .map { GoldOwed(it, owed[it]) }
    }

    private fun applyDiscard(state: CatanState, seat: Int, move: Discard): CatanState {
        var s = state.copy(resources = withCards(state.resources, seat, move.cards, -1))
        val next = nextDiscarder(s, seat)
        s = if (next != null) {
            s.copy(discardSeat = next)
        } else {
            s.copy(phase = CatanPhase.ROBBER, discardSeat = null)
        }
        return s.copy(log = s.log + "Seat $seat discards ${describe(countOf(move.cards))}.")
    }

    private fun nextDiscarder(state: CatanState, after: Int): Int? =
        ((after + 1) until state.playerCount).firstOrNull { state.resourceCount(it) > 7 }

    private fun applyRobber(state: CatanState, seat: Int, move: MoveRobber): CatanState {
        if (state.isCk) return CatanCk.applyRobber(state, seat, move)
        val hex = state.topo.hexIndex[move.hex]
            ?: throw IllegalArgumentException("No hex at ${move.hex}")
        var s = state.copy(robber = hex, rngStep = state.rngStep + 1)
        var stolen: String? = null
        if (move.victim != null) {
            // One card at random from the victim's hand, derived like the
            // dice: same seed, next random event.
            val rng = Random(state.seed * 1_000_003L + state.rngStep)
            val victimHand = state.handOf(move.victim)
            val card = victimHand[rng.nextInt(victimHand.size)]
            val less = withCards(s.resources, move.victim, listOf(card), -1)
            s = s.copy(resources = withCards(less, seat, listOf(card), 1))
            stolen = " and steals a ${card.name.lowercase()} from seat ${move.victim}"
        }
        return s.copy(
            phase = CatanTbRules.phaseAfterRobber(s),
            log = s.log + ("Seat $seat moves the robber to the ${terrainName(state.terrains[hex])}" +
                " (${move.hex.q},${move.hex.r})$stolen."),
        )
    }

    private fun applyBuildRoad(state: CatanState, seat: Int, move: BuildRoad): CatanState {
        val free = state.phase == CatanPhase.FREE_ROADS
        var s = state.copy(roads = state.roads.toMutableList().also { it[move.edge] = seat })
        if (!free) s = payCost(s, seat, ROAD_COST)
        s = refreshLongestRoad(s)
        if (free) {
            val left = s.pendingFreeRoads - 1
            s = s.copy(pendingFreeRoads = left)
            if (left == 0) s = s.copy(phase = phaseAfterRoads(s))
        }
        s = s.copy(log = s.log + "Seat $seat builds a road on ${move.edge}.")
        if (state.sea != null) s = SeaRules.reveal(s, seat, move.edge)
        s = CatanTbRules.afterBuildRoad(s, seat, move.edge, free)
        return checkWin(s)
    }

    private fun applyBuildShip(state: CatanState, seat: Int, move: BuildShip): CatanState {
        val free = state.phase == CatanPhase.FREE_ROADS
        val sea = state.sea!!
        var s = state.copy(
            sea = sea.copy(
                ships = sea.ships.toMutableList().also { it[move.edge] = seat },
                builtThisTurn = sea.builtThisTurn + move.edge,
            ),
        )
        if (!free) s = payCost(s, seat, SeaRules.SHIP_COST)
        s = refreshLongestRoad(s)
        if (free) {
            val left = s.pendingFreeRoads - 1
            s = s.copy(pendingFreeRoads = left)
            if (left == 0) s = s.copy(phase = phaseAfterRoads(s))
        }
        return checkWin(SeaRules.reveal(s.copy(log = s.log + "Seat $seat launches a ship on ${move.edge}."), seat, move.edge))
    }

    private fun applyMoveShip(state: CatanState, seat: Int, move: MoveShip): CatanState {
        val sea = state.sea!!
        val ships = sea.ships.toMutableList().also {
            it[move.from] = NO_PLAYER
            it[move.to] = seat
        }
        // The ship is on a new edge, but it has sailed for the turn and may not sail again.
        val s = state.copy(
            sea = sea.copy(ships = ships, shipMoved = true, builtThisTurn = sea.builtThisTurn + move.to),
        )
        return checkWin(
            SeaRules.reveal(
                refreshLongestRoad(s).let { it.copy(log = it.log + "Seat $seat sails a ship from ${move.from} to ${move.to}.") },
                seat,
                move.to,
            ),
        )
    }

    private fun applyMovePirate(state: CatanState, seat: Int, move: MovePirate): CatanState {
        if (state.isCk) return CatanCk.applyPirate(state, seat, move)
        val hex = state.topo.hexIndex[move.hex] ?: throw IllegalArgumentException("No hex at ${move.hex}")
        var s = state.copy(sea = state.sea!!.copy(pirate = hex), rngStep = state.rngStep + 1)
        var stolen = ""
        if (move.victim != null) {
            val rng = Random(state.seed * 1_000_003L + state.rngStep)
            val victimHand = state.handOf(move.victim)
            val card = victimHand[rng.nextInt(victimHand.size)]
            val less = withCards(s.resources, move.victim, listOf(card), -1)
            s = s.copy(resources = withCards(less, seat, listOf(card), 1))
            stolen = " and takes a ${card.name.lowercase()} from seat ${move.victim}"
        }
        return s.copy(
            phase = CatanPhase.PLAYING,
            log = s.log + "Seat $seat sends the pirate to (${move.hex.q},${move.hex.r})$stolen.",
        )
    }

    private fun applyPickGold(state: CatanState, seat: Int, move: PickGold): CatanState {
        val sea = state.sea!!
        val s = state.copy(
            resources = withCards(state.resources, seat, move.cards, 1),
            sea = sea.copy(gold = sea.gold.drop(1)),
            log = state.log + "Seat $seat takes ${describe(countOf(move.cards))} from the gold.",
        )
        return SeaRules.settleGold(s)
    }

    private fun applyBuildSettlement(state: CatanState, seat: Int, move: BuildSettlement): CatanState {
        var s = state.copy(
            buildings = state.buildings.toMutableList().also {
                it[move.vertex] = CatanBuilding(BuildingType.SETTLEMENT, seat)
            },
        )
        s = payCost(s, seat, SETTLEMENT_COST)
        s = SeaRules.settled(s, seat, move.vertex)
        // A settlement can break another player's road, so the award is
        // recomputed for everyone.
        s = refreshLongestRoad(s)
        s = s.copy(log = s.log + "Seat $seat builds a settlement at ${move.vertex}.")
        s = CatanTbRules.afterBuildSettlement(s, seat, move.vertex)
        return checkWin(s)
    }

    private fun applyBuildCity(state: CatanState, seat: Int, move: BuildCity): CatanState {
        var s = state.copy(
            buildings = state.buildings.toMutableList().also {
                it[move.vertex] = CatanBuilding(BuildingType.CITY, seat)
            },
        )
        s = payCost(s, seat, CITY_COST)
        s = s.copy(log = s.log + "Seat $seat raises a city at ${move.vertex}.")
        // A city can be what a waiting metropolis needed.
        if (s.isCk) s = CatanCk.afterCityBuilt(s, seat)
        s = CatanTbRules.afterBuildCity(s, seat)
        return checkWin(s)
    }

    private fun applyBuyDevCard(state: CatanState, seat: Int): CatanState {
        if (state.tb?.scenario == TbScenario.BARBARIAN_ATTACK) {
            return CatanTbRules.applyBuyTbDevCard(state, seat)
        }
        val card = state.devDeck.first().copy(boughtTurn = state.turnNumber)
        val hands = state.devHands.toMutableList().also { it[seat] = it[seat] + card }
        return payCost(state, seat, DEV_COST).copy(
            devDeck = state.devDeck.drop(1),
            devHands = hands,
            devHandCounts = hands.map { it.size },
            // What was bought is not announced — only that something was.
            log = state.log + "Seat $seat buys a development card.",
        )
    }

    private fun applyPlayKnight(state: CatanState, seat: Int, move: PlayKnight): CatanState {
        val hands = removeCard(state, seat, move.card)
        val played = state.knightsPlayed.toMutableList().also { it[seat] = it[seat] + 1 }
        var s = state.copy(
            devHands = hands,
            devHandCounts = hands.map { it.size },
            knightsPlayed = played,
            devCardPlayedThisTurn = true,
            phase = CatanPhase.ROBBER,
        )
        s = refreshLargestArmy(s, seat)
        return s.copy(log = s.log + "Seat $seat plays a knight.")
    }

    private fun applyPlayRoadBuilding(state: CatanState, seat: Int, move: PlayRoadBuilding): CatanState {
        val hands = removeCard(state, seat, move.card)
        return state.copy(
            devHands = hands,
            devHandCounts = hands.map { it.size },
            devCardPlayedThisTurn = true,
            phase = CatanPhase.FREE_ROADS,
            pendingFreeRoads = 2,
            log = state.log + "Seat $seat plays Road Building.",
        )
    }

    private fun applyPlayMonopoly(state: CatanState, seat: Int, move: PlayMonopoly): CatanState {
        val resource = move.resource
        var resources = state.resources
        var seized = 0
        for (other in 0 until state.playerCount) {
            if (other == seat) continue
            val held = state.resources[other][resource] ?: 0
            if (held == 0) continue
            resources = withCounts(withCards(resources, other, List(held) { resource }, -1), seat, mapOf(resource to held), 1)
            seized += held
        }
        val hands = removeCard(state, seat, move.card)
        return state.copy(
            resources = resources,
            devHands = hands,
            devHandCounts = hands.map { it.size },
            devCardPlayedThisTurn = true,
            log = state.log + "Seat $seat plays Monopoly — seizes $seized ${resource.name.lowercase()}.",
        )
    }

    private fun applyPlayYearOfPlenty(state: CatanState, seat: Int, move: PlayYearOfPlenty): CatanState {
        val hands = removeCard(state, seat, move.card)
        return state.copy(
            resources = withCards(state.resources, seat, move.take, 1),
            devHands = hands,
            devHandCounts = hands.map { it.size },
            devCardPlayedThisTurn = true,
            log = state.log + "Seat $seat plays Year of Plenty — takes ${describe(countOf(move.take))}.",
        )
    }

    private fun applyOfferTrade(state: CatanState, seat: Int, move: OfferTrade): CatanState {
        val audience = if (move.to == null) "the table" else "seat ${move.to}"
        val offered = state.copy(
            log = state.log + "Seat $seat offers ${describe(countOf(move.give))} for " +
                "${describe(countOf(move.get))} to $audience.",
        )
        val offer = TradeOffer(by = seat, to = move.to, give = move.give, get = move.get)
        val first = nextAsker(offered, offer, seat)
            ?: return offered.copy(log = offered.log + "Nobody has any cards to trade.")
        return offered.copy(
            phase = CatanPhase.TRADE_PENDING,
            pendingTrade = offer.copy(asking = first),
        )
    }

    /**
     * The next seat to ask after [after], or null when the round is over. An
     * addressed offer asks only its addressee; an open one walks the table in
     * seat order, skipping seats with no cards (they could neither pay nor counter).
     */
    private fun nextAsker(state: CatanState, offer: TradeOffer, after: Int): Int? {
        if (offer.to != null) return if (after == offer.by) offer.to else null
        var s = (after + 1) % state.playerCount
        while (s != offer.by) {
            if (state.resourceCount(s) > 0) return s
            s = (s + 1) % state.playerCount
        }
        return null
    }

    /** Moves the offer on to the next seat, or closes the round when everyone has answered. */
    private fun advanceTrade(state: CatanState, offer: TradeOffer, after: Int, said: String): CatanState {
        val next = nextAsker(state, offer, after)
        val log = state.log + said
        if (next != null) {
            return state.copy(pendingTrade = offer.copy(asking = next), log = log)
        }
        if (offer.counters.isNotEmpty()) {
            return state.copy(
                phase = CatanPhase.TRADE_COUNTERS,
                pendingTrade = offer.copy(asking = -1),
                log = log,
            )
        }
        return state.copy(
            phase = CatanPhase.PLAYING,
            pendingTrade = null,
            log = log + "Nobody takes the offer.",
        )
    }

    /** Seat [a] hands [aGives] to seat [b] and gets [bGives] back. */
    private fun swapCards(
        resources: List<Map<Resource, Int>>,
        a: Int,
        aGives: List<Resource>,
        b: Int,
        bGives: List<Resource>,
    ): List<Map<Resource, Int>> {
        var r = withCards(resources, a, aGives, -1)
        r = withCards(r, b, bGives, -1)
        r = withCards(r, b, aGives, 1)
        return withCards(r, a, bGives, 1)
    }

    private fun applyAcceptTrade(state: CatanState, seat: Int): CatanState {
        if (state.ck?.goodsOffer != null) return CatanCk.answerOffer(state, seat, accept = true)
        val offer = state.pendingTrade!!
        return state.copy(
            phase = CatanPhase.PLAYING,
            pendingTrade = null,
            resources = swapCards(state.resources, offer.by, offer.give, seat, offer.get),
            log = state.log + "Seat $seat accepts — the cards cross the table.",
        )
    }

    private fun applyDeclineTrade(state: CatanState, seat: Int): CatanState =
        if (state.ck?.goodsOffer != null) {
            CatanCk.answerOffer(state, seat, accept = false)
        } else {
            advanceTrade(state, state.pendingTrade!!, seat, "Seat $seat declines the offer.")
        }

    private fun applyCounterTrade(state: CatanState, seat: Int, move: CounterTrade): CatanState {
        val offer = state.pendingTrade!!
        val counter = TradeCounter(by = seat, give = move.give, get = move.get)
        return advanceTrade(
            state,
            offer.copy(counters = offer.counters + counter),
            seat,
            "Seat $seat counters: ${describe(countOf(move.give))} for ${describe(countOf(move.get))}.",
        )
    }

    private fun applyAcceptCounter(state: CatanState, move: AcceptCounter): CatanState {
        if (state.ck?.goodsOffer != null) return CatanCk.acceptCounter(state, move)
        val offer = state.pendingTrade!!
        val counter = offer.counters.first { it.by == move.seat }
        return state.copy(
            phase = CatanPhase.PLAYING,
            pendingTrade = null,
            resources = swapCards(state.resources, offer.by, counter.get, counter.by, counter.give),
            log = state.log + "Seat ${offer.by} takes seat ${counter.by}'s counter — the cards cross the table.",
        )
    }

    private fun applyDismissCounters(state: CatanState): CatanState =
        if (state.ck?.goodsOffer != null) CatanCk.dismissCounters(state) else state.copy(
            phase = CatanPhase.PLAYING,
            pendingTrade = null,
            log = state.log + "Seat ${state.turn} turns the counter-offers down.",
        )

    private fun applyMaritimeTrade(state: CatanState, seat: Int, move: MaritimeTrade): CatanState {
        val ratio = bestPortRatio(state, seat, move.give)
        val paid = withCards(state.resources, seat, List(ratio) { move.give }, -1)
        val s = state.copy(resources = withCards(paid, seat, listOf(move.get), 1))
        val via = if (ratio == 4) "the bank" else "a $ratio:1 harbour"
        return s.copy(
            log = s.log + ("Seat $seat trades $ratio ${move.give.name.lowercase()} for a " +
                "${move.get.name.lowercase()} via $via."),
        )
    }

    private fun applyEndTurn(state: CatanState, seat: Int): CatanState {
        // Defensive: a player already at the target wins rather than passes.
        val settled = checkWin(state)
        if (settled.phase == CatanPhase.GAME_OVER) return settled

        val tb = settled.tb
        if (tb != null) {
            if (tb.scenario == TbScenario.BARBARIAN_ATTACK && tb.tbKnights.any { it.owner == seat }) {
                return settled.copy(phase = CatanPhase.TB_KNIGHT_MOVE)
            }
            if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS) {
                return CatanTbRules.startWagonPhase(settled, seat)
            }
        }
        return finishTurnTransition(settled)
    }

    internal fun finishTurnTransition(state: CatanState): CatanState {
        val next = (state.turn + 1) % state.playerCount
        val s = (if (state.isCk) CatanCk.endTurn(state) else state).copy(
            turn = next,
            turnNumber = state.turnNumber + 1,
            phase = CatanPhase.AWAIT_ROLL,
            devCardPlayedThisTurn = false,
            pendingTrade = null,
            sea = state.sea?.copy(builtThisTurn = emptyList(), shipMoved = false),
            tb = CatanTbRules.endTurnReset(state),
        )
        // Someone can cross the target on another player's turn (a broken
        // Longest Road re-awarded to a third player); they win when their
        // own turn arrives.
        return checkWin(s)
    }

    /** Where play goes after free roads: a card played before the roll returns to the roll. */
    private fun phaseAfterRoads(state: CatanState): CatanPhase =
        if (state.ck?.back == Back.AWAIT_ROLL) CatanPhase.AWAIT_ROLL else CatanPhase.PLAYING

    private fun applyEndFreeRoads(state: CatanState, seat: Int): CatanState =
        state.copy(
            phase = phaseAfterRoads(state),
            pendingFreeRoads = 0,
            log = state.log + "Seat $seat forfeits the remaining free road.",
        )

    // -----------------------------------------------------------------------
    // Scoring
    // -----------------------------------------------------------------------

    /**
     * Victory points everyone at the table can count: buildings, the two
     * awards, and nothing hidden. Hidden victory-point cards are added on
     * top by [victoryPoints], which is only meaningful for the holder's own
     * view or the host's copy.
     */
    fun publicVictoryPoints(state: CatanState): List<Int> {
        if (state.isCk) return CatanCk.publicVictoryPoints(state)
        if (state.isTb) return CatanTbRules.publicVictoryPoints(state)
        val points = IntArray(state.playerCount)
        state.buildings.forEach { building ->
            if (building != null) {
                points[building.owner] += if (building.type == BuildingType.CITY) 2 else 1
            }
        }
        state.longestRoadOwner?.let { points[it] += 5 }
        state.largestArmyOwner?.let { points[it] += 5 }
        state.harbormaster?.let { points[it] += HARBORMASTER_POINTS }
        if (state.isSea) for (seat in points.indices) points[seat] += SeaRules.bonusPoints(state, seat)
        return points.toList()
    }

    // -----------------------------------------------------------------------
    // The Harbormaster
    // -----------------------------------------------------------------------

    /** The scenario's title: points for a harbour town and for the Harbormaster. */
    const val HARBORMASTER_MINIMUM = 3
    const val HARBORMASTER_POINTS = 2

    /** Whether this table plays the Harbormaster (never in a Seafarers game, which has its own maps). */
    internal fun harbormasterGame(state: CatanState): Boolean =
        (state.options.baseScenario == BaseScenario.HARBORMASTER ||
            state.tb?.variants?.contains(TbVariant.HARBORMASTER) == true) && !state.isSea

    /** Harbour points: a settlement on a harbour counts 1, a city 2, for each harbour it touches. */
    fun harbourPoints(state: CatanState, seat: Int): Int {
        var total = 0
        for (port in state.ports) {
            val (a, b) = state.topo.EDGE_VERTICES[port.edge]
            val own = listOfNotNull(state.buildings[a], state.buildings[b]).firstOrNull { it.owner == seat }
            if (own != null) total += if (own.type == BuildingType.CITY) 2 else 1
        }
        return total
    }

    /** Gives the title to the first seat with three harbour points, and to a seat with strictly more than the holder. */
    internal fun refreshHarbormaster(state: CatanState): CatanState {
        if (!harbormasterGame(state)) return state
        val points = List(state.playerCount) { harbourPoints(state, it) }
        val holder = state.harbormaster
        val best = points.max()
        val leaders = points.indices.filter { points[it] == best }
        val next = when {
            holder == null -> leaders.singleOrNull()?.takeIf { best >= HARBORMASTER_MINIMUM }
            best > points[holder] -> leaders.singleOrNull() ?: holder
            else -> holder
        }
        if (next == holder) return state
        return state.copy(
            harbormaster = next,
            log = state.log + if (holder == null) {
                "Seat $next is now harbormaster."
            } else {
                "Seat $next has taken the title harbormaster from seat $holder."
            },
        )
    }

    fun victoryPoints(state: CatanState, seat: Int): Int =
        publicVictoryPoints(state)[seat] +
            state.devHands[seat].count { it.type == DevCardType.VICTORY_POINT } +
            CatanTbRules.secretVictoryPoints(state, seat)

    internal fun checkWin(settled: CatanState): CatanState {
        if (settled.phase == CatanPhase.GAME_OVER) return settled
        val state = refreshHarbormaster(settled)
        val seat = state.turn
        val points = victoryPoints(state, seat)
        if (points < CatanTbRules.pointsRequiredToWin(state, seat)) return state
        return state.copy(
            phase = CatanPhase.GAME_OVER,
            winner = seat,
            log = state.log + "Seat $seat reveals $points victory points and wins.",
        )
    }

    /**
     * Recomputes everyone's road lengths and re-awards Longest Road.
     *
     * The award needs a strictly longer road than the holder's; equal length
     * leaves it where it is, exactly as the published rule keeps the first
     * builder ahead of a builder who merely matches them. If the holder's
     * road falls below five segments the award reopens to the longest road
     * of five or more, lowest seat first on a tie.
     */
    internal fun refreshLongestRoad(state: CatanState): CatanState {
        val lengths = (0 until state.playerCount).map { longestRoadFor(state, it) }
        val holder = state.longestRoadOwner
        val best = lengths
            .withIndex()
            .filter { it.value >= LONGEST_ROAD_MIN }
            .maxByOrNull { it.value } // first of the maximum: lowest seat on a tie

        val newOwner = when {
            holder != null && lengths[holder] >= LONGEST_ROAD_MIN &&
                (best == null || best.value <= lengths[holder]) -> holder

            else -> best?.index
        }
        if (newOwner == holder) return state
        val line = if (newOwner == null) {
            "Longest Road falls vacant."
        } else {
            "Seat $newOwner takes Longest Road (${lengths[newOwner]} segments)."
        }
        return state.copy(longestRoadOwner = newOwner, log = state.log + line)
    }

    /**
     * The seat's longest single road: a simple path over its own edges that
     * never passes through an opponent's building and never revisits a
     * vertex (so a figure of two loops sharing an intersection counts as
     * one road, not two — the intersection is a branch).
     */
    fun longestRoadFor(state: CatanState, seat: Int): Int {
        if (state.isSea) return SeaRules.longestRouteFor(state, seat)
        if (state.isTb) return CatanTbRules.longestRoadFor(state, seat)
        var best = 0
        val blocked = BooleanArray(state.topo.VERTEX_COUNT)
        for (v in 0 until state.topo.VERTEX_COUNT) {
            val building = state.buildings[v]
            if (building != null && building.owner != seat) blocked[v] = true
        }
        state.ck?.knights?.forEach { if (it.owner != seat) blocked[it.vertex] = true }
        for (start in 0 until state.topo.VERTEX_COUNT) {
            if (state.topo.VERTEX_EDGES[start].none { state.roads[it] == seat }) continue
            val visited = BooleanArray(state.topo.VERTEX_COUNT)
            best = maxOf(best, roadDfs(state, seat, start, blocked, visited))
        }
        return best
    }

    private fun roadDfs(
        state: CatanState,
        seat: Int,
        v: Int,
        blocked: BooleanArray,
        visited: BooleanArray,
    ): Int {
        visited[v] = true
        var best = 0
        for (e in state.topo.VERTEX_EDGES[v]) {
            if (state.roads[e] != seat) continue
            val w = state.topo.otherEnd(e, v)
            if (visited[w]) continue
            if (blocked[w]) {
                // The segment may run up to an opponent's building, but not
                // through it.
                best = maxOf(best, 1)
            } else {
                best = maxOf(best, 1 + roadDfs(state, seat, w, blocked, visited))
            }
        }
        visited[v] = false
        return best
    }

    /**
     * Recomputes Largest Army: first to three knights takes it, and it is
     * stolen only by a strictly larger army.
     */
    private fun refreshLargestArmy(state: CatanState, seat: Int): CatanState {
        val holder = state.largestArmyOwner
        val newOwner = when {
            holder == null && state.knightsPlayed[seat] >= LARGEST_ARMY_MIN -> seat
            holder != null && holder != seat &&
                state.knightsPlayed[seat] > state.knightsPlayed[holder] -> seat

            else -> holder
        }
        if (newOwner == holder) return state
        return state.copy(
            largestArmyOwner = newOwner,
            log = state.log + "Seat $newOwner takes Largest Army (${state.knightsPlayed[seat]} knights).",
        )
    }

    // -----------------------------------------------------------------------
    // Resources
    // -----------------------------------------------------------------------

    /** The bank's remaining cards of [resource]: what is not in players' hands. */
    fun bankSupply(state: CatanState, resource: Resource): Int =
        BANK_PER_RESOURCE - state.resources.sumOf { it[resource] ?: 0 }

    internal fun affordable(state: CatanState, seat: Int, cost: Map<Resource, Int>): Boolean =
        cost.all { (resource, need) -> (state.resources[seat][resource] ?: 0) >= need }

    internal fun payCost(state: CatanState, seat: Int, cost: Map<Resource, Int>): CatanState =
        state.copy(resources = withCounts(state.resources, seat, cost, -1))

    private fun countOf(cards: List<Resource>): Map<Resource, Int> =
        cards.groupingBy { it }.eachCount()

    /** Hands with [delta] of each resource added to (or, with negative sign, removed from) [seat]'s. */
    internal fun withCounts(
        resources: List<Map<Resource, Int>>,
        seat: Int,
        delta: Map<Resource, Int>,
        sign: Int,
    ): List<Map<Resource, Int>> {
        val hand = resources[seat].toMutableMap()
        for ((resource, n) in delta) hand[resource] = (hand[resource] ?: 0) + sign * n
        return resources.toMutableList().also { it[seat] = hand }
    }

    /** Hands with each card of [cards] added to (or removed from) [seat]'s. */
    internal fun withCards(
        resources: List<Map<Resource, Int>>,
        seat: Int,
        cards: List<Resource>,
        sign: Int,
    ): List<Map<Resource, Int>> = withCounts(resources, seat, countOf(cards), sign)

    /** The card with id [card], removed from [seat]'s hand. */
    private fun removeCard(state: CatanState, seat: Int, card: Int): List<List<DevCard>> =
        state.devHands.toMutableList().also { hands ->
            hands[seat] = hands[seat].filterNot { it.id == card }
        }

    /**
     * The best ratio [seat] can trade [give] at: 2:1 through a matching
     * resource harbour, 3:1 through a generic one, otherwise the bank's 4:1.
     */
    fun bestPortRatio(state: CatanState, seat: Int, give: Resource): Int {
        var best = 4
        for (port in state.ports) {
            if (port.resource != null && port.resource != give) continue
            if (port.ratio >= best) continue
            val (a, b) = state.topo.EDGE_VERTICES[port.edge]
            val mine = state.buildings[a]?.owner == seat || state.buildings[b]?.owner == seat
            if (mine) best = port.ratio
        }
        if (best > 3 && state.sea?.harbourSeats?.contains(seat) == true) best = 3
        return best
    }

    /** 3 if [seat] has a settlement on a generic harbour, else the bank's 4. */
    fun genericPortRatio(state: CatanState, seat: Int): Int {
        for (port in state.ports) {
            if (port.resource != null) continue
            val (a, b) = state.topo.EDGE_VERTICES[port.edge]
            if (state.buildings[a]?.owner == seat || state.buildings[b]?.owner == seat) return port.ratio
        }
        return if (state.sea?.harbourSeats?.contains(seat) == true) 3 else 4
    }

    // -----------------------------------------------------------------------
    // Results, redaction and wire format
    // -----------------------------------------------------------------------

    override fun isFinished(state: CatanState): Boolean = state.phase == CatanPhase.GAME_OVER

    override fun summary(state: CatanState): String = when (val winner = state.winner) {
        null -> publicVictoryPoints(state)
            .mapIndexed { seat, points -> "S$seat $points" }
            .joinToString("  ")

        else -> "Seat $winner wins"
    }

    override fun viewFor(state: CatanState, seat: Int): CatanState = CatanTbRules.viewFor(
        CatanCk.viewFor(
            state.copy(
                // Hidden information stays with the holder and the host.
                seed = 0L,
                devDeck = emptyList(),
                sea = state.sea?.copy(fogDeck = emptyList(), treasures = emptyList()),
                devHands = state.devHands.mapIndexed { index, hand ->
                    if (index == seat) hand else emptyList()
                },
            ),
            seat,
        ),
        seat,
    )

    override fun encodeState(state: CatanState): String = json.encodeToString(state)

    override fun decodeState(json: String): CatanState = this.json.decodeFromString(json)

    override fun encodeMove(move: CatanMove): String = json.encodeToString(move)

    override fun decodeMove(json: String): CatanMove = this.json.decodeFromString(json)

    // -----------------------------------------------------------------------
    // Wording
    // -----------------------------------------------------------------------

    internal fun describe(counts: Map<Resource, Int>): String =
        counts.entries.joinToString(" + ") { (resource, n) -> "$n ${resource.name.lowercase()}" }

    private fun terrainName(terrain: Terrain): String =
        terrain.name.lowercase().replace('_', ' ')
}
