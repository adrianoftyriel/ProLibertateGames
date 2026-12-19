package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.catan.AcceptCounter
import org.prolibertate.games.game.catan.AcceptTrade
import org.prolibertate.games.game.catan.ActivateKnight
import org.prolibertate.games.game.catan.BoostWagonWithGrain
import org.prolibertate.games.game.catan.BuildBridge
import org.prolibertate.games.game.catan.BuildCity
import org.prolibertate.games.game.catan.BuildRoad
import org.prolibertate.games.game.catan.BuildShip
import org.prolibertate.games.game.catan.BuildWonder
import org.prolibertate.games.game.catan.DigCanal
import org.prolibertate.games.game.catan.DiscardKnightForTokens
import org.prolibertate.games.game.catan.DriveOffBarbarian
import org.prolibertate.games.game.catan.EndTbKnightPhase
import org.prolibertate.games.game.catan.EndWagonPhase
import org.prolibertate.games.game.catan.MoveBarbarianSeven
import org.prolibertate.games.game.catan.MovePirate
import org.prolibertate.games.game.catan.MoveTbKnight
import org.prolibertate.games.game.catan.MoveWagon
import org.prolibertate.games.game.catan.PassOldBoot
import org.prolibertate.games.game.catan.PlaceCamel
import org.prolibertate.games.game.catan.PlaceNeutralRoad
import org.prolibertate.games.game.catan.PlaceNeutralSettlement
import org.prolibertate.games.game.catan.PlayTbDevCard
import org.prolibertate.games.game.catan.RaidFortress
import org.prolibertate.games.game.catan.MoveShip
import org.prolibertate.games.game.catan.SpendFish
import org.prolibertate.games.game.catan.TbDevCard
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.Topology
import org.prolibertate.games.game.catan.TradeGoldForResource
import org.prolibertate.games.game.catan.UpgradeBaggageTrain
import org.prolibertate.games.game.catan.UseTradeTokenForcedTrade
import org.prolibertate.games.game.catan.UseTradeTokenRobber
import org.prolibertate.games.game.catan.BuildSettlement
import org.prolibertate.games.game.catan.BuildWall
import org.prolibertate.games.game.catan.BuyDevCard
import org.prolibertate.games.game.catan.BuyImprovement
import org.prolibertate.games.game.catan.CatanBoard
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.ChaseRobber
import org.prolibertate.games.game.catan.Chore
import org.prolibertate.games.game.catan.CounterTrade
import org.prolibertate.games.game.catan.DeclineTrade
import org.prolibertate.games.game.catan.DevCard
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.Discard
import org.prolibertate.games.game.catan.EndFreeRoads
import org.prolibertate.games.game.catan.EndSmith
import org.prolibertate.games.game.catan.EndTurn
import org.prolibertate.games.game.catan.CounterGoods
import org.prolibertate.games.game.catan.GoodsBankTrade
import org.prolibertate.games.game.catan.GoodsCounter
import org.prolibertate.games.game.catan.Good
import org.prolibertate.games.game.catan.HexCoord
import org.prolibertate.games.game.catan.HireKnight
import org.prolibertate.games.game.catan.MaritimeTrade
import org.prolibertate.games.game.catan.MoveKnight
import org.prolibertate.games.game.catan.MoveRobber
import org.prolibertate.games.game.catan.OfferGoods
import org.prolibertate.games.game.catan.OfferTrade
import org.prolibertate.games.game.catan.PickGold
import org.prolibertate.games.game.catan.PillageCity
import org.prolibertate.games.game.catan.PlaceKnight
import org.prolibertate.games.game.catan.PlaceMetropolis
import org.prolibertate.games.game.catan.TradeCounter
import org.prolibertate.games.game.catan.PlayKnight
import org.prolibertate.games.game.catan.PlayMonopoly
import org.prolibertate.games.game.catan.PlayProgress
import org.prolibertate.games.game.catan.PlayRoadBuilding
import org.prolibertate.games.game.catan.PlayYearOfPlenty
import org.prolibertate.games.game.catan.ProgressCard
import org.prolibertate.games.game.catan.ProgressType
import org.prolibertate.games.game.catan.PromoteKnight
import org.prolibertate.games.game.catan.RelocateKnight
import org.prolibertate.games.game.catan.RemoveKnight
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.RollDice
import org.prolibertate.games.game.catan.SetupPlace
import org.prolibertate.games.game.catan.Track

/**
 * What a player can ask to build by tapping the board. Wall and Knight exist
 * only in Cities & Knights; the base game's build menu lists the first three.
 */
enum class BuildKind {
    ROAD, SETTLEMENT, CITY, WALL, KNIGHT,

    /** Seafarers: a ship, laid on a sea edge. */
    SHIP,

    /** Pirate Islands: raid a fortress; the target is the fortress hex. */
    RAID,

    /** Great Canal: dig a canal tile; the target is the tile. */
    DIG,

    /** Wonders of Catan: the next stage of the wonder, which needs no tap on the board. */
    WONDER,

    /** Rivers of Katan: a bridge across a river crossing. */
    BRIDGE;

    companion object {
        val BASE: List<BuildKind> = listOf(ROAD, SETTLEMENT, CITY)

        /** Seafarers adds the ship, listed after the road it sails beside. */
        val SEAFARERS: List<BuildKind> = listOf(ROAD, SHIP, SETTLEMENT, CITY)

        /** The kinds a table's build menu lists: the scenario's own raid or wonder follows the usual ones. */
        fun of(state: CatanState): List<BuildKind> {
            val sea = state.sea
            val extras = buildList {
                if (state.tb?.scenario == TbScenario.RIVERS) add(BRIDGE)
                if (sea != null && sea.fortress.isNotEmpty()) add(RAID)
                if (sea != null && sea.canalUnits.isNotEmpty()) add(DIG)
                if (sea != null && sea.wonders.isNotEmpty()) add(WONDER)
            }
            val usual = when {
                state.isCk -> entries.filter { it != SHIP || state.isSea } - listOf(RAID, DIG, WONDER, BRIDGE)
                state.isSea -> SEAFARERS
                else -> BASE
            }
            return usual + extras
        }
    }
}

