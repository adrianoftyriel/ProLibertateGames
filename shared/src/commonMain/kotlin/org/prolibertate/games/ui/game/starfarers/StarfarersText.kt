package org.prolibertate.games.ui.game.starfarers

import org.prolibertate.games.game.engine.catanSeatColour
import org.prolibertate.games.game.engine.isUnnamedSeat
import org.prolibertate.games.game.starfarers.AlienCiv
import org.prolibertate.games.game.starfarers.EncounterCategory
import org.prolibertate.games.game.starfarers.SfBall
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.SfResource
import org.prolibertate.games.game.starfarers.ShipKind
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.game.starfarers.UpgradeKind
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.Plr
import org.prolibertate.games.i18n.PluralKey
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

/** Seat naming helper falling back to localized piece colors when names are omitted. */
class SfSeats(val me: Int, private val names: List<String> = emptyList()) {
    fun label(seat: Int): String = when {
        seat == me -> AppText.get(Str.sf_lbl_you)
        else -> names.getOrNull(seat)?.takeIf { !isUnnamedSeat(it) } ?: catanSeatColour(seat).label()
    }

    fun fullName(seat: Int): String =
        names.getOrNull(seat)?.takeIf { !isUnnamedSeat(it) } ?: catanSeatColour(seat).label()
}

/**
 * Every user-facing word and sentence for Starfarers of Katan.
 * All copy routes through [AppText] and `strings_starfarers.xml` across all 4 locales.
 */
object StarfarersText {

    private fun s(key: StringKey, vararg args: Any): String = AppText.get(key, *args)
    private fun p(key: PluralKey, count: Int, vararg args: Any): String = AppText.plural(key, count, *args)

    val title: String get() = s(Str.sf_title)

    fun resource(res: SfResource): String = s(
        when (res) {
            SfResource.FUEL -> Str.sf_res_fuel
            SfResource.FOOD -> Str.sf_res_food
            SfResource.ORE -> Str.sf_res_ore
            SfResource.CARBON -> Str.sf_res_carbon
            SfResource.GOODS -> Str.sf_res_goods
        },
    )

    fun resourceShort(res: SfResource): String = s(
        when (res) {
            SfResource.FUEL -> Str.sf_res_fuel_short
            SfResource.FOOD -> Str.sf_res_food_short
            SfResource.ORE -> Str.sf_res_ore_short
            SfResource.CARBON -> Str.sf_res_carbon_short
            SfResource.GOODS -> Str.sf_res_goods_short
        },
    )

    fun shipKind(kind: ShipKind): String = s(
        when (kind) {
            ShipKind.COLONY -> Str.sf_piece_colony_ship
            ShipKind.TRADE -> Str.sf_piece_trade_ship
        },
    )

    fun upgrade(kind: UpgradeKind): String = s(
        when (kind) {
            UpgradeKind.BOOSTER -> Str.sf_mod_booster
            UpgradeKind.CANNON -> Str.sf_mod_cannon
            UpgradeKind.FREIGHT_POD -> Str.sf_mod_freight_pod
        },
    )

    fun upgradeDesc(kind: UpgradeKind): String = s(
        when (kind) {
            UpgradeKind.BOOSTER -> Str.sf_mod_booster_desc
            UpgradeKind.CANNON -> Str.sf_mod_cannon_desc
            UpgradeKind.FREIGHT_POD -> Str.sf_mod_freight_pod_desc
        },
    )

    fun upgradeCost(kind: UpgradeKind): String = s(
        when (kind) {
            UpgradeKind.BOOSTER -> Str.sf_build_booster_cost
            UpgradeKind.CANNON -> Str.sf_build_cannon_cost
            UpgradeKind.FREIGHT_POD -> Str.sf_build_freight_pod_cost
        },
    )

