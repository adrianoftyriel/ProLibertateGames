package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.R
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.i18n.AppText

/**
 * Pure, deterministic guided tutorial engine for players new to Traders & Barbarians
 * scenarios and variants. Provides both a pre-game walkthrough ([introSlides]) and
 * contextual one-time coach tips during live play ([contextualTip]).
 */
object CatanTutorial {

    data class Slide(
        val id: String,
        val title: String,
        val body: String,
    )

    data class Tip(
        val id: String,
        val title: String,
        val body: String,
    )

    fun introSlides(options: CatanOptions): List<Slide> {
        val slides = mutableListOf<Slide>()
        slides += Slide(
            id = "welcome",
            title = AppText.get(
                R.string.katanb_tu_welcome_title,
                if (options.tradersAndBarbarians && options.tbScenario != TbScenario.NONE) options.tbScenario.title else "Katan",
            ),
            body = AppText.get(R.string.katanb_tu_welcome_body, options.pointsToWin),
        )

        if (options.tradersAndBarbarians) {
            when (options.tbScenario) {
                TbScenario.NONE -> Unit
                TbScenario.FISHERMEN -> slides += Slide(
                    id = "intro_fishermen",
                    title = AppText.get(R.string.katanb_tu_intro_fishermen_title),
                    body = AppText.get(R.string.katanb_tu_intro_fishermen_body),
                )
                TbScenario.RIVERS -> slides += Slide(
                    id = "intro_rivers",
                    title = AppText.get(R.string.katanb_tu_intro_rivers_title),
                    body = AppText.get(R.string.katanb_tu_intro_rivers_body),
                )
                TbScenario.CARAVANS -> slides += Slide(
                    id = "intro_caravans",
                    title = AppText.get(R.string.katanb_tu_intro_caravans_title),
                    body = AppText.get(R.string.katanb_tu_intro_caravans_body),
                )
                TbScenario.BARBARIAN_ATTACK -> slides += Slide(
                    id = "intro_barbarian_attack",
                    title = AppText.get(R.string.katanb_tu_intro_barbarian_attack_title),
                    body = AppText.get(R.string.katanb_tu_intro_barbarian_attack_body),
                )
                TbScenario.TRADERS_AND_BARBARIANS -> slides += listOf(
                    Slide(
                        id = "intro_flagship",
                        title = AppText.get(R.string.katanb_tu_intro_flagship_title),
                        body = AppText.get(R.string.katanb_tu_intro_flagship_body),
                    ),
                    Slide(
                        id = "intro_flagship_cargo",
                        title = AppText.get(R.string.katanb_tu_intro_flagship_cargo_title),
                        body = AppText.get(R.string.katanb_tu_intro_flagship_cargo_body),
                    ),
                    Slide(
                        id = "intro_flagship_move",
                        title = AppText.get(R.string.katanb_tu_intro_flagship_move_title),
                        body = AppText.get(R.string.katanb_tu_intro_flagship_move_body),
                    ),
                    Slide(
                        id = "intro_flagship_upgrade",
                        title = AppText.get(R.string.katanb_tu_intro_flagship_upgrade_title),
                        body = AppText.get(R.string.katanb_tu_intro_flagship_upgrade_body),
                    ),
                    Slide(
                        id = "intro_flagship_barbarians",
                        title = AppText.get(R.string.katanb_tu_intro_flagship_barbarians_title),
                        body = AppText.get(R.string.katanb_tu_intro_flagship_barbarians_body),
                    ),
                )
            }

            if (TbVariant.TWO_PLAYER in options.tbVariants) {
                slides += Slide(
                    id = "intro_two_player",
                    title = AppText.get(R.string.katanb_tu_intro_two_player_title),
                    body = AppText.get(R.string.katanb_tu_intro_two_player_body),
                )
            }
            if (TbVariant.EVENT_CARDS in options.tbVariants) {
                slides += Slide(
                    id = "intro_events",
                    title = AppText.get(R.string.katanb_tu_intro_events_title),
                    body = AppText.get(R.string.katanb_tu_intro_events_body),
                )
            }
            if (TbVariant.FRIENDLY_ROBBER in options.tbVariants) {
                slides += Slide(
                    id = "intro_friendly_robber",
                    title = AppText.get(R.string.katanb_tu_intro_friendly_robber_title),
                    body = AppText.get(R.string.katanb_tu_intro_friendly_robber_body),
                )
            }
            if (TbVariant.HARBORMASTER in options.tbVariants) {
                slides += Slide(
                    id = "intro_harbormaster",
                    title = AppText.get(R.string.katanb_tu_intro_harbormaster_title),
                    body = AppText.get(R.string.katanb_tu_intro_harbormaster_body),
                )
            }
        }

        slides += Slide(
            id = "intro_controls",
            title = AppText.get(R.string.katanb_tu_intro_controls_title),
            body = AppText.get(R.string.katanb_tu_intro_controls_body),
        )
        return slides
    }

