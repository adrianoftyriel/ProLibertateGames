package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.R
import org.prolibertate.games.game.catan.AqueductChore
import org.prolibertate.games.game.catan.CatanCk
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.DiscardChore
import org.prolibertate.games.game.catan.DropProgressChore
import org.prolibertate.games.game.catan.EventCardType
import org.prolibertate.games.game.catan.EventFace
import org.prolibertate.games.game.catan.FishAction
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
import org.prolibertate.games.game.catan.TbCommodity
import org.prolibertate.games.game.catan.TbDevCardType
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.Terrain
import org.prolibertate.games.game.catan.Track
import org.prolibertate.games.i18n.AppText

/**
 * Who is who at the table, for wording. [names] may be empty or short — a
 * client device does not always know everyone's name — and the rest fall back
 * to "Seat N".
 */
class CatanSeats(val me: Int, private val names: List<String> = emptyList()) {
    fun label(seat: Int): String = when {
        seat == me -> AppText.get(R.string.katan_seat_you)
        else -> names.getOrNull(seat)?.takeIf { it.isNotBlank() } ?: AppText.get(R.string.katan_seat_n, seat + 1)
    }

    /** For mid-sentence use: "you" rather than "You". */
    fun lower(seat: Int): String = if (seat == me) AppText.get(R.string.katan_seat_you_lower) else label(seat)
}

/**
 * Every word the Katan screen shows, in one place.
 *
 * **To change copy, or to localise, edit this file and `strings_katan.xml`.** The
 * composables never build a sentence themselves; they ask for it here. Keeping
 * the sentences as plain functions of state also means they are unit-tested
 * (`CatanTextTest`) without a device. The words themselves are Android string
 * resources, read through [AppText] so these stay plain functions.
 *
 * "Katan" is this app's name for the game (see `docs/RULES-catan.md`); the
 * resources are lumber, brick, wool, grain and ore.
 *
 * The table log (`CatanState.log`) is *not* here: those lines are written by
 * the rules engine into the saved game and stay in English.
 */
object CatanText {

    const val TITLE = "Katan"

    private fun str(id: Int, vararg args: Any): String = AppText.get(id, *args)
    private fun plu(id: Int, count: Int, vararg args: Any): String = AppText.plural(id, count, *args)

    // --- Names ---------------------------------------------------------------

    fun resource(resource: Resource): String = str(
        when (resource) {
            Resource.LUMBER -> R.string.katan_res_lumber
            Resource.BRICK -> R.string.katan_res_brick
            Resource.WOOL -> R.string.katan_res_wool
            Resource.GRAIN -> R.string.katan_res_grain
            Resource.ORE -> R.string.katan_res_ore
        },
    )

    fun terrain(terrain: Terrain): String = str(
        when (terrain) {
            Terrain.FOREST -> R.string.katan_terrain_forest
            Terrain.PASTURE -> R.string.katan_terrain_pasture
            Terrain.FIELDS -> R.string.katan_terrain_fields
            Terrain.HILLS -> R.string.katan_terrain_hills
            Terrain.MOUNTAINS -> R.string.katan_terrain_mountains
            Terrain.DESERT -> R.string.katan_terrain_desert
            Terrain.SEA -> R.string.katan_terrain_sea
            Terrain.GOLD -> R.string.katan_terrain_gold
            Terrain.FOG -> R.string.katan_terrain_fog
            Terrain.VILLAGE -> R.string.katan_terrain_village
            Terrain.FORTRESS -> R.string.katan_terrain_fortress
            Terrain.LAKE -> R.string.katan_terrain_lake
            Terrain.SWAMP -> R.string.katan_terrain_swamp
            Terrain.OASIS -> R.string.katan_terrain_oasis
            Terrain.CASTLE -> R.string.katan_terrain_castle
            Terrain.GLASSWORKS -> R.string.katan_terrain_glassworks
            Terrain.QUARRY -> R.string.katan_terrain_quarry
        },
    )

    fun devCard(type: DevCardType): String = str(
        when (type) {
            DevCardType.KNIGHT -> R.string.katan_dev_knight
            DevCardType.ROAD_BUILDING -> R.string.katan_dev_road_building
            DevCardType.MONOPOLY -> R.string.katan_dev_monopoly
            DevCardType.YEAR_OF_PLENTY -> R.string.katan_dev_year_of_plenty
            DevCardType.VICTORY_POINT -> R.string.katan_dev_victory_point
        },
    )