/**
 * The parts of the board the player may tap right now. Everything else is inert.
 * [knights] are crossings holding one of the player's own knights that can do
 * something this turn: tapping one opens its menu.
 */
data class BoardTargets(
    val vertices: Set<Int> = emptySet(),
    val edges: Set<Int> = emptySet(),
    val hexes: Set<Int> = emptySet(),
    val knights: Set<Int> = emptySet(),
    /** Seafarers: the player's ships that can sail this turn, tapped to pick one up. */
    val ships: Set<Int> = emptySet(),
    /** The player's other knights: tappable for their menu, but with nothing to do, so not ringed. */
    val idleKnights: Set<Int> = emptySet(),
    /** Barbarian Attack: edges holding T&B knights ready to move. */
    val tbKnights: Set<Int> = emptySet(),
    /** Flagship T&B: edges holding barbarians that can be moved on a 7. */
    val barbarianEdges: Set<Int> = emptySet(),
) {
    val isEmpty: Boolean
        get() = vertices.isEmpty() && edges.isEmpty() && hexes.isEmpty() && knights.isEmpty() &&
            idleKnights.isEmpty() && ships.isEmpty() && tbKnights.isEmpty() && barbarianEdges.isEmpty()

    /** Every crossing a tap can land on. */
    val tappableVertices: Set<Int> get() = vertices + knights + idleKnights
}

/**
 * A progress card that is waiting for a tap on the board: [plays] are every play
 * of it the engine accepts, and the player's tap picks one. [firstHex] is the
 * first of the two hexes an Inventor swaps, once tapped.
 */
data class ArmedCard(val kind: ProgressType, val plays: List<PlayProgress>, val firstHex: Int? = null)

/** One progress card in the local player's hand, and the plays the engine allows for it. */
data class ProgressInHand(val card: ProgressCard, val plays: List<PlayProgress>) {
    val playable: Boolean get() = plays.isNotEmpty()
}

/** What a tap on the board amounts to. */
sealed interface TapOutcome {
    /** Nothing: the tap landed somewhere that is not a legal target. */
    data object Ignored : TapOutcome

    /** Send this move to the table. */
    data class Submit(val move: CatanMove) : TapOutcome

    /** Setup: remember this settlement; the road that goes with it is tapped next. */
    data class PickSetupVertex(val vertex: Int) : TapOutcome

    /** The robber's (or the pirate's) hex has more than one possible victim: ask which. */
    data class PickRobberVictim(val hex: HexCoord, val victims: List<Int>, val pirate: Boolean = false) : TapOutcome

    /** Seafarers: one of the player's ships was tapped; its destination is tapped next. */
    data class PickShip(val edge: Int) : TapOutcome

    /** One of the player's own knights was tapped: open its menu. */
    data class PickKnight(val vertex: Int) : TapOutcome

    /** An Inventor's first hex was tapped; the second completes the swap. */
    data class PickFirstHex(val hex: Int) : TapOutcome

    /** Barbarian Attack: a T&B knight on [edge] was tapped to move. */
    data class PickTbKnight(val knightId: Int, val edge: Int) : TapOutcome

    /** Flagship T&B: a barbarian on [edge] was picked to move on a 7. */
    data class PickBarbarianEdge(val edge: Int) : TapOutcome

    /** Flagship T&B: moving a barbarian on a 7 can steal from multiple adjacent owners. */
    data class PickBarbarianVictim(val fromEdge: Int, val toEdge: Int, val victims: List<Int>) : TapOutcome
}

/**
 * One development card in the local player's hand, and what can be done with it
 * right now. [plays] is empty when it cannot be played this turn (bought this
 * turn, a card has already been played, a victory-point card, or it is not the
 * player's turn).
 */
data class DevCardInHand(val card: DevCard, val plays: List<CatanMove>) {
    val playable: Boolean get() = plays.isNotEmpty()
}

/**
 * The rules of *tapping*: given the game state, the moves the engine says are
 * legal, and what the player has selected, what can be tapped and what a tap does.
 *
 * Pure functions with no Android and no Compose, so the whole interaction model is
 * unit-tested (`CatanInteractionTest`). The screen holds the two bits of UI state
 * ([BuildKind] and the chosen setup settlement) and passes them in; it contains no
 * game rules of its own. **Anything that decides whether a tap is allowed belongs
 * here, never in a composable** — the engine's [legal] list is the single source
 * of truth, so the UI can never offer a move the rules would refuse.
 */
object CatanInteraction {

    // --- Staged placements and drag-to-build ------------------------------------

    /** A place on the board a dragged piece is over: one crossing or one edge. */
    data class Spot(val vertex: Int? = null, val edge: Int? = null)

    /**
     * The spot a finger at [at] (board pixels) is nearest to, among [targets]. [reach] is
     * generous (fingers cover what they point at), and edges are only offered when no
     * crossing is lit, matching what a tap would do.
     */
    fun snap(layout: BoardLayout, targets: BoardTargets, at: Pt, reach: Float): Spot? = when {
        targets.tappableVertices.isNotEmpty() ->
            layout.nearestVertex(at, reach, targets.tappableVertices)?.let { Spot(vertex = it) }

        targets.edges.isNotEmpty() -> layout.nearestEdge(at, reach, targets.edges)?.let { Spot(edge = it) }
        else -> null
    }

