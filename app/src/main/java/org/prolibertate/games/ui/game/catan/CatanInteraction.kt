package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.catan.AcceptCounter
import org.prolibertate.games.game.catan.AcceptTrade
import org.prolibertate.games.game.catan.BuildCity
import org.prolibertate.games.game.catan.BuildRoad
import org.prolibertate.games.game.catan.BuildSettlement
import org.prolibertate.games.game.catan.BuyDevCard
import org.prolibertate.games.game.catan.CatanBoard
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.CounterTrade
import org.prolibertate.games.game.catan.DeclineTrade
import org.prolibertate.games.game.catan.DevCard
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.Discard
import org.prolibertate.games.game.catan.EndFreeRoads
import org.prolibertate.games.game.catan.EndTurn
import org.prolibertate.games.game.catan.HexCoord
import org.prolibertate.games.game.catan.MaritimeTrade
import org.prolibertate.games.game.catan.MoveRobber
import org.prolibertate.games.game.catan.OfferTrade
import org.prolibertate.games.game.catan.TradeCounter
import org.prolibertate.games.game.catan.PlayKnight
import org.prolibertate.games.game.catan.PlayMonopoly
import org.prolibertate.games.game.catan.PlayRoadBuilding
import org.prolibertate.games.game.catan.PlayYearOfPlenty
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.RollDice
import org.prolibertate.games.game.catan.SetupPlace

/** What a player can ask to build by tapping the board. */
enum class BuildKind { ROAD, SETTLEMENT, CITY }

/** The parts of the board the player may tap right now. Everything else is inert. */
data class BoardTargets(
    val vertices: Set<Int> = emptySet(),
    val edges: Set<Int> = emptySet(),
    val hexes: Set<Int> = emptySet(),
) {
    val isEmpty: Boolean get() = vertices.isEmpty() && edges.isEmpty() && hexes.isEmpty()
}

/** What a tap on the board amounts to. */
sealed interface TapOutcome {
    /** Nothing: the tap landed somewhere that is not a legal target. */
    data object Ignored : TapOutcome

    /** Send this move to the table. */
    data class Submit(val move: CatanMove) : TapOutcome

    /** Setup: remember this settlement; the road that goes with it is tapped next. */
    data class PickSetupVertex(val vertex: Int) : TapOutcome

    /** The robber's hex has more than one possible victim: ask which. */
    data class PickRobberVictim(val hex: HexCoord, val victims: List<Int>) : TapOutcome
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

    // --- Board ---------------------------------------------------------------

    fun targets(
        state: CatanState,
        legal: List<CatanMove>,
        building: BuildKind?,
        setupVertex: Int?,
    ): BoardTargets {
        val setup = legal.filterIsInstance<SetupPlace>()
        if (setup.isNotEmpty()) {
            return if (setupVertex == null) {
                BoardTargets(vertices = setup.map { it.vertex }.toSet())
            } else {
                BoardTargets(edges = setup.filter { it.vertex == setupVertex }.map { it.edge }.toSet())
            }
        }

        val robber = legal.filterIsInstance<MoveRobber>()
        if (robber.isNotEmpty()) {
            return BoardTargets(hexes = robber.mapNotNull { CatanBoard.hexIndex[it.hex] }.toSet())
        }

        val roads = legal.filterIsInstance<BuildRoad>().map { it.edge }.toSet()
        if (state.phase == CatanPhase.FREE_ROADS) return BoardTargets(edges = roads)

        return when (building) {
            BuildKind.ROAD -> BoardTargets(edges = roads)
            BuildKind.SETTLEMENT ->
                BoardTargets(vertices = legal.filterIsInstance<BuildSettlement>().map { it.vertex }.toSet())

            BuildKind.CITY ->
                BoardTargets(vertices = legal.filterIsInstance<BuildCity>().map { it.vertex }.toSet())

            null -> BoardTargets()
        }
    }

    fun onVertexTap(
        vertex: Int,
        legal: List<CatanMove>,
        building: BuildKind?,
        setupVertex: Int?,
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
        val move: CatanMove = when (building) {
            BuildKind.SETTLEMENT -> BuildSettlement(vertex)
            BuildKind.CITY -> BuildCity(vertex)
            else -> return TapOutcome.Ignored
        }
        return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
    }

    fun onEdgeTap(
        edge: Int,
        legal: List<CatanMove>,
        building: BuildKind?,
        setupVertex: Int?,
    ): TapOutcome {
        if (legal.any { it is SetupPlace }) {
            if (setupVertex == null) return TapOutcome.Ignored
            val move = SetupPlace(setupVertex, edge)
            return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
        }
        // Free roads need no build mode; a paid road does.
        val canBuild = building == BuildKind.ROAD || legal.any { it is EndFreeRoads }
        if (!canBuild) return TapOutcome.Ignored
        val move = BuildRoad(edge)
        return if (move in legal) TapOutcome.Submit(move) else TapOutcome.Ignored
    }

    fun onHexTap(hex: Int, legal: List<CatanMove>): TapOutcome {
        val coord = CatanBoard.HEXES.getOrNull(hex) ?: return TapOutcome.Ignored
        val moves = legal.filterIsInstance<MoveRobber>().filter { it.hex == coord }
        return when {
            moves.isEmpty() -> TapOutcome.Ignored
            moves.size == 1 -> TapOutcome.Submit(moves.first())
            else -> TapOutcome.PickRobberVictim(coord, moves.mapNotNull { it.victim })
        }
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
        return (0 until CatanBoard.HEX_COUNT)
            .filter { state.numbers[it] == total && it != state.robber }
            .toSet()
    }

    fun canEndTurn(legal: List<CatanMove>): Boolean = legal.any { it is EndTurn }

    fun canEndFreeRoads(legal: List<CatanMove>): Boolean = legal.any { it is EndFreeRoads }

    fun canBuyDevCard(legal: List<CatanMove>): Boolean = legal.any { it is BuyDevCard }

    fun canBuild(legal: List<CatanMove>): Set<BuildKind> = buildSet {
        if (legal.any { it is BuildRoad }) add(BuildKind.ROAD)
        if (legal.any { it is BuildSettlement }) add(BuildKind.SETTLEMENT)
        if (legal.any { it is BuildCity }) add(BuildKind.CITY)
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
            .toSortedMap(compareBy<Resource> { it.ordinal })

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