    fun devCardHelp(type: DevCardType): String = str(
        when (type) {
            DevCardType.KNIGHT -> R.string.katan_dev_help_knight
            DevCardType.ROAD_BUILDING -> R.string.katan_dev_help_road_building
            DevCardType.MONOPOLY -> R.string.katan_dev_help_monopoly
            DevCardType.YEAR_OF_PLENTY -> R.string.katan_dev_help_year_of_plenty
            DevCardType.VICTORY_POINT -> R.string.katan_dev_help_victory_point
        },
    )

    /** "3:1" for a generic harbour, "2:1" for a resource one. */
    fun portRatio(port: Port): String = "${port.ratio}:1"

    fun portName(port: Port): String =
        port.resource?.let { "${portRatio(port)} ${resource(it).lowercase()}" } ?: str(R.string.katan_port_any)

    // --- Costs ---------------------------------------------------------------

    fun cost(cost: Map<Resource, Int>): String =
        cost.entries.joinToString(" + ") { (r, n) -> "$n ${resource(r).lowercase()}" }

    val ROAD_COST: String get() = cost(CatanRules.ROAD_COST)
    val SETTLEMENT_COST: String get() = cost(CatanRules.SETTLEMENT_COST)
    val CITY_COST: String get() = cost(CatanRules.CITY_COST)
    val DEV_COST: String get() = cost(CatanRules.DEV_COST)

    // --- Buttons and headings --------------------------------------------------

    val SEA_ROBBER: String get() = str(R.string.katan_sea_robber)
    val SHIP: String get() = str(R.string.katan_btn_ship)
    val SHIP_COST_TEXT: String get() = cost(linkedMapOf(Resource.LUMBER to 1, Resource.WOOL to 1))
    val RAID: String get() = str(R.string.katan_btn_raid)
    val RAID_COST: String get() = cost(linkedMapOf(Resource.ORE to 1, Resource.WOOL to 1, Resource.GRAIN to 1))
    val DIG: String get() = str(R.string.katan_btn_dig)
    val DIG_COST: String get() = cost(linkedMapOf(Resource.BRICK to 1, Resource.ORE to 1))
    val WONDER: String get() = str(R.string.katan_btn_wonder)
    val WONDER_COST: String get() = str(R.string.katan_wonder_cost)
    val GOLD_TITLE: String get() = str(R.string.katan_gold_title)
    val GOLD_TAKE: String get() = str(R.string.katan_gold_take)
    val ROLL: String get() = str(R.string.katan_btn_roll)
    val END_TURN: String get() = str(R.string.katan_btn_end_turn)
    val ROAD: String get() = str(R.string.katan_btn_road)
    val SETTLEMENT: String get() = str(R.string.katan_btn_settlement)
    val CITY: String get() = str(R.string.katan_btn_city)
    val BUY_CARD: String get() = str(R.string.katan_btn_buy_card)
    val PLAY_CARD: String get() = str(R.string.katan_btn_play_card)
    val TRADE: String get() = str(R.string.katan_btn_trade)
    val CANCEL: String get() = str(R.string.katan_btn_cancel)
    val CONFIRM: String get() = str(R.string.katan_btn_confirm)
    val STOP_ROADS: String get() = str(R.string.katan_btn_stop_roads)
    val BUILD: String get() = str(R.string.katan_btn_build)
    val COUNTER: String get() = str(R.string.katan_btn_counter)
    val SEND_COUNTER: String get() = str(R.string.katan_btn_send_counter)
    val EVERYONE: String get() = str(R.string.katan_everyone)
    val NO_DEAL: String get() = str(R.string.katan_no_deal)

    /**
     * The empty second line of a button that has no cost, so every button in the
     * action bar is the same height. A non-breaking space: blank, but a line.
     */
    const val NO_COST = " "
    val YOUR_HAND: String get() = str(R.string.katan_your_hand)
    val CARDS: String get() = str(R.string.katan_cards_word)
    val ACCEPT: String get() = str(R.string.katan_btn_accept)
    val DECLINE: String get() = str(R.string.katan_btn_decline)
    val TRADE_WITH_PLAYER: String get() = str(R.string.katan_trade_with_player)
    val TRADE_WITH_BANK: String get() = str(R.string.katan_trade_with_bank)
    val YOU_GIVE: String get() = str(R.string.katan_you_give)
    val YOU_GET: String get() = str(R.string.katan_you_get)
    val SEND_OFFER: String get() = str(R.string.katan_send_offer)