    /** The move a build tap or drop would make, if it is a placement that waits for ✓. */
    fun stageable(outcome: TapOutcome, building: BuildKind?): CatanMove? {
        if (building == null || outcome !is TapOutcome.Submit) return null
        return outcome.move.takeIf {
            it is BuildRoad || it is BuildBridge || it is BuildShip || it is BuildSettlement ||
                it is BuildCity || it is BuildWall || it is HireKnight
        }
    }

    /** Where a staged move sits on the board, for drawing its ghost. */
    fun spotOf(move: CatanMove?): Spot = when (move) {
        is BuildRoad -> Spot(edge = move.edge)
        is BuildBridge -> Spot(edge = move.edge)
        is BuildShip -> Spot(edge = move.edge)
        is BuildSettlement -> Spot(vertex = move.vertex)
        is BuildCity -> Spot(vertex = move.vertex)
        is BuildWall -> Spot(vertex = move.vertex)
        is HireKnight -> Spot(vertex = move.vertex)
        else -> Spot()
    }

    // --- Context menu: tap a spot to see what can be built there ------------------

    /** One line of the board's context menu: what it builds, what it costs, and the move it makes. */
    data class SpotOption(val label: String, val cost: String, val move: CatanMove)

    /** The crossings and edges that open a context menu when tapped. */
    data class MenuSpots(val vertices: Set<Int> = emptySet(), val edges: Set<Int> = emptySet())

    /**
     * Whether the table is in free play, where a bare tap on the board means "what can I do
     * here?". Setup, the robber, queued chores and free roads each have their own taps.
     */
    private fun freePlay(legal: List<CatanMove>): Boolean =
        legal.isNotEmpty() && legal.none {
            it is SetupPlace || it is MoveRobber || it is MovePirate || it is EndFreeRoads || it is EndSmith ||
                it is PlaceCamel || it is PlaceNeutralRoad || it is PlaceNeutralSettlement ||
                it is EndTbKnightPhase || it is EndWagonPhase || it is MoveBarbarianSeven
        } && choreVertices(legal).isEmpty()

    private fun buildsAtVertex(move: CatanMove): Int? = when (move) {
        is BuildSettlement -> move.vertex
        is BuildCity -> move.vertex
        is BuildWall -> move.vertex
        is HireKnight -> move.vertex
        else -> null
    }

    private fun buildsAtEdge(move: CatanMove): Int? = when (move) {
        is BuildRoad -> move.edge
        is BuildBridge -> move.edge
        is BuildShip -> move.edge
        else -> null
    }

    /** Every spot with at least one legal build on it. Empty unless the table is in free play. */
    fun menuSpots(legal: List<CatanMove>): MenuSpots {
        if (!freePlay(legal)) return MenuSpots()
        return MenuSpots(
            vertices = legal.mapNotNull(::buildsAtVertex).toSet(),
            edges = legal.mapNotNull(::buildsAtEdge).toSet(),
        )
    }

    /** The menu for [spot]: each legal build there, in the order the build menu lists them. */
    fun spotOptions(legal: List<CatanMove>, spot: Spot): List<SpotOption> {
        if (!freePlay(legal)) return emptyList()
        val options = legal.mapNotNull { move ->
            val here = (spot.vertex != null && buildsAtVertex(move) == spot.vertex) ||
                (spot.edge != null && buildsAtEdge(move) == spot.edge)
            if (!here) return@mapNotNull null
            when (move) {
                is BuildRoad -> SpotOption(CatanText.ROAD, CatanText.ROAD_COST, move)
                is BuildBridge -> SpotOption(CatanText.BRIDGE, CatanText.BRIDGE_COST_TEXT, move)
                is BuildShip -> SpotOption(CatanText.SHIP, CatanText.SHIP_COST_TEXT, move)
                is BuildSettlement -> SpotOption(CatanText.SETTLEMENT, CatanText.SETTLEMENT_COST, move)
                is BuildCity -> SpotOption(CatanText.CITY, CatanText.CITY_COST, move)
                is BuildWall -> SpotOption(CatanText.WALL, CatanText.WALL_COST, move)
                is HireKnight -> SpotOption(CatanText.KNIGHT, CatanText.KNIGHT_COST, move)
                else -> null
            }
        }
        val order = listOf(CatanText.ROAD, CatanText.BRIDGE, CatanText.SHIP, CatanText.SETTLEMENT, CatanText.CITY, CatanText.WALL, CatanText.KNIGHT)
        return options.sortedBy { order.indexOf(it.label) }
    }

    /** Placements that wait for ✓ in the landscape HUD, whether chosen by build mode or from the menu. */
    fun stageableMove(move: CatanMove): Boolean =
        move is BuildRoad || move is BuildBridge || move is BuildShip || move is BuildSettlement ||
            move is BuildCity || move is BuildWall || move is HireKnight

    // --- Board ---------------------------------------------------------------

