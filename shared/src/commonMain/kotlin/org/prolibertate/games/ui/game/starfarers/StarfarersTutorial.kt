package org.prolibertate.games.ui.game.starfarers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.starfarers.PlanetTokenKind
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.ShipKind
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.LocalAppStrings
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.stringResource

/**
 * Pure, deterministic guided tutorial engine for Starfarers of Katan.
 * Provides a 12-slide pre-game walkthrough ([introSlides]) and contextual
 * one-time coach tips during live play ([contextualTip]), each paired with a
 * [BoardFocus] so the board highlights the exact region being described.
 */
object StarfarersTutorial {

    /** Which region of the galaxy board the guide should highlight. */
    enum class BoardFocus {
        NONE,
        HOME_SYSTEMS,
        DEEP_SPACE,
        ALIEN_OUTPOSTS,
        SHIPS,
        FLIGHT_LANES,
        HAZARDS,
        COLONY_SITES,
        SPACEPORTS,
    }

    data class Slide(
        val id: String,
        val title: String,
        val body: String,
        val focus: BoardFocus = BoardFocus.NONE,
    )

    data class Tip(
        val id: String,
        val title: String,
        val body: String,
        val focus: BoardFocus = BoardFocus.NONE,
    )

    fun introSlides(options: StarfarersOptions): List<Slide> = listOf(
        Slide(
            id = "welcome",
            title = AppText.get(Str.sf_tu_welcome_title),
            body = AppText.get(Str.sf_tu_welcome_body, options.pointsToWin),
            focus = BoardFocus.HOME_SYSTEMS,
        ),
        Slide(
            id = "galaxy",
            title = AppText.get(Str.sf_tu_galaxy_title),
            body = AppText.get(Str.sf_tu_galaxy_body),
            focus = BoardFocus.DEEP_SPACE,
        ),
        Slide(
            id = "production",
            title = AppText.get(Str.sf_tu_production_title),
            body = AppText.get(Str.sf_tu_production_body),
            focus = BoardFocus.HOME_SYSTEMS,
        ),
        Slide(
            id = "seven",
            title = AppText.get(Str.sf_tu_seven_title),
            body = AppText.get(Str.sf_tu_seven_body),
            focus = BoardFocus.NONE,
        ),
        Slide(
            id = "build",
            title = AppText.get(Str.sf_tu_build_title),
            body = AppText.get(Str.sf_tu_build_body),
            focus = BoardFocus.SPACEPORTS,
        ),
        Slide(
            id = "flight",
            title = AppText.get(Str.sf_tu_flight_title),
            body = AppText.get(Str.sf_tu_flight_body),
            focus = BoardFocus.FLIGHT_LANES,
        ),
        Slide(
            id = "explore",
            title = AppText.get(Str.sf_tu_explore_title),
            body = AppText.get(Str.sf_tu_explore_body),
            focus = BoardFocus.COLONY_SITES,
        ),
        Slide(
            id = "aliens",
            title = AppText.get(Str.sf_tu_aliens_title),
            body = AppText.get(Str.sf_tu_aliens_body),
            focus = BoardFocus.ALIEN_OUTPOSTS,
        ),
        Slide(
            id = "encounters",
            title = AppText.get(Str.sf_tu_encounters_title),
            body = AppText.get(Str.sf_tu_encounters_body),
            focus = BoardFocus.SHIPS,
        ),
        Slide(
            id = "medals",
            title = AppText.get(Str.sf_tu_medals_title),
            body = AppText.get(Str.sf_tu_medals_body),
            focus = BoardFocus.HAZARDS,
        ),
        Slide(
            id = "trade",
            title = AppText.get(Str.sf_tu_trade_title),
            body = AppText.get(Str.sf_tu_trade_body),
            focus = BoardFocus.ALIEN_OUTPOSTS,
        ),
        Slide(
            id = "win",
            title = AppText.get(Str.sf_tu_win_title, options.pointsToWin),
            body = AppText.get(Str.sf_tu_win_body, options.pointsToWin),
            focus = BoardFocus.NONE,
        ),
    )