    // --- Trade board and HUD -----------------------------------------------------
    val TAB_PLAYER: String get() = str(R.string.katan_tab_player)
    val TAB_BANK: String get() = str(R.string.katan_tab_bank)
    val YOU_RECEIVE_ROW: String get() = str(R.string.katan_you_get)
    val YOU_GIVE_ROW: String get() = str(R.string.katan_you_give)
    val TRADE_HINT_PLAYER: String get() = str(R.string.katan_trade_hint_player)
    val TRADE_HINT_BANK: String get() = str(R.string.katan_trade_hint_bank)
    val TRADE_HINT_BANK_EMPTY: String get() = str(R.string.katan_trade_hint_bank_empty)
    val TRADE_HINT_COUNTER: String get() = str(R.string.katan_trade_hint_counter)
    val HIDE: String get() = str(R.string.katan_btn_hide)
    val DENY: String get() = str(R.string.katan_btn_deny)
    val CONFIRM_BUILD: String get() = str(R.string.katan_btn_place)
    val CANCEL_BUILD: String get() = str(R.string.katan_btn_cancel)
    val DRAG_HINT: String get() = str(R.string.katan_drag_hint)
    val LOG_BUTTON: String get() = str(R.string.katan_btn_log)
    val CARDS_SHORT: String get() = str(R.string.katan_btn_cards_short)
    val BUY_SHORT: String get() = str(R.string.katan_btn_buy_short)
    val ROLL_SHORT: String get() = str(R.string.katan_btn_roll_short)
    val END_SHORT: String get() = str(R.string.katan_btn_end_short)
    val DONE_SHORT: String get() = str(R.string.katan_btn_done_short)
    val LOG_TITLE: String get() = str(R.string.katan_log_title)
    val NO_LOG: String get() = str(R.string.katan_no_log)
    val END_GAME: String get() = str(R.string.katan_btn_end_game)
    val LOOK_AT_BOARD: String get() = str(R.string.katan_look_at_board)
    val LEAVE_GAME: String get() = str(R.string.katan_leave_game)

    // --- Traders & Barbarians ------------------------------------------------
    val BRIDGE: String get() = str(R.string.katan_btn_bridge)
    val BRIDGE_COST_TEXT: String get() = cost(linkedMapOf(Resource.LUMBER to 1, Resource.BRICK to 2))
    val TB_ACTIONS: String get() = str(R.string.katan_tb_actions)
    val TB_ACTIONS_SHORT: String get() = str(R.string.katan_tb_actions_short)
    val DONE_KNIGHTS: String get() = str(R.string.katan_done_knights)
    val DONE_WAGON: String get() = str(R.string.katan_done_wagon)
    val BOOST_WAGON: String get() = str(R.string.katan_boost_wagon)
    val BOOST: String get() = str(R.string.katan_btn_boost)
    val RULES_BUTTON: String get() = str(R.string.katan_btn_rules)
    val GUIDE_BUTTON: String get() = str(R.string.katan_btn_guide)
    val GUIDE_ON: String get() = str(R.string.katan_guide_on)
    val DRAW_EVENT: String get() = str(R.string.katan_draw_event)
    val SETTING_UP: String get() = str(R.string.katan_setting_up)
    val BOARD_DESCRIPTION: String get() = str(R.string.katan_cd_board)

    /** Display names for the Traders & Barbarians enums, whose own `title` fields stay English (they reach the saved log). */
    fun eventCardTitle(type: EventCardType): String = str(
        when (type) {
            EventCardType.NONE -> R.string.katan_event_none
            EventCardType.CALM_SEA -> R.string.katan_event_calm_sea
            EventCardType.ROBBER_FLEES -> R.string.katan_event_robber_flees
            EventCardType.TRADE_ADVANTAGE -> R.string.katan_event_trade_advantage
            EventCardType.GOOD_NEIGHBORS -> R.string.katan_event_good_neighbors
            EventCardType.EPIDEMIC -> R.string.katan_event_epidemic
            EventCardType.EARTHQUAKE -> R.string.katan_event_earthquake
            EventCardType.PLENTIFUL_YEAR -> R.string.katan_event_plentiful_year
            EventCardType.TOURNAMENT -> R.string.katan_event_tournament
            EventCardType.NEIGHBORLY_ASSISTANCE -> R.string.katan_event_neighborly_assistance
            EventCardType.CONFLICT -> R.string.katan_event_conflict
        },
    )

    fun eventCardSummary(type: EventCardType): String = str(
        when (type) {
            EventCardType.NONE -> R.string.katan_event_help_none
            EventCardType.CALM_SEA -> R.string.katan_event_help_calm_sea
            EventCardType.ROBBER_FLEES -> R.string.katan_event_help_robber_flees
            EventCardType.TRADE_ADVANTAGE -> R.string.katan_event_help_trade_advantage
            EventCardType.GOOD_NEIGHBORS -> R.string.katan_event_help_good_neighbors
            EventCardType.EPIDEMIC -> R.string.katan_event_help_epidemic
            EventCardType.EARTHQUAKE -> R.string.katan_event_help_earthquake
            EventCardType.PLENTIFUL_YEAR -> R.string.katan_event_help_plentiful_year
            EventCardType.TOURNAMENT -> R.string.katan_event_help_tournament
            EventCardType.NEIGHBORLY_ASSISTANCE -> R.string.katan_event_help_neighborly_assistance
            EventCardType.CONFLICT -> R.string.katan_event_help_conflict
        },
    )

