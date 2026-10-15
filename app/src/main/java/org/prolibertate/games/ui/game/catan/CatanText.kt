package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.Port
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.Terrain

/**
 * Who is who at the table, for wording. [names] may be empty or short — a
 * client device does not always know everyone's name — and the rest fall back
 * to "Seat N".
 */
class CatanSeats(val me: Int, private val names: List<String> = emptyList()) {
    fun label(seat: Int): String = when {
        seat == me -> "You"
        else -> names.getOrNull(seat)?.takeIf { it.isNotBlank() } ?: "Seat ${seat + 1}"
    }

    /** For mid-sentence use: "you" rather than "You". */
    fun lower(seat: Int): String = if (seat == me) "you" else label(seat)
}

/**
 * Every word the Katan screen shows, in one place.
 *
 * **To change copy, or to localise, edit this file.** The composables never
 * build a sentence themselves; they ask for it here. Keeping the sentences as
 * plain functions of state also means they are unit-tested (`CatanTextTest`)
 * without a device.
 *
 * "Katan" is this app's name for the game (see `docs/RULES-catan.md`); the
 * resources are lumber, brick, wool, grain and ore.
 */
object CatanText {

    const val TITLE = "Katan"

    // --- Names ---------------------------------------------------------------

    fun resource(resource: Resource): String = when (resource) {
        Resource.LUMBER -> "Lumber"
        Resource.BRICK -> "Brick"
        Resource.WOOL -> "Wool"
        Resource.GRAIN -> "Grain"
        Resource.ORE -> "Ore"
    }

    fun terrain(terrain: Terrain): String = when (terrain) {
        Terrain.FOREST -> "Forest"
        Terrain.PASTURE -> "Pasture"
        Terrain.FIELDS -> "Fields"
        Terrain.HILLS -> "Hills"
        Terrain.MOUNTAINS -> "Mountains"
        Terrain.DESERT -> "Desert"
    }

    fun devCard(type: DevCardType): String = when (type) {
        DevCardType.KNIGHT -> "Knight"
        DevCardType.ROAD_BUILDING -> "Road building"
        DevCardType.MONOPOLY -> "Monopoly"
        DevCardType.YEAR_OF_PLENTY -> "Year of plenty"
        DevCardType.VICTORY_POINT -> "Victory point"
    }

    fun devCardHelp(type: DevCardType): String = when (type) {
        DevCardType.KNIGHT -> "Move the robber and steal a card. Three played knights take Largest Army."
        DevCardType.ROAD_BUILDING -> "Build two roads for free."
        DevCardType.MONOPOLY -> "Name a resource and take every card of it from the other players."
        DevCardType.YEAR_OF_PLENTY -> "Take any two resource cards from the bank."
        DevCardType.VICTORY_POINT -> "One victory point. Kept hidden until you win."
    }

    /** "3:1" for a generic harbour, "2:1" for a resource one. */
    fun portRatio(port: Port): String = "${port.ratio}:1"

    fun portName(port: Port): String =
        port.resource?.let { "${portRatio(port)} ${resource(it).lowercase()}" } ?: "3:1 any"

    // --- Costs ---------------------------------------------------------------

    fun cost(cost: Map<Resource, Int>): String =
        cost.entries.joinToString(" + ") { (r, n) -> "$n ${resource(r).lowercase()}" }

    val ROAD_COST: String get() = cost(CatanRules.ROAD_COST)
    val SETTLEMENT_COST: String get() = cost(CatanRules.SETTLEMENT_COST)
    val CITY_COST: String get() = cost(CatanRules.CITY_COST)
    val DEV_COST: String get() = cost(CatanRules.DEV_COST)

    // --- Buttons and headings --------------------------------------------------

    const val ROLL = "Roll dice"
    const val END_TURN = "End turn"
    const val ROAD = "Road"
    const val SETTLEMENT = "Settlement"
    const val CITY = "City"
    const val BUY_CARD = "Buy card"
    const val PLAY_CARD = "Play card"
    const val TRADE = "Trade"
    const val CANCEL = "Cancel"
    const val CONFIRM = "Confirm"
    const val STOP_ROADS = "Done with roads"
    const val BUILD = "Build"
    const val COUNTER = "Counter…"
    const val SEND_COUNTER = "Send counter"
    const val EVERYONE = "Everyone"
    const val NO_DEAL = "No deal"