    fun targets(
        state: CatanState,
        legal: List<CatanMove>,
        building: BuildKind?,
        setupVertex: Int?,
        movingKnight: Int? = null,
        armed: ArmedCard? = null,
        /** The local seat, so its sleeping knights can be tapped for their menu too. */
        localSeat: Int? = null,
        /** Seafarers: the ship that has been picked up and is waiting for a destination. */
        movingShip: Int? = null,
        /** Barbarian Attack: T&B knight id picked up for movement. */
        movingTbKnight: Int? = null,
        /** Flagship T&B: barbarian edge picked up on a 7. */
        movingBarbarian: Int? = null,
    ): BoardTargets {
        val setup = legal.filterIsInstance<SetupPlace>()
        if (setup.isNotEmpty()) {
            return if (setupVertex == null) {
                BoardTargets(vertices = setup.map { it.vertex }.toSet())
            } else {
                BoardTargets(edges = setup.filter { it.vertex == setupVertex }.map { it.edge }.toSet())
            }
        }

        // Traders & Barbarians phases
        if (state.phase == CatanPhase.TB_CARAVAN_PLACE) {
            return BoardTargets(edges = legal.filterIsInstance<PlaceCamel>().map { it.edge }.toSet())
        }
        if (state.phase == CatanPhase.TB_NEUTRAL_PLACE) {
            val neutralSettles = legal.filterIsInstance<PlaceNeutralSettlement>()
            return if (neutralSettles.isNotEmpty()) {
                if (setupVertex == null) {
                    BoardTargets(vertices = neutralSettles.map { it.vertex }.toSet())
                } else {
                    BoardTargets(edges = neutralSettles.filter { it.vertex == setupVertex }.map { it.edge }.toSet())
                }
            } else {
                BoardTargets(edges = legal.filterIsInstance<PlaceNeutralRoad>().map { it.edge }.toSet())
            }
        }
        if (state.phase == CatanPhase.TB_KNIGHT_MOVE) {
            return if (movingTbKnight != null) {
                BoardTargets(
                    edges = legal.filterIsInstance<MoveTbKnight>().filter { it.knightId == movingTbKnight }.map { it.toEdge }.toSet(),
                )
            } else {
                val ids = legal.filterIsInstance<MoveTbKnight>().map { it.knightId }.toSet()
                val edges = state.tb?.tbKnights?.filter { it.id in ids }?.map { it.edge }?.toSet().orEmpty()
                BoardTargets(tbKnights = edges)
            }
        }
        if (state.phase == CatanPhase.TB_WAGON_MOVE) {
            return BoardTargets(
                vertices = legal.filterIsInstance<MoveWagon>().map { it.toVertex }.toSet(),
                edges = legal.filterIsInstance<DriveOffBarbarian>().map { it.edge }.toSet(),
            )
        }

        val barbSevens = legal.filterIsInstance<MoveBarbarianSeven>()
        if (barbSevens.isNotEmpty()) {
            return if (movingBarbarian == null) {
                BoardTargets(barbarianEdges = barbSevens.map { it.fromEdge }.toSet())
            } else {
                BoardTargets(edges = barbSevens.filter { it.fromEdge == movingBarbarian }.map { it.toEdge }.toSet())
            }
        }

        val robber = legal.filterIsInstance<MoveRobber>()
        val pirate = legal.filterIsInstance<MovePirate>()
        if (robber.isNotEmpty() || pirate.isNotEmpty()) {
            return BoardTargets(
                hexes = (robber.map { it.hex } + pirate.map { it.hex }).mapNotNull { state.topo.hexIndex[it] }.toSet(),
            )
        }

        // Cities & Knights: answers to a queued chore are taps on the board.
        val chore = choreVertices(legal)
        if (chore.isNotEmpty()) return BoardTargets(vertices = chore)

        val roads = legal.filterIsInstance<BuildRoad>().map { it.edge }.toSet()
        val bridges = legal.filterIsInstance<BuildBridge>().map { it.edge }.toSet()
        val ships = legal.filterIsInstance<BuildShip>().map { it.edge }.toSet()
        if (state.phase == CatanPhase.FREE_ROADS) return BoardTargets(edges = roads + ships)

        if (movingShip != null) {
            return BoardTargets(
                edges = legal.filterIsInstance<MoveShip>().filter { it.from == movingShip }.map { it.to }.toSet(),
            )
        }

        if (armed != null) return armedTargets(armed)

        if (movingKnight != null) {
            return BoardTargets(
                vertices = legal.filterIsInstance<MoveKnight>().filter { it.from == movingKnight }.map { it.to }.toSet(),
            )
        }

        return when (building) {
            BuildKind.ROAD -> BoardTargets(edges = roads)
            BuildKind.BRIDGE -> BoardTargets(edges = bridges)
            BuildKind.SHIP -> BoardTargets(edges = ships)
            BuildKind.RAID -> BoardTargets(
                hexes = legal.filterIsInstance<RaidFortress>().mapNotNull { state.topo.hexIndex[it.hex] }.toSet(),
            )
            BuildKind.DIG -> BoardTargets(
                hexes = legal.filterIsInstance<DigCanal>().mapNotNull { state.topo.hexIndex[it.hex] }.toSet(),
            )
            BuildKind.WONDER -> BoardTargets()
            BuildKind.SETTLEMENT ->
                BoardTargets(vertices = legal.filterIsInstance<BuildSettlement>().map { it.vertex }.toSet())

            BuildKind.CITY ->
                BoardTargets(vertices = legal.filterIsInstance<BuildCity>().map { it.vertex }.toSet())

            BuildKind.WALL ->
                BoardTargets(vertices = legal.filterIsInstance<BuildWall>().map { it.vertex }.toSet())

            BuildKind.KNIGHT ->
                BoardTargets(vertices = legal.filterIsInstance<HireKnight>().map { it.vertex }.toSet())

            null -> {
                val ready = knightsWithActions(legal)
                val mine = if (localSeat != null && legal.isNotEmpty()) {
                    state.ck?.knights?.filter { it.owner == localSeat }?.map { it.vertex }?.toSet().orEmpty()
                } else {
                    emptySet()
                }
                BoardTargets(
                    knights = ready,
                    idleKnights = mine - ready,
                    ships = legal.filterIsInstance<MoveShip>().map { it.from }.toSet(),
                )
            }
        }
    }