    fun alien(civ: AlienCiv): String = s(
        when (civ) {
            AlienCiv.GREEN_FOLK -> Str.sf_alien_green_folk
            AlienCiv.MERCHANTS -> Str.sf_alien_merchants
            AlienCiv.SCIENTISTS -> Str.sf_alien_scientists
            AlienCiv.DIPLOMATS -> Str.sf_alien_diplomats
        },
    )

    fun resourceAbbr(res: SfResource): String = s(
        when (res) {
            SfResource.FUEL -> Str.sf_abbr_fuel
            SfResource.FOOD -> Str.sf_abbr_food
            SfResource.ORE -> Str.sf_abbr_ore
            SfResource.CARBON -> Str.sf_abbr_carbon
            SfResource.GOODS -> Str.sf_abbr_goods
        },
    )

    fun alienShort(civ: AlienCiv): String = s(
        when (civ) {
            AlienCiv.GREEN_FOLK -> Str.sf_alien_short_green
            AlienCiv.MERCHANTS -> Str.sf_alien_short_merchant
            AlienCiv.SCIENTISTS -> Str.sf_alien_short_scientist
            AlienCiv.DIPLOMATS -> Str.sf_alien_short_diplomat
        },
    )

    fun shipAbbr(kind: ShipKind): String = s(
        when (kind) {
            ShipKind.COLONY -> Str.sf_abbr_colony
            ShipKind.TRADE -> Str.sf_abbr_trade
        },
    )

    fun pirateAbbr(threshold: Int): String = s(Str.sf_abbr_pirate_fmt, threshold)
    fun iceAbbr(threshold: Int): String = s(Str.sf_abbr_ice_fmt, threshold)
    fun outpostPodsInfo(podsNeeded: Int, cardsLeft: Int): String = s(Str.sf_outpost_pods_fmt, podsNeeded, cardsLeft)

    fun alienPower(civ: AlienCiv): String = s(
        when (civ) {
            AlienCiv.GREEN_FOLK -> Str.sf_alien_green_folk_power
            AlienCiv.MERCHANTS -> Str.sf_alien_merchants_power
            AlienCiv.SCIENTISTS -> Str.sf_alien_scientists_power
            AlienCiv.DIPLOMATS -> Str.sf_alien_diplomats_power
        },
    )

    fun encounterCategory(cat: EncounterCategory): String = s(
        when (cat) {
            EncounterCategory.PIRATES -> Str.sf_enc_cat_pirates
            EncounterCategory.MERCHANTS -> Str.sf_enc_cat_merchants
            EncounterCategory.DISTRESS -> Str.sf_enc_cat_rescue
            EncounterCategory.COUNCIL -> Str.sf_enc_cat_diplomats
            EncounterCategory.WORMHOLE -> Str.sf_enc_cat_wormhole
            EncounterCategory.HAZARD -> Str.sf_enc_cat_hazard
        },
    )

    fun ballLabel(ball: SfBall): String = s(
        when (ball) {
            SfBall.YELLOW -> Str.sf_flight_ball_yellow
            SfBall.RED -> Str.sf_flight_ball_red
            SfBall.BLUE -> Str.sf_flight_ball_blue
            SfBall.BLACK -> Str.sf_flight_ball_black
        },
    )

    fun ballShort(ball: SfBall): String = when (ball) {
        SfBall.YELLOW -> "2"
        SfBall.RED -> "3"
        SfBall.BLUE -> "1"
        SfBall.BLACK -> "!"
    }

    fun phaseLabel(phase: SfPhase): String = s(
        when (phase) {
            SfPhase.AWAIT_ROLL -> Str.sf_phase_roll
            SfPhase.DISCARDING -> Str.sf_phase_discard
            SfPhase.STEAL -> Str.sf_phase_steal
            SfPhase.TRADE_BUILD -> Str.sf_phase_trade_build
            SfPhase.TRADE_PENDING -> Str.sf_phase_trade_pending
            SfPhase.TRADE_COUNTERS -> Str.sf_phase_trade_pending
            SfPhase.ENCOUNTER -> Str.sf_phase_encounter
            SfPhase.FLIGHT -> Str.sf_phase_flight_move
            SfPhase.GAME_OVER -> Str.sf_phase_game_over
        },
    )