    fun contextualTip(state: CatanState, localSeat: Int, seenIds: Set<String>): Tip? {
        val tb = state.tb
        val candidates = buildList {
            if (state.phase == CatanPhase.SETUP_FIRST && state.turn == localSeat) {
                add(
                    Tip(
                        "tip_setup",
                        AppText.get(R.string.katanb_tu_tip_setup_title),
                        AppText.get(R.string.katanb_tu_tip_setup_body) +
                            if (tb?.scenario == TbScenario.RIVERS) " " + AppText.get(R.string.katanb_tu_tip_setup_river)
                            else if (tb != null && TbVariant.TWO_PLAYER in tb.variants) " " + AppText.get(R.string.katanb_tu_tip_setup_two)
                            else "",
                    ),
                )
            }

            if (tb != null) {
                if (state.phase == CatanPhase.TB_EVENT_CHOICE) {
                    add(
                        Tip(
                            "tip_event_choice",
                            AppText.get(R.string.katanb_tu_tip_event_choice_title),
                            AppText.get(R.string.katanb_tu_tip_event_choice_body),
                        ),
                    )
                }
                if (tb.lastEvent != null && state.phase == CatanPhase.PLAYING) {
                    add(
                        Tip(
                            "tip_event_cards",
                            AppText.get(R.string.katanb_tu_tip_event_cards_title),
                            AppText.get(R.string.katanb_tu_tip_event_cards_body, tb.lastEvent.number),
                        ),
                    )
                }
                if (tb.scenario == TbScenario.FISHERMEN && (tb.fishHandCounts.getOrElse(localSeat) { 0 } > 0 || tb.oldBootOwner == localSeat)) {
                    if (tb.oldBootOwner == localSeat) {
                        add(
                            Tip(
                                "tip_old_boot",
                                AppText.get(R.string.katanb_tu_tip_old_boot_title),
                                AppText.get(R.string.katanb_tu_tip_old_boot_body),
                            ),
                        )
                    } else {
                        add(
                            Tip(
                                "tip_fish_spend",
                                AppText.get(R.string.katanb_tu_tip_fish_spend_title),
                                AppText.get(R.string.katanb_tu_tip_fish_spend_body),
                            ),
                        )
                    }
                }
                if (tb.scenario == TbScenario.RIVERS && state.phase == CatanPhase.PLAYING) {
                    add(
                        Tip(
                            "tip_rivers_gold",
                            AppText.get(R.string.katanb_tu_tip_rivers_gold_title),
                            AppText.get(R.string.katanb_tu_tip_rivers_gold_body),
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_CARAVAN_BID) {
                    add(
                        Tip(
                            "tip_caravan_bid",
                            AppText.get(R.string.katanb_tu_tip_caravan_bid_title),
                            AppText.get(R.string.katanb_tu_tip_caravan_bid_body),
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_CARAVAN_PLACE && tb.caravanWinner == localSeat) {
                    add(
                        Tip(
                            "tip_caravan_place",
                            AppText.get(R.string.katanb_tu_tip_caravan_place_title),
                            AppText.get(R.string.katanb_tu_tip_caravan_place_body),
                        ),
                    )
                }
                if (tb.scenario == TbScenario.BARBARIAN_ATTACK && state.phase == CatanPhase.TB_KNIGHT_MOVE) {
                    add(
                        Tip(
                            "tip_barbarian_knights",
                            AppText.get(R.string.katanb_tu_tip_barbarian_knights_title),
                            AppText.get(R.string.katanb_tu_tip_barbarian_knights_body),
                        ),
                    )
                }
                if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS && state.phase == CatanPhase.TB_WAGON_MOVE) {
                    val wagon = tb.wagons.getOrNull(localSeat)
                    add(
                        Tip(
                            "tip_wagon_move",
                            AppText.get(R.string.katanb_tu_tip_wagon_move_title),
                            AppText.get(R.string.katanb_tu_tip_wagon_move_body),
                        ),
                    )
                    add(
                        Tip(
                            "tip_wagon_cargo",
                            AppText.get(R.string.katanb_tu_tip_wagon_cargo_title),
                            AppText.get(R.string.katanb_tu_tip_wagon_cargo_body),
                        ),
                    )
                    if (wagon != null && !wagon.grainBoostUsed && (state.resources.getOrNull(localSeat)?.get(Resource.GRAIN) ?: 0) > 0) {
                        add(
                            Tip(
                                "tip_wagon_boost",
                                AppText.get(R.string.katanb_tu_tip_wagon_boost_title),
                                AppText.get(R.string.katanb_tu_tip_wagon_boost_body),
                            ),
                        )
                    }
                    if (wagon != null && tb.barbariansOnEdge.any { e -> state.topo.VERTEX_EDGES[wagon.vertex].contains(e) }) {
                        add(
                            Tip(
                                "tip_wagon_barbarian",
                                AppText.get(R.string.katanb_tu_tip_wagon_barbarian_title),
                                if (wagon.level >= 2) AppText.get(R.string.katanb_tu_tip_wagon_barbarian_body_2)
                                else AppText.get(R.string.katanb_tu_tip_wagon_barbarian_body_1),
                            ),
                        )
                    }
                }
                if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS && state.phase == CatanPhase.PLAYING && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_wagon_upgrade",
                            AppText.get(R.string.katanb_tu_tip_wagon_upgrade_title),
                            AppText.get(R.string.katanb_tu_tip_wagon_upgrade_body),
                        ),
                    )
                    if ((tb.gold.getOrNull(localSeat) ?: 0) >= 1) {
                        add(
                            Tip(
                                "tip_wagon_gold",
                                AppText.get(R.string.katanb_tu_tip_wagon_gold_title),
                                AppText.get(R.string.katanb_tu_tip_wagon_gold_body),
                            ),
                        )
                    }
                }
                if (tb.scenario == TbScenario.TRADERS_AND_BARBARIANS && state.phase == CatanPhase.ROBBER && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_wagon_seven",
                            AppText.get(R.string.katanb_tu_tip_wagon_seven_title),
                            AppText.get(R.string.katanb_tu_tip_wagon_seven_body),
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_NEUTRAL_PLACE && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_neutral_place",
                            AppText.get(R.string.katanb_tu_tip_neutral_place_title),
                            AppText.get(R.string.katanb_tu_tip_neutral_place_body),
                        ),
                    )
                }
                if (state.phase == CatanPhase.TB_FORCED_TRADE && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_forced_trade",
                            AppText.get(R.string.katanb_tu_tip_forced_trade_title),
                            AppText.get(R.string.katanb_tu_tip_forced_trade_body),
                        ),
                    )
                }
                if (TbVariant.TWO_PLAYER in tb.variants && state.phase == CatanPhase.AWAIT_ROLL && tb.twoPlayerRollsLeft == 1 && state.turn == localSeat) {
                    add(
                        Tip(
                            "tip_two_p_second_roll",
                            AppText.get(R.string.katanb_tu_tip_two_p_second_roll_title),
                            AppText.get(R.string.katanb_tu_tip_two_p_second_roll_body),
                        ),
                    )
                }
            }
        }
        return candidates.firstOrNull { it.id !in seenIds }
    }
}