    /** The crossings a queued chore is asking the player to tap, from the legal list. */
    private fun choreVertices(legal: List<CatanMove>): Set<Int> = buildSet {
        legal.forEach { move ->
            when (move) {
                is PillageCity -> add(move.vertex)
                is PlaceMetropolis -> add(move.vertex)
                is RelocateKnight -> add(move.to)
                is RemoveKnight -> add(move.vertex)
                is PlaceKnight -> add(move.vertex)
                else -> Unit
            }
        }
        // A Smith's promotions are knights to tap, while the chore is open.
        if (legal.any { it is EndSmith }) {
            legal.filterIsInstance<PromoteKnight>().forEach { add(it.vertex) }
        }
    }

    private fun choreMove(legal: List<CatanMove>, vertex: Int): CatanMove? = legal.firstOrNull { move ->
        when (move) {
            is PillageCity -> move.vertex == vertex
            is PlaceMetropolis -> move.vertex == vertex
            is RelocateKnight -> move.to == vertex
            is RemoveKnight -> move.vertex == vertex
            is PlaceKnight -> move.vertex == vertex
            is PromoteKnight -> legal.any { it is EndSmith } && move.vertex == vertex
            else -> false
        }
    }

    // --- Cities & Knights: knights ---------------------------------------------

    /** Crossings of the player's knights that have an action available. */
    fun knightsWithActions(legal: List<CatanMove>): Set<Int> = buildSet {
        legal.forEach { move ->
            when (move) {
                is ActivateKnight -> add(move.vertex)
                is MoveKnight -> add(move.from)
                is ChaseRobber -> add(move.vertex)
                is PromoteKnight -> if (legal.none { it is EndSmith }) add(move.vertex)
                else -> Unit
            }
        }
    }

    /** What the knight on [vertex] can do right now, in the order its menu lists them. */
    fun knightActions(legal: List<CatanMove>, vertex: Int): List<CatanMove> =
        legal.filter { move ->
            when (move) {
                is ActivateKnight -> move.vertex == vertex
                is PromoteKnight -> move.vertex == vertex && legal.none { it is EndSmith }
                is ChaseRobber -> move.vertex == vertex
                else -> false
            }
        } + listOfNotNull(legal.firstOrNull { it is MoveKnight && it.from == vertex })

    fun canEndSmith(legal: List<CatanMove>): Boolean = legal.any { it is EndSmith }

    // --- Cities & Knights: progress cards --------------------------------------

    /** [seat]'s progress cards, each with the plays the engine currently allows. */
    fun progressHand(state: CatanState, seat: Int, legal: List<CatanMove>): List<ProgressInHand> =
        state.ck?.progressHands?.getOrNull(seat).orEmpty().map { card ->
            ProgressInHand(card, legal.filterIsInstance<PlayProgress>().filter { it.card == card.id })
        }.sortedWith(compareBy({ it.card.kind.track.ordinal }, { it.card.kind.ordinal }, { it.card.id }))

    /** The cards that are played by tapping the board, not by choosing in a dialog. */
    val BOARD_CARDS: Set<ProgressType> = setOf(
        ProgressType.ENGINEER, ProgressType.MEDICINE, ProgressType.MERCHANT,
        ProgressType.DIPLOMAT, ProgressType.INTRIGUE, ProgressType.INVENTOR,
    )

    private fun armedTargets(armed: ArmedCard): BoardTargets = when (armed.kind) {
        ProgressType.ENGINEER, ProgressType.MEDICINE, ProgressType.INTRIGUE ->
            BoardTargets(vertices = armed.plays.mapNotNull { it.vertex }.toSet())

        ProgressType.DIPLOMAT -> BoardTargets(edges = armed.plays.mapNotNull { it.edge }.toSet())

        ProgressType.MERCHANT -> BoardTargets(hexes = armed.plays.mapNotNull { it.hexA }.toSet())

        ProgressType.INVENTOR -> {
            val first = armed.firstHex
            val all = armed.plays.flatMap { listOfNotNull(it.hexA, it.hexB) }.toSet()
            if (first == null) {
                BoardTargets(hexes = all)
            } else {
                BoardTargets(
                    hexes = armed.plays
                        .filter { it.hexA == first || it.hexB == first }
                        .flatMap { listOfNotNull(it.hexA, it.hexB) }
                        .filter { it != first }
                        .toSet(),
                )
            }
        }

        else -> BoardTargets()
    }

    /** The improvement tracks the player can buy a level of right now. */
    fun improvable(legal: List<CatanMove>): Set<Track> =
        legal.filterIsInstance<BuyImprovement>().map { it.track }.toSet()

    // --- Cities & Knights: goods ----------------------------------------------

    /** The gold pick that names exactly [selection], if the engine allows it. */
    fun goldMove(legal: List<CatanMove>, selection: List<Resource>): PickGold? {
        val want = selection.groupingBy { it }.eachCount()
        return legal.filterIsInstance<PickGold>().firstOrNull { it.cards.groupingBy { c -> c }.eachCount() == want }
    }

    /** How many cards the gold pick on offer must name. */
    fun goldCount(legal: List<CatanMove>): Int = legal.filterIsInstance<PickGold>().firstOrNull()?.cards?.size ?: 0

    /** Bank trades on offer in Cities & Knights: what can be given, and for what. */
    fun goodsBankTrades(legal: List<CatanMove>): Map<Good, List<Good>> =
        legal.filterIsInstance<GoodsBankTrade>()
            .groupBy({ it.give }, { it.get })
            .mapValues { (_, gets) -> gets.sortedBy { it.ordinal } }
            .entries.sortedBy { it.key.ordinal }.associate { it.key to it.value }

    fun goodsOfferAllowed(
        state: CatanState,
        seat: Int,
        to: Int?,
        give: List<Good>,
        get: List<Good>,
    ): Boolean = give.isNotEmpty() && get.isNotEmpty() &&
        CatanRules.isLegalMove(state, seat, OfferGoods(to, give, get))