    fun fishAction(action: FishAction): String = str(
        when (action) {
            FishAction.MOVE_ROBBER -> R.string.katan_fish_move_robber
            FishAction.STEAL_CARD -> R.string.katan_fish_steal_card
            FishAction.TAKE_RESOURCE -> R.string.katan_fish_take_resource
            FishAction.FREE_ROAD -> R.string.katan_fish_free_road
            FishAction.BUY_DEV_CARD -> R.string.katan_fish_buy_dev
        },
    )

    fun tbDevCard(type: TbDevCardType): String = str(
        when (type) {
            TbDevCardType.KNIGHTHOOD -> R.string.katan_tbdev_knighthood
            TbDevCardType.SWIFT_KNIGHT -> R.string.katan_tbdev_swift_knight
            TbDevCardType.TREASON -> R.string.katan_tbdev_treason
            TbDevCardType.VICTORY_POINT -> R.string.katan_tbdev_victory_point
        },
    )

    fun tbCommodity(commodity: TbCommodity): String = str(
        when (commodity) {
            TbCommodity.GLASS -> R.string.katan_tbc_glass
            TbCommodity.MARBLE -> R.string.katan_tbc_marble
            TbCommodity.TOOLS -> R.string.katan_tbc_tools
            TbCommodity.SAND -> R.string.katan_tbc_sand
        },
    )

    fun tbScenarioTitle(scenario: TbScenario): String = str(
        when (scenario) {
            TbScenario.NONE -> R.string.katan_tbs_none
            TbScenario.FISHERMEN -> R.string.katan_tbs_fishermen
            TbScenario.RIVERS -> R.string.katan_tbs_rivers
            TbScenario.CARAVANS -> R.string.katan_tbs_caravans
            TbScenario.BARBARIAN_ATTACK -> R.string.katan_tbs_barbarian_attack
            TbScenario.TRADERS_AND_BARBARIANS -> R.string.katan_tbs_traders_and_barbarians
        },
    )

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
            CatanPhase.GAME_OVER -> gameOver(state, seats)

            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND -> when {
                !mine -> str(R.string.katan_p_setup_other, seats.label(onClock ?: state.turn))
                setupVertexChosen -> str(R.string.katan_p_setup_road)
                state.phase == CatanPhase.SETUP_SECOND -> str(R.string.katan_p_setup_second)
                else -> str(R.string.katan_p_setup_first)
            }

            CatanPhase.AWAIT_ROLL ->
                if (mine) str(R.string.katan_p_roll_mine) else str(R.string.katan_p_roll_other, turn)

            CatanPhase.DISCARDING -> {
                val discarder = state.discardSeat
                when {
                    discarder == me -> str(R.string.katan_p_seven_you, state.resourceCount(me), state.resourceCount(me) / 2)
                    discarder != null -> str(R.string.katan_p_seven_other, seats.label(discarder))
                    else -> str(R.string.katan_p_seven_wait)
                }
            }

            CatanPhase.ROBBER ->
                if (mine) {
                    when {
                        state.tb?.scenario == TbScenario.TRADERS_AND_BARBARIANS -> str(R.string.katan_p_seven_tb)
                        state.isSea -> SEA_ROBBER
                        else -> str(R.string.katan_p_robber_mine)
                    }
                } else {
                    str(R.string.katan_p_robber_other, turn)
                }

            CatanPhase.GOLD -> goldPrompt(state, seats, mine, onClock)

            CatanPhase.PLAYING -> when {
                !mine -> str(R.string.katan_p_playing_other, turn)
                movingShip -> str(R.string.katan_p_move_ship)
                building == BuildKind.SHIP -> str(R.string.katan_p_build_ship)
                building == BuildKind.BRIDGE -> str(R.string.katan_p_build_bridge)
                building == BuildKind.RAID -> str(R.string.katan_p_build_raid)
                building == BuildKind.DIG -> str(R.string.katan_p_build_dig)
                building == BuildKind.ROAD -> str(R.string.katan_p_build_road)
                building == BuildKind.SETTLEMENT -> str(R.string.katan_p_build_settlement)
                building == BuildKind.CITY -> str(R.string.katan_p_build_city)
                else -> str(R.string.katan_p_playing_mine)
            }