    /**
     * The empty second line of a button that has no cost, so every button in the
     * action bar is the same height. A non-breaking space: blank, but a line.
     */
    const val NO_COST = "\u00A0"
    const val YOUR_HAND = "Your hand"
    const val CARDS = "cards"
    const val ACCEPT = "Accept"
    const val DECLINE = "Decline"
    const val TRADE_WITH_PLAYER = "Offer to a player"
    const val TRADE_WITH_BANK = "Trade with the bank"
    const val YOU_GIVE = "You give"
    const val YOU_GET = "You get"
    const val SEND_OFFER = "Send offer"
    const val NO_LOG = "Nothing has happened yet."
    const val END_GAME = "End game"
    const val LOOK_AT_BOARD = "Look at the board"
    const val LEAVE_GAME = "Leave the game"

    // --- The prompt line ------------------------------------------------------

    /**
     * The one line that tells the player what is going on and what to do.
     *
     * [setupVertexChosen] is the setup settlement already picked and waiting
     * for its road; [building] is the build mode the player has entered, if any.
     */
    fun prompt(
        state: CatanState,
        seats: CatanSeats,
        setupVertexChosen: Boolean,
        building: BuildKind?,
    ): String {
        val me = seats.me
        val onClock = CatanRules.currentSeat(state)
        val mine = onClock == me
        val turn = seats.label(state.turn)

        return when (state.phase) {
            CatanPhase.GAME_OVER -> {
                val winner = state.winner
                if (winner == null) "The game is over." else "${seats.label(winner)} won the game."
            }

            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND -> when {
                !mine -> "${seats.label(onClock ?: state.turn)} is placing a settlement and a road…"
                setupVertexChosen -> "Now tap the road to place beside that settlement."
                state.phase == CatanPhase.SETUP_SECOND ->
                    "Place your second settlement. It earns resources from the hexes around it."

                else -> "Place a settlement, then a road."
            }

            CatanPhase.AWAIT_ROLL ->
                if (mine) "Your turn. Roll the dice." else "$turn is rolling…"

            CatanPhase.DISCARDING -> {
                val discarder = state.discardSeat
                when {
                    discarder == me -> "A seven! You hold ${state.resourceCount(me)} cards; " +
                        "discard ${state.resourceCount(me) / 2}."

                    discarder != null -> "A seven! ${seats.label(discarder)} must discard half."
                    else -> "A seven! Discarding…"
                }
            }

            CatanPhase.ROBBER ->
                if (mine) "Move the robber. Tap a hex." else "$turn is moving the robber…"

            CatanPhase.PLAYING -> when {
                !mine -> "$turn is playing…"
                building == BuildKind.ROAD -> "Tap an edge to build a road."
                building == BuildKind.SETTLEMENT -> "Tap an empty crossing to build a settlement."
                building == BuildKind.CITY -> "Tap one of your settlements to upgrade it."
                else -> "Your turn. Build, trade, or end the turn."
            }

            CatanPhase.FREE_ROADS ->
                if (mine) {
                    "Road building: place ${state.pendingFreeRoads} more " +
                        if (state.pendingFreeRoads == 1) "road." else "roads."
                } else {
                    "$turn is placing free roads…"
                }

            CatanPhase.TRADE_PENDING -> {
                val offer = state.pendingTrade
                when {
                    offer == null -> "Waiting for a reply…"
                    offer.asking == me -> if (offer.to == null) {
                        "${seats.label(offer.by)} offers the table a trade. Accept, decline or counter."
                    } else {
                        "${seats.label(offer.by)} offers you a trade. Accept, decline or counter."
                    }

                    offer.by == me -> "Waiting for ${seats.label(offer.asking)} to answer your offer…"
                    else -> "${seats.label(offer.by)}'s offer is with ${seats.label(offer.asking)}."
                }
            }

            CatanPhase.TRADE_COUNTERS ->
                if (mine) {
                    "Nobody accepted, but there are counter-offers. Take one or turn them down."
                } else {
                    "$turn is weighing counter-offers…"
                }
        }
    }

    /** "3 Lumber + 1 Brick" for a flat list of cards. */
    fun cards(cards: List<Resource>): String =
        cards.groupingBy { it }.eachCount().entries
            .sortedBy { it.key.ordinal }
            .joinToString(" + ") { (r, n) -> "$n ${resource(r)}" }
            .ifEmpty { "nothing" }

    fun tradeSummary(by: String, to: String, give: List<Resource>, get: List<Resource>): String =
        "$by offers ${cards(give)} to $to for ${cards(get)}"

    /** One counter-offer as the offerer sees it: what that seat gives and wants. */
    fun counterSummary(by: String, give: List<Resource>, get: List<Resource>): String =
        "$by gives ${cards(give)} for your ${cards(get)}"

    fun winnerHeadline(state: CatanState, seats: CatanSeats): String {
        val winner = state.winner ?: return "Game over"
        return if (winner == seats.me) "You won!" else "${seats.label(winner)} won"
    }
}