    /** Whether [seat] may answer the goods offer on the table with [give] for [get]. */
    fun goodsCounterAllowed(state: CatanState, seat: Int, give: List<Good>, get: List<Good>): Boolean =
        give.isNotEmpty() && get.isNotEmpty() &&
            CatanRules.isLegalMove(state, seat, CounterGoods(give, get))

    /** The goods counter-offers the offerer may take right now, in the order they came in. */
    fun goodsCounterChoices(state: CatanState, legal: List<CatanMove>): List<GoodsCounter> {
        val takeable = legal.filterIsInstance<AcceptCounter>().map { it.seat }.toSet()
        return state.ck?.goodsOffer?.counters.orEmpty().filter { it.by in takeable }
    }

    /** The chore at the front of the queue, if the table is waiting on one. */
    fun chore(state: CatanState): Chore? =
        if (state.phase == CatanPhase.CHORE) state.ck?.chores?.firstOrNull() else null

    fun onVertexTap(
        vertex: Int,
        legal: List<CatanMove>,
        building: BuildKind?,
        setupVertex: Int?,
        movingKnight: Int? = null,
        armed: ArmedCard? = null,
        /** The local player's knights, which can be tapped for their menu even with nothing to do. */
        ownKnights: Set<Int> = emptySet(),
    ): TapOutcome {
        val setup = legal.filterIsInstance<SetupPlace>()
        if (setup.isNotEmpty()) {
            // Re-picking is allowed until the road is chosen, so a misplaced
            // tap does not commit the settlement.
            return if (setup.any { it.vertex == vertex }) {
                TapOutcome.PickSetupVertex(vertex)
            } else {
                TapOutcome.Ignored
            }
        }
        val neutralSettles = legal.filterIsInstance<PlaceNeutralSettlement>()
        if (neutralSettles.isNotEmpty()) {
            return if (neutralSettles.any { it.vertex == vertex }) {
                TapOutcome.PickSetupVertex(vertex)
            } else {
                TapOutcome.Ignored
            }
        }
        legal.filterIsInstance<MoveWagon>().firstOrNull { it.toVertex == vertex }?.let {
            return TapOutcome.Submit(it)
        }
        choreMove(legal, vertex)?.let { return TapOutcome.Submit(it) }

        if (armed != null) {
            val play = armed.plays.firstOrNull { it.vertex == vertex } ?: return TapOutcome.Ignored
            return if (play in legal) TapOutcome.Submit(play) else TapOutcome.Ignored
        }
        if (movingKnight != null) {
            val move = MoveKnight(movingKnight, vertex)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }

        val move: CatanMove = when (building) {
            BuildKind.SETTLEMENT -> BuildSettlement(vertex)
            BuildKind.CITY -> BuildCity(vertex)
            BuildKind.WALL -> BuildWall(vertex)
            BuildKind.KNIGHT -> HireKnight(vertex)
            else -> return if (building == null && (vertex in knightsWithActions(legal) || vertex in ownKnights)) {
                TapOutcome.PickKnight(vertex)
            } else {
                TapOutcome.Ignored
            }
        }
        return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
    }

    fun onEdgeTap(
        edge: Int,
        legal: List<CatanMove>,
        building: BuildKind?,
        setupVertex: Int?,
        armed: ArmedCard? = null,
        /** Seafarers: the ship picked up and waiting for a destination. */
        movingShip: Int? = null,
        /** Barbarian Attack: T&B knight id picked up for movement. */
        movingTbKnight: Int? = null,
        /** Flagship T&B: barbarian edge picked up on a 7. */
        movingBarbarian: Int? = null,
        state: CatanState? = null,
    ): TapOutcome {
        if (legal.any { it is SetupPlace }) {
            if (setupVertex == null) return TapOutcome.Ignored
            val move = SetupPlace(setupVertex, edge)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }
        if (legal.any { it is PlaceNeutralSettlement }) {
            if (setupVertex == null) return TapOutcome.Ignored
            val move = PlaceNeutralSettlement(setupVertex, edge)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }
        legal.filterIsInstance<PlaceNeutralRoad>().firstOrNull { it.edge == edge }?.let {
            return TapOutcome.Submit(it)
        }
        legal.filterIsInstance<PlaceCamel>().firstOrNull { it.edge == edge }?.let {
            return TapOutcome.Submit(it)
        }
        legal.filterIsInstance<DriveOffBarbarian>().firstOrNull { it.edge == edge }?.let {
            return TapOutcome.Submit(it)
        }
        val barbSevens = legal.filterIsInstance<MoveBarbarianSeven>()
        if (barbSevens.isNotEmpty()) {
            if (movingBarbarian == null) {
                return if (barbSevens.any { it.fromEdge == edge }) TapOutcome.PickBarbarianEdge(edge) else TapOutcome.Ignored
            }
            val matches = barbSevens.filter { it.fromEdge == movingBarbarian && it.toEdge == edge }
            return when {
                matches.isEmpty() -> TapOutcome.Ignored
                matches.size == 1 -> TapOutcome.Submit(matches.first())
                else -> TapOutcome.PickBarbarianVictim(movingBarbarian, edge, matches.mapNotNull { it.victim })
            }
        }
        val knightMoves = legal.filterIsInstance<MoveTbKnight>()
        if (knightMoves.isNotEmpty()) {
            if (movingTbKnight != null) {
                // Prefer non-grain move if available, else grain move.
                val move = knightMoves.firstOrNull { it.knightId == movingTbKnight && it.toEdge == edge && !it.useGrain }
                    ?: knightMoves.firstOrNull { it.knightId == movingTbKnight && it.toEdge == edge }
                return if (move != null) TapOutcome.Submit(move) else TapOutcome.Ignored
            }
            val knight = state?.tb?.tbKnights?.firstOrNull { k -> k.edge == edge && knightMoves.any { it.knightId == k.id } }
            if (knight != null) return TapOutcome.PickTbKnight(knight.id, edge)
        }
        if (armed != null) {
            val play = armed.plays.firstOrNull { it.edge == edge } ?: return TapOutcome.Ignored
            return if (play in legal) TapOutcome.Submit(play) else TapOutcome.Ignored
        }
        if (movingShip != null) {
            val move = MoveShip(movingShip, edge)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }
        if (building == BuildKind.BRIDGE) {
            val move = BuildBridge(edge)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }
        // Free roads (and free ships) need no build mode; a paid one does.
        val free = legal.any { it is EndFreeRoads }
        if (building == BuildKind.SHIP || (free && BuildShip(edge) in legal)) {
            val move = BuildShip(edge)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }
        if (building == null && !free) {
            // Nothing armed: tapping one of your own ships that can sail picks it up.
            return if (legal.any { it is MoveShip && it.from == edge }) TapOutcome.PickShip(edge) else TapOutcome.Ignored
        }
        val canBuild = building == BuildKind.ROAD || free
        if (!canBuild) return TapOutcome.Ignored
        val move = BuildRoad(edge)
        return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
    }