    fun contextualTip(state: StarfarersState, localSeat: Int, seenIds: Set<String>): Tip? {
        if (state.phase == SfPhase.GAME_OVER) return null
        val player = state.players.getOrNull(localSeat) ?: return null
        val myTurn = state.turn == localSeat
        val myVp = state.victoryPoints(localSeat)
        val hasPirateRevealed = state.board.planets.any { !it.faceDown && it.tokenKind == PlanetTokenKind.PIRATE_BASE }
        val hasIceRevealed = state.board.planets.any { !it.faceDown && it.tokenKind == PlanetTokenKind.ICE_PLANET }
        val hasTradeShip = state.ships.any { it.owner == localSeat && it.kind == ShipKind.TRADE }

        val candidates = buildList {
            if (myVp >= state.options.pointsToWin - 3 && myTurn) {
                add(
                    Tip(
                        "tip_near_win",
                        AppText.get(Str.sf_tu_tip_near_win_title),
                        AppText.get(Str.sf_tu_tip_near_win_body, state.options.pointsToWin),
                        BoardFocus.COLONY_SITES,
                    ),
                )
            }
            if (state.phase == SfPhase.DISCARDING || state.phase == SfPhase.STEAL) {
                add(
                    Tip(
                        "tip_seven",
                        AppText.get(Str.sf_tu_tip_seven_title),
                        AppText.get(Str.sf_tu_tip_seven_body),
                        BoardFocus.NONE,
                    ),
                )
            }
            if (state.phase == SfPhase.AWAIT_ROLL && myTurn) {
                add(
                    Tip(
                        "tip_roll",
                        AppText.get(Str.sf_tu_tip_roll_title),
                        AppText.get(Str.sf_tu_tip_roll_body),
                        BoardFocus.HOME_SYSTEMS,
                    ),
                )
            }
            if (state.phase == SfPhase.TRADE_BUILD && myTurn) {
                if (state.turnNumber <= 2 && state.lastDice != null && state.earthSupplyCount(localSeat) > 0) {
                    add(
                        Tip(
                            "tip_supplies_earth",
                            AppText.get(Str.sf_tu_tip_supplies_earth_title),
                            AppText.get(Str.sf_tu_tip_supplies_earth_body),
                            BoardFocus.HOME_SYSTEMS,
                        ),
                    )
                }
                add(
                    Tip(
                        "tip_trade_build",
                        AppText.get(Str.sf_tu_tip_trade_build_title),
                        AppText.get(Str.sf_tu_tip_trade_build_body),
                        BoardFocus.SPACEPORTS,
                    ),
                )
                add(
                    Tip(
                        "tip_flight_shake",
                        AppText.get(Str.sf_tu_tip_flight_shake_title),
                        AppText.get(Str.sf_tu_tip_flight_shake_body),
                        BoardFocus.SHIPS,
                    ),
                )
            }
            if (state.phase == SfPhase.ENCOUNTER && myTurn) {
                add(
                    Tip(
                        "tip_encounter",
                        AppText.get(Str.sf_tu_tip_encounter_title),
                        AppText.get(Str.sf_tu_tip_encounter_body),
                        BoardFocus.SHIPS,
                    ),
                )
            }
            if (state.phase == SfPhase.FLIGHT && myTurn) {
                add(
                    Tip(
                        "tip_flight_move",
                        AppText.get(Str.sf_tu_tip_flight_move_title),
                        AppText.get(Str.sf_tu_tip_flight_move_body),
                        BoardFocus.FLIGHT_LANES,
                    ),
                )
            }
            if (hasPirateRevealed) {
                add(
                    Tip(
                        "tip_pirate",
                        AppText.get(Str.sf_tu_tip_pirate_title),
                        AppText.get(Str.sf_tu_tip_pirate_body),
                        BoardFocus.HAZARDS,
                    ),
                )
            }
            if (hasIceRevealed) {
                add(
                    Tip(
                        "tip_ice",
                        AppText.get(Str.sf_tu_tip_ice_title),
                        AppText.get(Str.sf_tu_tip_ice_body),
                        BoardFocus.HAZARDS,
                    ),
                )
            }
            if (hasTradeShip || (myTurn && player.freightPods >= 1)) {
                add(
                    Tip(
                        "tip_alien_dock",
                        AppText.get(Str.sf_tu_tip_alien_dock_title),
                        AppText.get(Str.sf_tu_tip_alien_dock_body),
                        BoardFocus.ALIEN_OUTPOSTS,
                    ),
                )
            }
            if (player.fameMedals > 0 || player.famePieces > 0) {
                add(
                    Tip(
                        "tip_medal",
                        AppText.get(Str.sf_tu_tip_medal_title),
                        AppText.get(Str.sf_tu_tip_medal_body),
                        BoardFocus.HAZARDS,
                    ),
                )
            }
        }
        return candidates.firstOrNull { it.id !in seenIds }
    }
}

/**
 * Floating intro walkthrough card anchored over the bottom of the board so the
 * highlighted galaxy region remains fully visible above it while stepping through slides.
 */
@Composable
fun StarfarersTutorialIntroDialog(
    options: StarfarersOptions,
    onOpenRules: () -> Unit,
    onFinish: () -> Unit,
    onFocusChange: (StarfarersTutorial.BoardFocus) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val slides = remember(options, strings) { StarfarersTutorial.introSlides(options) }
    var index by remember { mutableIntStateOf(0) }
    val slide = slides[index.coerceIn(0, slides.lastIndex)]
    val isLast = index >= slides.lastIndex

    LaunchedEffect(slide.focus) {
        onFocusChange(slide.focus)
    }

    Card(
        modifier = modifier
            .widthIn(max = 460.dp)
            .padding(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LinearProgressIndicator(
                progress = { (index + 1).toFloat() / slides.size.toFloat() },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = slide.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(Str.sf_tu_step, index + 1, slides.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                )
            }
            Text(
                text = slide.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (index > 0) {
                        TextButton(onClick = { index-- }) { Text(stringResource(Str.sf_tu_back)) }
                    } else {
                        TextButton(onClick = onFinish) { Text(stringResource(Str.sf_tu_skip)) }
                    }
                    TextButton(onClick = onOpenRules) { Text(stringResource(Str.sf_tu_rules)) }
                }
                if (isLast) {
                    TextButton(onClick = onFinish) { Text(stringResource(Str.sf_tu_start)) }
                } else {
                    TextButton(onClick = { index++ }) { Text(stringResource(Str.sf_tu_next)) }
                }
            }
        }
    }
}

/** Floating coach tip anchored inside the board box so surrounding HUD heights never shift. */
@Composable
fun StarfarersTutorialCoachOverlay(
    tip: StarfarersTutorial.Tip,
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
                    text = stringResource(Str.sf_tu_guide, tip.title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDisableTutorial) {
                    Text(stringResource(Str.sf_tu_turn_off), style = MaterialTheme.typography.labelSmall)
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
                OutlinedButton(onClick = onOpenRules) { Text(stringResource(Str.sf_tu_rules)) }
                Spacer(Modifier.widthIn(min = 8.dp))
                TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_tu_got_it)) }
            }
        }
    }
}
