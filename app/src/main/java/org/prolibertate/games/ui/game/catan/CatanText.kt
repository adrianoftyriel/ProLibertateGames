package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.catan.AqueductChore
import org.prolibertate.games.game.catan.CatanCk
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.DiscardChore
import org.prolibertate.games.game.catan.DropProgressChore
import org.prolibertate.games.game.catan.EventFace
import org.prolibertate.games.game.catan.GiveChore
import org.prolibertate.games.game.catan.Good
import org.prolibertate.games.game.catan.MetropolisChore
import org.prolibertate.games.game.catan.PickDeckChore
import org.prolibertate.games.game.catan.PillageChore
import org.prolibertate.games.game.catan.PlaceKnightChore
import org.prolibertate.games.game.catan.Port
import org.prolibertate.games.game.catan.ProgressType
import org.prolibertate.games.game.catan.RelocateChore
import org.prolibertate.games.game.catan.RemoveKnightChore
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.SmithChore
import org.prolibertate.games.game.catan.SpyChore
import org.prolibertate.games.game.catan.Terrain
import org.prolibertate.games.game.catan.Track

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
        Terrain.SEA -> "Sea"
        Terrain.GOLD -> "Gold field"
        Terrain.FOG -> "Fog"
        Terrain.VILLAGE -> "Village"
        Terrain.FORTRESS -> "Pirate fortress"
        Terrain.LAKE -> "Lake"
        Terrain.SWAMP -> "Swamp"
        Terrain.OASIS -> "Oasis"
        Terrain.CASTLE -> "Castle"
        Terrain.GLASSWORKS -> "Glassworks"
        Terrain.QUARRY -> "Marble quarry"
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

    const val SEA_ROBBER = "Move the robber (tap a land hex) or the pirate (tap a sea hex)."
    const val SHIP = "Ship"
    const val SHIP_COST_TEXT = "1 lumber + 1 wool"
    const val RAID = "Raid"
    const val RAID_COST = "1 ore + 1 wool + 1 grain"
    const val DIG = "Dig"
    const val DIG_COST = "1 brick + 1 ore"
    const val WONDER = "Wonder"
    const val WONDER_COST = "next stage"
    const val GOLD_TITLE = "Gold field"
    const val GOLD_TAKE = "Take"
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

    // --- Trade board and HUD -----------------------------------------------------
    const val TAB_PLAYER = "Player"
    const val TAB_BANK = "Bank"
    const val YOU_RECEIVE_ROW = "You get"
    const val YOU_GIVE_ROW = "You give"
    const val TRADE_HINT_PLAYER = "Tap cards to build an offer. Tap a player to address it to them alone."
    const val TRADE_HINT_BANK = "Tap what you give, then what you want."
    const val TRADE_HINT_BANK_EMPTY = "You do not hold enough of any one resource to trade with the bank."
    const val TRADE_HINT_COUNTER = "Change the terms, then send them back."
    const val HIDE = "Hide"
    const val DENY = "Deny"
    const val CONFIRM_BUILD = "Place"
    const val CANCEL_BUILD = "Cancel"
    const val DRAG_HINT = "Drag a piece onto the board"
    const val LOG_BUTTON = "Log"
    const val CARDS_SHORT = "Cards"
    const val BUY_SHORT = "Buy"
    const val ROLL_SHORT = "Roll"
    const val END_SHORT = "End"
    const val DONE_SHORT = "Done"
    const val LOG_TITLE = "Table log"
    const val NO_LOG = "Nothing has happened yet."
    const val END_GAME = "End game"
    const val LOOK_AT_BOARD = "Look at the board"
    const val LEAVE_GAME = "Leave the game"

    // --- Traders & Barbarians ------------------------------------------------
    const val BRIDGE = "Bridge"
    const val BRIDGE_COST_TEXT = "1 lumber + 2 brick"
    const val TB_ACTIONS = "Special"
    const val TB_ACTIONS_SHORT = "T&B"
    const val DONE_KNIGHTS = "Resolve battles"
    const val DONE_WAGON = "End wagon"
    const val BOOST_WAGON = "+2 MP (1 grain)"
    const val RULES_BUTTON = "Rules"
    const val GUIDE_BUTTON = "Guide"
    const val DRAW_EVENT = "Draw event"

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
        /** Cities & Knights: a knight has been picked to move, and its destination is awaited. */
        movingKnight: Boolean = false,
        /** Cities & Knights: a progress card is waiting for a tap on the board. */
        armed: ProgressType? = null,
        /** Seafarers: a ship has been picked to sail, and its destination is awaited. */
        movingShip: Boolean = false,
    ): String {
        if (state.isCk) return ckPrompt(state, seats, setupVertexChosen, building, movingKnight, armed, movingShip)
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
                if (mine) {
                    when {
                        state.tb?.scenario == org.prolibertate.games.game.catan.TbScenario.TRADERS_AND_BARBARIANS ->
                            "A seven! Tap a barbarian on an edge, then tap an empty edge to move it."
                        state.isSea -> SEA_ROBBER
                        else -> "Move the robber. Tap a hex."
                    }
                } else {
                    "$turn is moving the robber…"
                }

            CatanPhase.GOLD ->
                if (mine) {
                    "Gold! Choose ${state.sea?.gold?.firstOrNull()?.count ?: 1} resource cards."
                } else {
                    "${seats.label(onClock ?: state.turn)} is choosing from the gold…"
                }

            CatanPhase.PLAYING -> when {
                !mine -> "$turn is playing…"
                movingShip -> "Tap the sea edge to sail the ship to."
                building == BuildKind.SHIP -> "Tap a sea edge beside your fleet or a harbour town to launch a ship."
                building == BuildKind.BRIDGE -> "Tap a river crossing to build a bridge (+3 gold)."
                building == BuildKind.RAID -> "Tap a pirate fortress your ship lies beside to raid it."
                building == BuildKind.DIG -> "Tap a canal tile beside one of your towns to dig a unit."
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

            CatanPhase.CHORE -> "Waiting for ${seats.label(onClock ?: state.turn)}…"

            CatanPhase.TB_CARAVAN_BID ->
                if (mine) "Caravan auction: bid wool or grain (or 0 to pass)." else "${seats.label(onClock ?: state.turn)} is bidding for the caravan…"

            CatanPhase.TB_CARAVAN_PLACE ->
                if (mine) "You won the bid! Tap a highlighted edge to extend a caravan." else "${seats.label(onClock ?: state.turn)} is placing a camel…"

            CatanPhase.TB_NEUTRAL_PLACE -> when {
                !mine -> "$turn is placing a neutral piece…"
                setupVertexChosen -> "Tap an edge beside the neutral settlement for its road."
                state.tb?.pendingNeutralKind == org.prolibertate.games.game.catan.NeutralPlaceKind.SETTLEMENT_AND_ROAD ->
                    "Katan for Two: tap a corner to place a neutral settlement."
                else -> "Katan for Two: tap an edge to place a neutral road."
            }

            CatanPhase.TB_FORCED_TRADE ->
                if (mine) "Forced Trade: choose ${state.tb?.forcedTradeGiveCount ?: 1} card(s) to give back." else "$turn is finishing a Forced Trade…"

            CatanPhase.TB_WAGON_MOVE -> {
                val mp = state.tb?.wagons?.getOrNull(state.turn)?.mpLeft ?: 0
                if (mine) "Baggage train ($mp MP left): tap an adjacent corner to drive, or end wagon phase." else "$turn is driving their wagon…"
            }

            CatanPhase.TB_KNIGHT_MOVE ->
                if (mine) "Knight movement: tap a knight to move it, or resolve coastal battles." else "$turn is positioning knights…"

            CatanPhase.TB_EVENT_CHOICE ->
                if (mine) "Event Card: make your choice in the dialog." else "${seats.label(onClock ?: state.turn)} is resolving an Event Card…"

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

    // --- Cities & Knights ----------------------------------------------------

    fun good(good: Good): String = when (good) {
        Good.LUMBER -> "Lumber"
        Good.BRICK -> "Brick"
        Good.WOOL -> "Wool"
        Good.GRAIN -> "Grain"
        Good.ORE -> "Ore"
        Good.CLOTH -> "Cloth"
        Good.COIN -> "Coin"
        Good.PAPER -> "Paper"
    }

    /** "2 Lumber + 1 Cloth" for a flat list of goods. */
    fun goods(cards: List<Good>): String =
        cards.groupingBy { it }.eachCount().entries
            .sortedBy { it.key.ordinal }
            .joinToString(" + ") { (g, n) -> "$n ${good(g)}" }
            .ifEmpty { "nothing" }

    fun track(track: Track): String = when (track) {
        Track.TRADE -> "Trade"
        Track.POLITICS -> "Politics"
        Track.SCIENCE -> "Science"
    }

    /** What the third level of a track gives, for the improvement dialog. */
    fun trackPower(track: Track): String = when (track) {
        Track.TRADE -> "From level 3, trade commodities with the bank two for one."
        Track.POLITICS -> "From level 3, knights can be promoted to mighty."
        Track.SCIENCE -> "From level 3, when the dice pay you nothing, take any resource."
    }

    fun knightName(level: Int): String = when (level) {
        1 -> "Basic knight"
        2 -> "Strong knight"
        else -> "Mighty knight"
    }

    fun event(face: EventFace?): String = when (face) {
        null -> "–"
        EventFace.SHIP -> "Ship"
        EventFace.TRADE -> "Trade"
        EventFace.POLITICS -> "Politics"
        EventFace.SCIENCE -> "Science"
    }

    fun progress(kind: ProgressType): String = CatanCk.progressName(kind)

    fun progressHelp(kind: ProgressType): String = when (kind) {
        ProgressType.ALCHEMIST -> "Before rolling, choose what the two number dice show."
        ProgressType.CRANE -> "Your next city improvement costs one commodity less."
        ProgressType.ENGINEER -> "Raise a wall round one of your cities for free."
        ProgressType.INVENTOR -> "Swap two number tokens (not 2, 6, 8 or 12)."
        ProgressType.IRRIGATION -> "Take 2 grain for each fields hex beside your settlements and cities."
        ProgressType.MEDICINE -> "Upgrade a settlement to a city for 2 ore and 1 grain."
        ProgressType.MINING -> "Take 2 ore for each mountains hex beside your settlements and cities."
        ProgressType.PRINTER -> "One victory point."
        ProgressType.ROAD_BUILDING -> "Build two roads for free."
        ProgressType.SMITH -> "Promote up to two of your knights one level for free."
        ProgressType.BISHOP -> "Move the robber and take a card from every player beside its new hex."
        ProgressType.CONSTITUTION -> "One victory point."
        ProgressType.DESERTER -> "Another player removes a knight; you place a free one of the same strength."
        ProgressType.DIPLOMAT -> "Remove an open road. If it was yours, build it again anywhere for free."
        ProgressType.INTRIGUE -> "Drive an opponent's knight off a crossing beside one of your roads."
        ProgressType.SABOTEUR -> "Every player with as many points as you or more discards half their cards."
        ProgressType.SPY -> "Look at another player's progress cards and take one."
        ProgressType.WARLORD -> "Wake all your knights without paying grain."
        ProgressType.WEDDING -> "Every player with more points gives you 2 cards."
        ProgressType.COMMERCIAL_HARBOR -> "Offer a resource to each player; each swaps it for a commodity."
        ProgressType.MASTER_MERCHANT -> "Take 2 cards from a player with more points."
        ProgressType.MERCHANT -> "Put the merchant beside your settlement: trade that resource 2:1 and score a point."
        ProgressType.MERCHANT_FLEET -> "This turn, trade one chosen card type with the bank two for one."
        ProgressType.RESOURCE_MONOPOLY -> "Name a resource. Every other player gives you 2 of it."
        ProgressType.TRADE_MONOPOLY -> "Name a commodity. Every other player gives you 1 of it."
    }

    const val IMPROVE = "Improve"
    const val KNIGHTS = "Knights"
    const val CARDS_BUTTON = "Progress"
    const val WALL = "Wall"
    const val KNIGHT = "Knight"
    const val STOP_SMITH = "Done promoting"

    val KNIGHT_COST: String get() = cost(CatanCk.KNIGHT_COST)
    val ACTIVATE_COST: String get() = cost(CatanCk.ACTIVATE_COST)
    val WALL_COST: String get() = cost(CatanCk.WALL_COST)

    private fun ckPrompt(
        state: CatanState,
        seats: CatanSeats,
        setupVertexChosen: Boolean,
        building: BuildKind?,
        movingKnight: Boolean,
        armed: ProgressType?,
        movingShip: Boolean,
    ): String {
        val me = seats.me
        val onClock = CatanRules.currentSeat(state)
        val mine = onClock == me
        val turn = seats.label(state.turn)
        val ck = state.ck!!

        return when (state.phase) {
            CatanPhase.GOLD ->
                if (mine) {
                    "Gold! Choose ${state.sea?.gold?.firstOrNull()?.count ?: 1} resource cards."
                } else {
                    "${seats.label(onClock ?: state.turn)} is choosing from the gold…"
                }

            CatanPhase.GAME_OVER -> {
                val winner = state.winner
                if (winner == null) "The game is over." else "${seats.label(winner)} won the game."
            }

            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND -> when {
                !mine -> "${seats.label(onClock ?: state.turn)} is placing a settlement and a road…"
                setupVertexChosen -> "Now tap the road to place beside that settlement."
                state.phase == CatanPhase.SETUP_SECOND ->
                    "Place your second piece: it is a city, and earns resources from the hexes around it."

                else -> "Place a settlement, then a road."
            }

            CatanPhase.AWAIT_ROLL -> when {
                !mine -> "$turn is rolling…"
                armed != null -> armedPrompt(armed)
                movingKnight -> "Tap where the knight should go."
                else -> "Your turn. Roll the dice, or wake knights and play progress cards first."
            }

            CatanPhase.ROBBER -> when {
                !mine -> "$turn is moving the robber…"
                ck.bishop -> "The bishop: tap a hex. Everyone beside it pays you a card."
                state.isSea -> SEA_ROBBER
                else -> "Move the robber. Tap a hex."
            }

            CatanPhase.PLAYING -> when {
                !mine -> "$turn is playing…"
                armed != null -> armedPrompt(armed)
                movingKnight -> "Tap where the knight should go."
                movingShip -> "Tap the sea edge to sail the ship to."
                building == BuildKind.SHIP -> "Tap a sea edge beside your fleet or a harbour town to launch a ship."
                building == BuildKind.RAID -> "Tap a pirate fortress your ship lies beside to raid it."
                building == BuildKind.DIG -> "Tap a canal tile beside one of your towns to dig a unit."
                building == BuildKind.ROAD -> "Tap an edge to build a road."
                building == BuildKind.SETTLEMENT -> "Tap an empty crossing to build a settlement."
                building == BuildKind.CITY -> "Tap one of your settlements to upgrade it."
                building == BuildKind.WALL -> "Tap one of your cities to raise a wall."
                building == BuildKind.KNIGHT -> "Tap an empty crossing at the end of your road to hire a knight."
                else -> "Your turn. Build, improve, trade, or end the turn. Tap a knight to use it."
            }

            CatanPhase.FREE_ROADS ->
                if (mine) {
                    "Place ${state.pendingFreeRoads} free " +
                        if (state.pendingFreeRoads == 1) "road." else "roads."
                } else {
                    "$turn is placing free roads…"
                }

            CatanPhase.TRADE_PENDING -> {
                val offer = ck.goodsOffer
                val asking = offer?.asking?.takeIf { it >= 0 }
                when {
                    offer == null || asking == null -> "Waiting for a reply…"
                    asking == me -> "${seats.label(offer.by)} offers you a trade."
                    offer.by == me -> "Waiting for ${seats.label(asking)} to answer your offer…"
                    else -> "${seats.label(offer.by)} has offered ${seats.label(asking)} a trade."
                }
            }

            CatanPhase.TRADE_COUNTERS ->
                if (mine) {
                    "Nobody accepted, but there are counter-offers. Take one or turn them down."
                } else {
                    "$turn is weighing counter-offers…"
                }

            CatanPhase.DISCARDING -> "Discarding…"

            CatanPhase.CHORE -> {
                val chore = ck.chores.firstOrNull()
                val who = seats.label(chore?.seat ?: state.turn)
                if (chore == null || chore.seat != me) {
                    when (chore) {
                        is PillageChore -> "The barbarians have landed. $who must give up a city."
                        is DiscardChore -> "$who must discard ${chore.count} cards."
                        else -> "Waiting for $who…"
                    }
                } else {
                    when (chore) {
                        is DiscardChore -> "Discard ${chore.count} cards."
                        is GiveChore -> "Give ${chore.count} card${if (chore.count == 1) "" else "s"} to ${seats.lower(chore.to)}."
                        is PillageChore -> "The barbarians won. Tap a city of yours to give up."
                        is PickDeckChore -> "Choose a progress deck to draw from."
                        is DropProgressChore -> "You hold too many progress cards. Give one back."
                        is MetropolisChore -> "Tap the city that will bear the ${track(chore.track).lowercase()} metropolis."
                        is AqueductChore -> "Your aqueduct pays. Take any resource."
                        is RelocateChore -> "Your knight was driven off. Tap where it goes."
                        is RemoveKnightChore -> "Tap one of your knights to remove."
                        is PlaceKnightChore -> "Tap where your free ${knightName(chore.level).lowercase()} stands."
                        is SpyChore -> "Choose a progress card to take."
                        is SmithChore -> "Tap a knight to promote (${chore.left} left), or stop."
                    }
                }
            }

            CatanPhase.TB_CARAVAN_BID,
            CatanPhase.TB_CARAVAN_PLACE,
            CatanPhase.TB_NEUTRAL_PLACE,
            CatanPhase.TB_FORCED_TRADE,
            CatanPhase.TB_WAGON_MOVE,
            CatanPhase.TB_KNIGHT_MOVE,
            CatanPhase.TB_EVENT_CHOICE,
            -> "Waiting for ${seats.label(onClock ?: state.turn)}…"
        }
    }

    private fun armedPrompt(kind: ProgressType): String = when (kind) {
        ProgressType.ENGINEER -> "Engineer: tap a city to wall."
        ProgressType.MEDICINE -> "Medicine: tap a settlement to upgrade."
        ProgressType.MERCHANT -> "Merchant: tap a hex beside one of your buildings."
        ProgressType.DIPLOMAT -> "Diplomat: tap an open road to remove."
        ProgressType.INTRIGUE -> "Intrigue: tap an enemy knight beside your road."
        ProgressType.INVENTOR -> "Inventor: tap two hexes to swap their tokens."
        else -> "Tap the board."
    }

    /** "6 steps away", "1 step away" for the barbarian ship. */
    fun barbarianSteps(steps: Int): String = "$steps ${if (steps == 1) "step" else "steps"} away"
}