    fun onHexTap(
        hex: Int,
        legal: List<CatanMove>,
        armed: ArmedCard? = null,
        /** The board the hex index belongs to (the standard island unless the game is Seafarers). */
        topo: Topology = CatanBoard.base,
    ): TapOutcome {
        if (armed != null) return onArmedHexTap(hex, legal, armed)
        val coord = topo.HEXES.getOrNull(hex) ?: return TapOutcome.Ignored
        val moves = legal.filterIsInstance<MoveRobber>().filter { it.hex == coord }
        val pirates = legal.filterIsInstance<MovePirate>().filter { it.hex == coord }
        legal.firstOrNull { (it is RaidFortress && it.hex == coord) || (it is DigCanal && it.hex == coord) }?.let { return TapOutcome.Submit(it) }
        return when {
            moves.isNotEmpty() -> if (moves.size == 1) {
                TapOutcome.Submit(moves.first())
            } else {
                TapOutcome.PickRobberVictim(coord, moves.mapNotNull { it.victim })
            }

            pirates.isNotEmpty() -> if (pirates.size == 1) {
                TapOutcome.Submit(pirates.first())
            } else {
                TapOutcome.PickRobberVictim(coord, pirates.mapNotNull { it.victim }, pirate = true)
            }

            else -> TapOutcome.Ignored
        }
    }

    private fun onArmedHexTap(hex: Int, legal: List<CatanMove>, armed: ArmedCard): TapOutcome {
        if (armed.kind == ProgressType.INVENTOR) {
            val first = armed.firstHex ?: return if (hex in armedTargets(armed).hexes) {
                TapOutcome.PickFirstHex(hex)
            } else {
                TapOutcome.Ignored
            }
            val play = armed.plays.firstOrNull {
                (it.hexA == first && it.hexB == hex) || (it.hexA == hex && it.hexB == first)
            } ?: return TapOutcome.Ignored
            return if (play in legal) TapOutcome.Submit(play) else TapOutcome.Ignored
        }
        val play = armed.plays.firstOrNull { it.hexA == hex } ?: return TapOutcome.Ignored
        return if (play in legal) TapOutcome.Submit(play) else TapOutcome.Ignored
    }

    // --- Action bar ------------------------------------------------------------

    fun canRoll(legal: List<CatanMove>): Boolean = legal.any { it is RollDice }

    /**
     * The hexes that paid out for this turn's roll, so the board can light them.
     * Empty until the turn's roll has happened (the dice left over from the last
     * turn are not this turn's), on a seven, and for the hex the robber sits on.
     */
    fun rolledHexes(state: CatanState): Set<Int> {
        if (state.lastDice.size != 2) return emptySet()
        if (state.phase == CatanPhase.AWAIT_ROLL || state.phase == CatanPhase.SETUP_FIRST ||
            state.phase == CatanPhase.SETUP_SECOND
        ) {
            return emptySet()
        }
        val total = state.lastDice.sum()
        if (total == 7) return emptySet()
        val conquered = state.tb?.conqueredHexes ?: emptySet()
        return (0 until state.topo.HEX_COUNT)
            .filter {
                (state.numbers[it] == total || (state.numbers[it] == org.prolibertate.games.game.catan.CatanTbBoard.TOKEN_2_12 && (total == 2 || total == 12))) &&
                    it != state.robber && it !in conquered
            }
            .toSet()
    }

    fun canEndTurn(legal: List<CatanMove>): Boolean = legal.any { it is EndTurn }

    fun canEndFreeRoads(legal: List<CatanMove>): Boolean = legal.any { it is EndFreeRoads }

    fun canEndTbKnights(legal: List<CatanMove>): Boolean = legal.any { it is EndTbKnightPhase }

    fun canEndWagon(legal: List<CatanMove>): Boolean = legal.any { it is EndWagonPhase }

    fun canBoostWagon(legal: List<CatanMove>): Boolean = legal.any { it is BoostWagonWithGrain }

    fun hasTbDialogActions(legal: List<CatanMove>): Boolean = legal.any {
        it is SpendFish || it is PassOldBoot || it is TradeGoldForResource ||
            it is UseTradeTokenForcedTrade || it is UseTradeTokenRobber ||
            it is DiscardKnightForTokens || it is UpgradeBaggageTrain || it is PlayTbDevCard
    }

    fun tbDevHand(state: CatanState, seat: Int, legal: List<CatanMove>): List<Pair<TbDevCard, List<PlayTbDevCard>>> =
        state.tb?.tbDevHands?.getOrNull(seat).orEmpty().map { card ->
            card to legal.filterIsInstance<PlayTbDevCard>().filter { it.cardId == card.id }
        }