            CatanPhase.FREE_ROADS ->
                if (mine) {
                    plu(R.plurals.katan_p_free_roads_mine, state.pendingFreeRoads, state.pendingFreeRoads)
                } else {
                    str(R.string.katan_p_free_roads_other, turn)
                }

            CatanPhase.CHORE -> str(R.string.katan_p_waiting_for, seats.label(onClock ?: state.turn))

            CatanPhase.TB_CARAVAN_BID ->
                if (mine) str(R.string.katan_p_caravan_bid_mine) else str(R.string.katan_p_caravan_bid_other, seats.label(onClock ?: state.turn))

            CatanPhase.TB_CARAVAN_PLACE ->
                if (mine) str(R.string.katan_p_caravan_place_mine) else str(R.string.katan_p_caravan_place_other, seats.label(onClock ?: state.turn))

            CatanPhase.TB_NEUTRAL_PLACE -> when {
                !mine -> str(R.string.katan_p_neutral_other, turn)
                setupVertexChosen -> str(R.string.katan_p_neutral_road)
                state.tb?.pendingNeutralKind == org.prolibertate.games.game.catan.NeutralPlaceKind.SETTLEMENT_AND_ROAD ->
                    str(R.string.katan_p_neutral_settlement)
                else -> str(R.string.katan_p_neutral_edge)
            }

            CatanPhase.TB_FORCED_TRADE ->
                if (mine) {
                    val count = state.tb?.forcedTradeGiveCount ?: 1
                    plu(R.plurals.katan_p_forced_trade_mine, count, count)
                } else {
                    str(R.string.katan_p_forced_trade_other, turn)
                }

            CatanPhase.TB_WAGON_MOVE -> {
                val mp = state.tb?.wagons?.getOrNull(state.turn)?.mpLeft ?: 0
                if (mine) str(R.string.katan_p_wagon_mine, mp) else str(R.string.katan_p_wagon_other, turn)
            }

            CatanPhase.TB_KNIGHT_MOVE ->
                if (mine) str(R.string.katan_p_knights_mine) else str(R.string.katan_p_knights_other, turn)

            CatanPhase.TB_EVENT_CHOICE ->
                if (mine) str(R.string.katan_p_event_mine) else str(R.string.katan_p_event_other, seats.label(onClock ?: state.turn))

            CatanPhase.TRADE_PENDING -> {
                val offer = state.pendingTrade
                when {
                    offer == null -> str(R.string.katan_p_wait_reply)
                    offer.asking == me -> if (offer.to == null) {
                        str(R.string.katan_p_offer_table, seats.label(offer.by))
                    } else {
                        str(R.string.katan_p_offer_you, seats.label(offer.by))
                    }

                    offer.by == me -> str(R.string.katan_p_wait_answer, seats.label(offer.asking))
                    else -> str(R.string.katan_p_offer_between, seats.label(offer.by), seats.label(offer.asking))
                }
            }