    fun promptFor(state: StarfarersState, localSeat: Int, seats: SfSeats, selectedShipId: Int? = null): String {
        val isMine = state.turn == localSeat
        return when (state.phase) {
            SfPhase.GAME_OVER -> {
                val w = state.winner
                if (w != null) s(Str.sf_lbl_winner_summary, seats.fullName(w), state.victoryPoints(w))
                else s(Str.sf_lbl_game_over)
            }
            SfPhase.AWAIT_ROLL -> {
                if (isMine) s(Str.sf_prompt_roll)
                else s(Str.sf_lbl_waiting_for, seats.label(state.turn))
            }
            SfPhase.DISCARDING -> {
                if (localSeat in state.pendingDiscards) s(Str.sf_prompt_discard)
                else s(Str.sf_prompt_discard_wait)
            }
            SfPhase.STEAL -> {
                if (isMine) s(Str.sf_prompt_steal)
                else s(Str.sf_prompt_steal_wait, seats.label(state.turn))
            }
            SfPhase.TRADE_BUILD -> {
                if (isMine) s(Str.sf_prompt_trade_build)
                else s(Str.sf_lbl_waiting_for, seats.label(state.turn))
            }
            SfPhase.TRADE_PENDING -> {
                val offer = state.tradeOffer
                if (offer != null && offer.fromSeat != localSeat) {
                    s(Str.sf_prompt_trade_pending, seats.label(offer.fromSeat))
                } else {
                    s(Str.sf_prompt_trade_waiting)
                }
            }
            SfPhase.TRADE_COUNTERS -> {
                if (isMine) s(Str.sf_trade_counter_offers)
                else s(Str.sf_prompt_trade_waiting)
            }
            SfPhase.ENCOUNTER -> {
                if (isMine) s(Str.sf_prompt_encounter)
                else s(Str.sf_prompt_encounter_wait, seats.label(state.turn))
            }
            SfPhase.FLIGHT -> {
                if (!isMine) {
                    s(Str.sf_lbl_waiting_for, seats.label(state.turn))
                } else if (selectedShipId != null) {
                    val ship = state.ships.firstOrNull { it.id == selectedShipId }
                    if (ship != null) s(Str.sf_prompt_select_ship, ship.mpLeft)
                    else s(Str.sf_prompt_flight_move)
                } else {
                    s(Str.sf_prompt_flight_move)
                }
            }
        }
    }

    fun formatResourceMap(map: Map<SfResource, Int>): String {
        val parts = SfResource.entries.mapNotNull { r ->
            val n = map[r] ?: 0
            if (n > 0) "$n ${resourceShort(r)}" else null
        }
        return if (parts.isEmpty()) s(Str.sf_lbl_none) else parts.joinToString(", ")
    }

    fun discardIntro(needed: Int, chosen: Int): String =
        p(Plr.sf_p_discard_intro, needed, needed, chosen)

    fun discardConfirm(needed: Int): String =
        p(Plr.sf_p_discard, needed, needed)

    fun cardsPlural(count: Int): String = p(Plr.sf_p_cards, count, count)
    fun stationsPlural(count: Int): String = p(Plr.sf_p_stations, count, count)
    fun podsNeededPlural(count: Int): String = p(Plr.sf_p_pods_needed, count, count)
    fun vpPlural(count: Int): String = p(Plr.sf_p_vp, count, count)
    fun medalsPlural(count: Int): String = p(Plr.sf_p_medals, count, count)
    fun shipsPlural(count: Int): String = p(Plr.sf_p_ships, count, count)

    fun winnerHeadline(state: StarfarersState, seats: SfSeats): String {
        val w = state.winner ?: return s(Str.sf_lbl_game_over)
        return if (w == seats.me) s(Str.sf_lbl_victory) else s(Str.sf_lbl_winner, seats.fullName(w))
    }
}