    fun canBuyDevCard(legal: List<CatanMove>): Boolean = legal.any { it is BuyDevCard }

    fun canBuild(legal: List<CatanMove>): Set<BuildKind> = buildSet {
        if (legal.any { it is BuildRoad }) add(BuildKind.ROAD)
        if (legal.any { it is BuildBridge }) add(BuildKind.BRIDGE)
        if (legal.any { it is BuildShip }) add(BuildKind.SHIP)
        if (legal.any { it is BuildSettlement }) add(BuildKind.SETTLEMENT)
        if (legal.any { it is BuildCity }) add(BuildKind.CITY)
        if (legal.any { it is RaidFortress }) add(BuildKind.RAID)
        if (legal.any { it is DigCanal }) add(BuildKind.DIG)
        if (legal.any { it is BuildWonder }) add(BuildKind.WONDER)
        if (legal.any { it is BuildWall }) add(BuildKind.WALL)
        if (legal.any { it is HireKnight }) add(BuildKind.KNIGHT)
    }

    fun tradeResponses(legal: List<CatanMove>): Pair<Boolean, Boolean> =
        legal.any { it is AcceptTrade } to legal.any { it is DeclineTrade }

    // --- Development cards -----------------------------------------------------

    /** [seat]'s development cards, each with the plays the engine currently allows. */
    fun devHand(state: CatanState, seat: Int, legal: List<CatanMove>): List<DevCardInHand> =
        state.devHands.getOrNull(seat).orEmpty().map { card ->
            DevCardInHand(card, legal.filter { playOf(it) == card.id })
        }.sortedWith(compareBy({ it.card.type.ordinal }, { it.card.id }))

    private fun playOf(move: CatanMove): Int? = when (move) {
        is PlayKnight -> move.card
        is PlayRoadBuilding -> move.card
        is PlayMonopoly -> move.card
        is PlayYearOfPlenty -> move.card
        else -> null
    }

    /** The Monopoly moves for one card, by the resource each would name. */
    fun monopolyChoices(plays: List<CatanMove>): Map<Resource, PlayMonopoly> =
        plays.filterIsInstance<PlayMonopoly>().associateBy { it.resource }

    /** The Year of Plenty move that takes exactly [take], if the engine allows it. */
    fun plentyMove(plays: List<CatanMove>, take: List<Resource>): PlayYearOfPlenty? {
        val want = take.groupingBy { it }.eachCount()
        return plays.filterIsInstance<PlayYearOfPlenty>().firstOrNull {
            it.take.groupingBy { r -> r }.eachCount() == want
        }
    }

    /**
     * Resources a Year of Plenty can still be asked for, given what is already
     * [picked]: those that complete some take the engine allows. Empty once the
     * two cards are chosen.
     */
    fun plentyAvailable(plays: List<CatanMove>, picked: List<Resource>): Set<Resource> {
        val chosen = picked.groupingBy { it }.eachCount()
        val available = mutableSetOf<Resource>()
        for (play in plays.filterIsInstance<PlayYearOfPlenty>()) {
            if (!chosen.all { (resource, n) -> play.take.count { it == resource } >= n }) continue
            val remaining = play.take.toMutableList()
            picked.forEach { remaining.remove(it) }
            available += remaining
        }
        return available
    }

    // --- Discarding -----------------------------------------------------------

    /** How many cards a player holding [held] must discard on a seven. */
    fun discardQuota(held: Int): Int = held / 2

    /** The discard move that gives up exactly [selection], if the engine allows it. */
    fun discardMove(legal: List<CatanMove>, selection: List<Resource>): Discard? {
        val want = selection.groupingBy { it }.eachCount()
        return legal.filterIsInstance<Discard>().firstOrNull {
            it.cards.groupingBy { r -> r }.eachCount() == want
        }
    }

    // --- Trading ---------------------------------------------------------------

    /** Bank trades on offer: what can be given, and for what. */
    fun bankTrades(legal: List<CatanMove>): Map<Resource, List<Resource>> =
        legal.filterIsInstance<MaritimeTrade>()
            .groupBy({ it.give }, { it.get })
            .mapValues { (_, gets) -> gets.sortedBy { it.ordinal } }
            .entries.sortedBy { it.key.ordinal }.associate { it.key to it.value }

    /** What it costs [seat] to give one [resource] to the bank: 4, 3 or 2 cards. */
    fun bankRatio(state: CatanState, seat: Int, resource: Resource): Int =
        CatanRules.bestPortRatio(state, seat, resource)

    /**
     * Whether [seat] can offer [give] for [get] to [to] right now. Uses the
     * engine's own structural check, since offers are not in the enumerated
     * move list.
     */
    fun offerAllowed(
        state: CatanState,
        seat: Int,
        to: Int?,
        give: List<Resource>,
        get: List<Resource>,
    ): Boolean = give.isNotEmpty() && get.isNotEmpty() &&
        CatanRules.isLegalMove(state, seat, OfferTrade(to, give, get))

    /** Whether [seat] may answer the offer on the table with [give] for [get]. */
    fun counterAllowed(state: CatanState, seat: Int, give: List<Resource>, get: List<Resource>): Boolean =
        give.isNotEmpty() && get.isNotEmpty() &&
            CatanRules.isLegalMove(state, seat, CounterTrade(give, get))

    /** The counter-offers the offerer may take right now, in the order they came in. */
    fun counterChoices(state: CatanState, legal: List<CatanMove>): List<TradeCounter> {
        val takeable = legal.filterIsInstance<AcceptCounter>().map { it.seat }.toSet()
        return state.pendingTrade?.counters.orEmpty().filter { it.by in takeable }
    }
}