            CatanPhase.TRADE_COUNTERS ->
                if (mine) str(R.string.katan_p_counters_mine) else str(R.string.katan_p_counters_other, turn)
        }
    }

    private fun gameOver(state: CatanState, seats: CatanSeats): String {
        val winner = state.winner
        return when {
            winner == null -> str(R.string.katan_p_over)
            winner == seats.me -> str(R.string.katan_p_won_you)
            else -> str(R.string.katan_p_won, seats.label(winner))
        }
    }

    private fun goldPrompt(state: CatanState, seats: CatanSeats, mine: Boolean, onClock: Int?): String =
        if (mine) {
            val count = state.sea?.gold?.firstOrNull()?.count ?: 1
            plu(R.plurals.katan_p_gold_mine, count, count)
        } else {
            str(R.string.katan_p_gold_other, seats.label(onClock ?: state.turn))
        }

    /** "3 Lumber + 1 Brick" for a flat list of cards. */
    fun cards(cards: List<Resource>): String =
        cards.groupingBy { it }.eachCount().entries
            .sortedBy { it.key.ordinal }
            .joinToString(" + ") { (r, n) -> "$n ${resource(r)}" }
            .ifEmpty { str(R.string.katan_nothing) }

    /** "To the table" / "to you" half of [tradeSummary]. */
    val TRADE_TO_TABLE: String get() = str(R.string.katan_trade_to_table)
    val TRADE_TO_YOU: String get() = str(R.string.katan_trade_to_you)

    fun tradeSummary(by: String, to: String, give: List<Resource>, get: List<Resource>): String =
        str(R.string.katan_trade_summary, by, cards(give), to, cards(get))

    /** One counter-offer as the offerer sees it: what that seat gives and wants. */
    fun counterSummary(by: String, give: List<Resource>, get: List<Resource>): String =
        str(R.string.katan_counter_summary, by, cards(give), cards(get))

    fun winnerHeadline(state: CatanState, seats: CatanSeats): String {
        val winner = state.winner ?: return str(R.string.katan_game_over)
        return if (winner == seats.me) str(R.string.katan_headline_won_you) else str(R.string.katan_headline_won, seats.label(winner))
    }

    // --- Cities & Knights ----------------------------------------------------

    fun good(good: Good): String = when (good) {
        Good.LUMBER -> resource(Resource.LUMBER)
        Good.BRICK -> resource(Resource.BRICK)
        Good.WOOL -> resource(Resource.WOOL)
        Good.GRAIN -> resource(Resource.GRAIN)
        Good.ORE -> resource(Resource.ORE)
        Good.CLOTH -> str(R.string.katan_good_cloth)
        Good.COIN -> str(R.string.katan_good_coin)
        Good.PAPER -> str(R.string.katan_good_paper)
    }

    /** "2 Lumber + 1 Cloth" for a flat list of goods. */
    fun goods(cards: List<Good>): String =
        cards.groupingBy { it }.eachCount().entries
            .sortedBy { it.key.ordinal }
            .joinToString(" + ") { (g, n) -> "$n ${good(g)}" }
            .ifEmpty { str(R.string.katan_nothing) }

    fun track(track: Track): String = str(
        when (track) {
            Track.TRADE -> R.string.katan_track_trade
            Track.POLITICS -> R.string.katan_track_politics
            Track.SCIENCE -> R.string.katan_track_science
        },
    )

    /** The one- or two-letter tag of a track, for the cramped player cards. */
    fun trackInitial(track: Track): String = str(
        when (track) {
            Track.TRADE -> R.string.katan_track_initial_trade
            Track.POLITICS -> R.string.katan_track_initial_politics
            Track.SCIENCE -> R.string.katan_track_initial_science
        },
    )

    /** "Trade metropolis" and its siblings. */
    fun metropolis(track: Track): String = str(
        when (track) {
            Track.TRADE -> R.string.katan_metropolis_trade
            Track.POLITICS -> R.string.katan_metropolis_politics
            Track.SCIENCE -> R.string.katan_metropolis_science
        },
    )

    /** What the third level of a track gives, for the improvement dialog. */
    fun trackPower(track: Track): String = str(
        when (track) {
            Track.TRADE -> R.string.katan_track_power_trade
            Track.POLITICS -> R.string.katan_track_power_politics
            Track.SCIENCE -> R.string.katan_track_power_science
        },
    )

    fun knightName(level: Int): String = str(
        when (level) {
            1 -> R.string.katan_knight_basic
            2 -> R.string.katan_knight_strong
            else -> R.string.katan_knight_mighty
        },
    )

    fun event(face: EventFace?): String = when (face) {
        null -> "–"
        EventFace.SHIP -> str(R.string.katan_event_ship)
        EventFace.TRADE -> track(Track.TRADE)
        EventFace.POLITICS -> track(Track.POLITICS)
        EventFace.SCIENCE -> track(Track.SCIENCE)
    }

    fun progress(kind: ProgressType): String = str(
        when (kind) {
            ProgressType.ALCHEMIST -> R.string.katan_prog_alchemist
            ProgressType.CRANE -> R.string.katan_prog_crane
            ProgressType.ENGINEER -> R.string.katan_prog_engineer
            ProgressType.INVENTOR -> R.string.katan_prog_inventor
            ProgressType.IRRIGATION -> R.string.katan_prog_irrigation
            ProgressType.MEDICINE -> R.string.katan_prog_medicine
            ProgressType.MINING -> R.string.katan_prog_mining
            ProgressType.PRINTER -> R.string.katan_prog_printer
            ProgressType.ROAD_BUILDING -> R.string.katan_prog_road_building
            ProgressType.SMITH -> R.string.katan_prog_smith
            ProgressType.BISHOP -> R.string.katan_prog_bishop
            ProgressType.CONSTITUTION -> R.string.katan_prog_constitution
            ProgressType.DESERTER -> R.string.katan_prog_deserter
            ProgressType.DIPLOMAT -> R.string.katan_prog_diplomat
            ProgressType.INTRIGUE -> R.string.katan_prog_intrigue
            ProgressType.SABOTEUR -> R.string.katan_prog_saboteur
            ProgressType.SPY -> R.string.katan_prog_spy
            ProgressType.WARLORD -> R.string.katan_prog_warlord
            ProgressType.WEDDING -> R.string.katan_prog_wedding
            ProgressType.COMMERCIAL_HARBOR -> R.string.katan_prog_commercial_harbor
            ProgressType.MASTER_MERCHANT -> R.string.katan_prog_master_merchant
            ProgressType.MERCHANT -> R.string.katan_prog_merchant
            ProgressType.MERCHANT_FLEET -> R.string.katan_prog_merchant_fleet
            ProgressType.RESOURCE_MONOPOLY -> R.string.katan_prog_resource_monopoly
            ProgressType.TRADE_MONOPOLY -> R.string.katan_prog_trade_monopoly
        },
    )

    fun progressHelp(kind: ProgressType): String = str(
        when (kind) {
            ProgressType.ALCHEMIST -> R.string.katan_prog_help_alchemist
            ProgressType.CRANE -> R.string.katan_prog_help_crane
            ProgressType.ENGINEER -> R.string.katan_prog_help_engineer
            ProgressType.INVENTOR -> R.string.katan_prog_help_inventor
            ProgressType.IRRIGATION -> R.string.katan_prog_help_irrigation
            ProgressType.MEDICINE -> R.string.katan_prog_help_medicine
            ProgressType.MINING -> R.string.katan_prog_help_mining
            ProgressType.PRINTER -> R.string.katan_prog_help_printer
            ProgressType.ROAD_BUILDING -> R.string.katan_prog_help_road_building
            ProgressType.SMITH -> R.string.katan_prog_help_smith
            ProgressType.BISHOP -> R.string.katan_prog_help_bishop
            ProgressType.CONSTITUTION -> R.string.katan_prog_help_constitution
            ProgressType.DESERTER -> R.string.katan_prog_help_deserter
            ProgressType.DIPLOMAT -> R.string.katan_prog_help_diplomat
            ProgressType.INTRIGUE -> R.string.katan_prog_help_intrigue
            ProgressType.SABOTEUR -> R.string.katan_prog_help_saboteur
            ProgressType.SPY -> R.string.katan_prog_help_spy
            ProgressType.WARLORD -> R.string.katan_prog_help_warlord
            ProgressType.WEDDING -> R.string.katan_prog_help_wedding
            ProgressType.COMMERCIAL_HARBOR -> R.string.katan_prog_help_commercial_harbor
            ProgressType.MASTER_MERCHANT -> R.string.katan_prog_help_master_merchant
            ProgressType.MERCHANT -> R.string.katan_prog_help_merchant
            ProgressType.MERCHANT_FLEET -> R.string.katan_prog_help_merchant_fleet
            ProgressType.RESOURCE_MONOPOLY -> R.string.katan_prog_help_resource_monopoly
            ProgressType.TRADE_MONOPOLY -> R.string.katan_prog_help_trade_monopoly
        },
    )

    val IMPROVE: String get() = str(R.string.katan_btn_improve)
    val KNIGHTS: String get() = str(R.string.katan_btn_knights)
    val CARDS_BUTTON: String get() = str(R.string.katan_btn_progress)
    val WALL: String get() = str(R.string.katan_btn_wall)
    val KNIGHT: String get() = str(R.string.katan_btn_knight)
    val STOP_SMITH: String get() = str(R.string.katan_btn_stop_smith)

    /** "3 held" under the progress button. */
    fun progressHeld(count: Int): String = str(R.string.katan_progress_held, count)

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
            CatanPhase.GOLD -> goldPrompt(state, seats, mine, onClock)

            CatanPhase.GAME_OVER -> gameOver(state, seats)

            CatanPhase.SETUP_FIRST, CatanPhase.SETUP_SECOND -> when {
                !mine -> str(R.string.katan_p_setup_other, seats.label(onClock ?: state.turn))
                setupVertexChosen -> str(R.string.katan_p_setup_road)
                state.phase == CatanPhase.SETUP_SECOND -> str(R.string.katan_p_ck_setup_second)
                else -> str(R.string.katan_p_setup_first)
            }

            CatanPhase.AWAIT_ROLL -> when {
                !mine -> str(R.string.katan_p_roll_other, turn)
                armed != null -> armedPrompt(armed)
                movingKnight -> str(R.string.katan_p_ck_knight_go)
                else -> str(R.string.katan_p_ck_roll_mine)
            }

            CatanPhase.ROBBER -> when {
                !mine -> str(R.string.katan_p_robber_other, turn)
                ck.bishop -> str(R.string.katan_p_ck_bishop)
                state.isSea -> SEA_ROBBER
                else -> str(R.string.katan_p_robber_mine)
            }

            CatanPhase.PLAYING -> when {
                !mine -> str(R.string.katan_p_playing_other, turn)
                armed != null -> armedPrompt(armed)
                movingKnight -> str(R.string.katan_p_ck_knight_go)
                movingShip -> str(R.string.katan_p_move_ship)
                building == BuildKind.SHIP -> str(R.string.katan_p_build_ship)
                building == BuildKind.RAID -> str(R.string.katan_p_build_raid)
                building == BuildKind.DIG -> str(R.string.katan_p_build_dig)
                building == BuildKind.ROAD -> str(R.string.katan_p_build_road)
                building == BuildKind.SETTLEMENT -> str(R.string.katan_p_build_settlement)
                building == BuildKind.CITY -> str(R.string.katan_p_build_city)
                building == BuildKind.WALL -> str(R.string.katan_p_build_wall)
                building == BuildKind.KNIGHT -> str(R.string.katan_p_build_knight)
                else -> str(R.string.katan_p_ck_playing_mine)
            }

            CatanPhase.FREE_ROADS ->
                if (mine) {
                    plu(R.plurals.katan_p_ck_free_roads_mine, state.pendingFreeRoads, state.pendingFreeRoads)
                } else {
                    str(R.string.katan_p_free_roads_other, turn)
                }

            CatanPhase.TRADE_PENDING -> {
                val offer = ck.goodsOffer
                val asking = offer?.asking?.takeIf { it >= 0 }
                when {
                    offer == null || asking == null -> str(R.string.katan_p_wait_reply)
                    asking == me -> str(R.string.katan_p_ck_offer_you, seats.label(offer.by))
                    offer.by == me -> str(R.string.katan_p_wait_answer, seats.label(asking))
                    else -> str(R.string.katan_p_ck_offer_between, seats.label(offer.by), seats.label(asking))
                }
            }

            CatanPhase.TRADE_COUNTERS ->
                if (mine) str(R.string.katan_p_counters_mine) else str(R.string.katan_p_counters_other, turn)

            CatanPhase.DISCARDING -> str(R.string.katan_p_discarding)

            CatanPhase.CHORE -> {
                val chore = ck.chores.firstOrNull()
                val who = seats.label(chore?.seat ?: state.turn)
                if (chore == null || chore.seat != me) {
                    when (chore) {
                        is PillageChore -> str(R.string.katan_p_chore_pillage_other, who)
                        is DiscardChore -> plu(R.plurals.katan_p_chore_discard_other, chore.count, who, chore.count)
                        else -> str(R.string.katan_p_waiting_for, who)
                    }
                } else {
                    when (chore) {
                        is DiscardChore -> plu(R.plurals.katan_p_chore_discard_mine, chore.count, chore.count)
                        is GiveChore -> plu(R.plurals.katan_p_chore_give_mine, chore.count, chore.count, seats.lower(chore.to))
                        is PillageChore -> str(R.string.katan_p_chore_pillage_mine)
                        is PickDeckChore -> str(R.string.katan_p_chore_pick_deck)
                        is DropProgressChore -> str(R.string.katan_p_chore_drop_progress)
                        is MetropolisChore -> str(R.string.katan_p_chore_metropolis, metropolis(chore.track).lowercase())
                        is AqueductChore -> str(R.string.katan_p_chore_aqueduct)
                        is RelocateChore -> str(R.string.katan_p_chore_relocate)
                        is RemoveKnightChore -> str(R.string.katan_p_chore_remove_knight)
                        is PlaceKnightChore -> str(R.string.katan_p_chore_place_knight, knightName(chore.level).lowercase())
                        is SpyChore -> str(R.string.katan_p_chore_spy)
                        is SmithChore -> str(R.string.katan_p_chore_smith, chore.left)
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
            -> str(R.string.katan_p_waiting_for, seats.label(onClock ?: state.turn))
        }
    }

    private fun armedPrompt(kind: ProgressType): String = str(
        when (kind) {
            ProgressType.ENGINEER -> R.string.katan_p_armed_engineer
            ProgressType.MEDICINE -> R.string.katan_p_armed_medicine
            ProgressType.MERCHANT -> R.string.katan_p_armed_merchant
            ProgressType.DIPLOMAT -> R.string.katan_p_armed_diplomat
            ProgressType.INTRIGUE -> R.string.katan_p_armed_intrigue
            ProgressType.INVENTOR -> R.string.katan_p_armed_inventor
            else -> R.string.katan_p_armed_default
        },
    )

    /** "6 steps away", "1 step away" for the barbarian ship. */
    fun barbarianSteps(steps: Int): String = plu(R.plurals.katan_barbarian_steps, steps, steps)
}