/** Multi-slide pre-game tutorial carousel shown when Tutorial mode is enabled. */
@Composable
fun CatanTutorialIntroDialog(
    options: CatanOptions,
    onOpenRules: () -> Unit,
    onFinish: () -> Unit,
) {
    val slides = remember(options) { CatanTutorial.introSlides(options) }
    var index by remember { mutableIntStateOf(0) }
    val slide = slides[index.coerceIn(0, slides.lastIndex)]
    val isLast = index >= slides.lastIndex

    AlertDialog(
        onDismissRequest = onFinish,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(slide.title)
                LinearProgressIndicator(
                    progress = { (index + 1).toFloat() / slides.size.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(slide.body, style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.katanb_tu_step, index + 1, slides.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onFinish) { Text(stringResource(R.string.katanb_tu_skip)) }
                TextButton(onClick = onOpenRules) { Text(stringResource(R.string.katanb_tu_rules)) }
            }
        },
        confirmButton = {
            if (isLast) {
                TextButton(onClick = onFinish) { Text(stringResource(R.string.katanb_tu_start)) }
            } else {
                TextButton(onClick = { index++ }) { Text(stringResource(R.string.katanb_tu_next)) }
            }
        },
    )
}

/** Floating coach tip anchored inside the board box so surrounding HUD heights never change. */
@Composable
fun CatanTutorialCoachOverlay(
    tip: CatanTutorial.Tip,
    onDismiss: () -> Unit,
    onOpenRules: () -> Unit,
    onDisableTutorial: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .widthIn(max = 380.dp)
            .padding(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.katanb_tu_guide, tip.title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                TextButton(onClick = onDisableTutorial) {
                    Text(stringResource(R.string.katanb_tu_turn_off), style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(
                text = tip.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(onClick = onOpenRules) { Text(stringResource(R.string.katanb_tu_rules)) }
                Spacer(Modifier.widthIn(min = 8.dp))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.katanb_tu_got_it)) }
            }
        }
    }
}
