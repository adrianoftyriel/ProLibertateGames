package org.prolibertate.games.ui.game.starfarers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.game.starfarers.SfBall
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.SfResource
import org.prolibertate.games.game.starfarers.ShipKind
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.stringResource

/**
 * Player summary strip showing VP, hand count, active ships, effective B/C/F stats,
 * Fame Medals, Friendship Markers, and earned Friendship Cards (tap any card for details).
 */
@Composable
fun StarfarersPlayerStrip(
    state: StarfarersState,
    seats: SfSeats,
    modifier: Modifier = Modifier,
    style: StarfarersStyle = LocalStarfarersStyle.current,
    vertical: Boolean = false,
    onPlayerTap: (Int) -> Unit = {},
) {
    val modB = stringResource(Str.sf_mod_short_b)
    val modC = stringResource(Str.sf_mod_short_c)
    val modF = stringResource(Str.sf_mod_short_f)

    val content: @Composable () -> Unit = {
        for (player in state.players) {
            val isTurn = state.turn == player.seat && state.phase != SfPhase.GAME_OVER
            val vp = state.victoryPoints(player.seat)
            val markerCount = state.friendshipMarkers.values.count { it == player.seat }
            val activeShips = state.ships.count { it.owner == player.seat }
            val seatColor = style.seatColor(player.seat)
            val speedBonus = player.effectiveSpeedBonus
            val combatBonus = player.effectiveCombat
            Surface(
                modifier = (if (vertical) Modifier.fillMaxWidth() else Modifier.widthIn(min = 118.dp))
                    .clickable { onPlayerTap(player.seat) },
                shape = RoundedCornerShape(10.dp),
                color = if (isTurn) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                },
                border = if (isTurn) {
                    BorderStroke(1.5.dp, seatColor)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        SfSeatBadge(player.seat, seatColor, style.pieceOutline, size = 14.dp)
                        Text(
                            text = seats.label(player.seat),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isTurn) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = "$vp/${state.options.pointsToWin}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(SfResource.GOODS.iconRes()),
                            contentDescription = stringResource(Str.sf_lbl_hand),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = "${player.handCount}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                        )
                        Icon(
                            painter = painterResource(ShipKind.COLONY.iconRes()),
                            contentDescription = stringResource(Str.sf_lbl_active_ships, activeShips),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = "$activeShips",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                        )
                        Text(
                            text = "$modB$speedBonus $modC$combatBonus $modF${player.freightPods}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (player.fameMedals > 0 || player.famePieces > 0) {
                            Icon(
                                painter = painterResource(StarfarersIcons.medal),
                                contentDescription = stringResource(Str.sf_piece_fame_medal),
                                tint = Color(0xFFFFB300),
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = "${player.fameMedals}${if (player.famePieces > 0) "+${player.famePieces}p" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = Color(0xFFFFB300),
                            )
                        }
                        if (markerCount > 0 || player.friendshipCards.isNotEmpty()) {
                            Icon(
                                painter = painterResource(StarfarersIcons.station),
                                contentDescription = stringResource(Str.sf_alien_friendship_cards),
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = buildString {
                                    if (markerCount > 0) append("${markerCount}★")
                                    if (player.friendshipCards.isNotEmpty()) append("${player.friendshipCards.size}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }
        }
    }

    if (vertical) {
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) { content() }
    }
}

/** Flexible status strip showing dice, mothership balls, Earth/Reserve/Encounter counts, and prompt. */
@Composable
fun StarfarersStatusStrip(
    state: StarfarersState,
    localSeat: Int,
    prompt: String,
    notice: String?,
    onOpenLog: () -> Unit,
    modifier: Modifier = Modifier,
    style: StarfarersStyle = LocalStarfarersStyle.current,
) {
    val earthCount = state.earthSupplyCount(localSeat)
    val decksCd = "${stringResource(Str.sf_piece_supplies_earth)}: $earthCount, " +
        "${stringResource(Str.sf_piece_reserve_pile)}: ${state.reserveCount}, " +
        "${stringResource(Str.sf_enc_title)}: ${state.encounterDeckCount}"

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Dice & mothership balls
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    state.lastDice?.let { roll ->
                        val isSeven = roll.sum == 7
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSeven) Color(0xFFB71C1C) else MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = "${roll.sum}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSeven) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (state.lastBalls.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (b in state.lastBalls) {
                                BallPill(b, style)
                            }
                            if (state.lastTotalSpeed > 0) {
                                Text(
                                    text = "=${state.lastTotalSpeed}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                // Deck counts with clear semantic description + turn number
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.semantics { contentDescription = decksCd },
                ) {
                    Text(
                        text = "E$earthCount · ?${state.reserveCount} · !${state.encounterDeckCount}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(Str.sf_lbl_turn_n, state.turnNumber),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }

                OutlinedButton(
                    onClick = onOpenLog,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(28.dp),
                ) {
                    Text(stringResource(Str.sf_btn_log), style = MaterialTheme.typography.labelSmall)
                }
            }

            Text(
                text = notice ?: prompt,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (notice != null) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Compact strip surfacing [StarfarersState.lastEvent] so outcomes are visible without opening Log. */
@Composable
fun StarfarersEventStrip(
    lastEvent: String,
    onOpenLog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (lastEvent.isBlank()) return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenLog),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.30f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "${stringResource(Str.sf_last_event_label)}:",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 1,
            )
            Text(
                text = lastEvent,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BallPill(ball: SfBall, style: StarfarersStyle) {
    val bg = style.ball[ball] ?: Color.Gray
    val fg = style.ballInk[ball] ?: Color.White
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, style.pieceOutline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = StarfarersText.ballShort(ball),
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

/** Displays the local player's 5 resource counts with crisp vector icons. */
@Composable
fun StarfarersResourceHandBar(
    state: StarfarersState,
    localSeat: Int,
    modifier: Modifier = Modifier,
    style: StarfarersStyle = LocalStarfarersStyle.current,
) {
    val player = state.players.getOrNull(localSeat) ?: return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (res in SfResource.entries) {
            val count = player.countOf(res)
            val color = style.resource[res] ?: Color.Gray
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = color.copy(alpha = if (count > 0) 0.92f else 0.35f),
                border = BorderStroke(1.dp, if (count > 0) Color.White.copy(alpha = 0.35f) else Color.Transparent),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painter = painterResource(res.iconRes()),
                        contentDescription = StarfarersText.resource(res),
                        tint = style.resourceInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = StarfarersText.resourceShort(res),
                        style = MaterialTheme.typography.labelSmall,
                        color = style.resourceInk,
                        maxLines = 1,
                    )
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = style.resourceInk,
                    )
                }
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = "${player.totalHand}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Fixed-height bottom action bar so switching phases or selections never shifts the board.
 * Modal-driven phases (Discard, Steal, Encounter, Trade Reply/Counters) present their own
 * blocking dialogs directly and need no dead buttons here.
 */
@Composable
fun StarfarersActionBar(
    availability: StarfarersInteraction.ActionAvailability,
    placementMode: StarfarersInteraction.BuildPlacementMode?,
    selectedShipId: Int?,
    onRoll: () -> Unit,
    onOpenTrade: () -> Unit,
    onOpenBuild: () -> Unit,
    onCancelPlacement: () -> Unit,
    onStartFlight: () -> Unit,
    onOpenShipActions: () -> Unit,
    onCancelTrade: () -> Unit,
    onEndTurn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (placementMode != null) {
            Text(
                text = stringResource(
                    if (placementMode == StarfarersInteraction.BuildPlacementMode.SPACEPORT) {
                        Str.sf_prompt_upgrade_colony
                    } else {
                        Str.sf_prompt_launch_site
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
            OutlinedButton(onClick = onCancelPlacement) {
                Text(stringResource(Str.sf_btn_cancel))
            }
            return@Row
        }

        if (availability.canRoll) {
            Button(onClick = onRoll) { Text(stringResource(Str.sf_btn_roll)) }
        }
        if (availability.canCancelTrade) {
            OutlinedButton(onClick = onCancelTrade) { Text(stringResource(Str.sf_btn_cancel)) }
        }
        if (availability.canBankTrade || availability.canOfferDomesticTrade) {
            FilledTonalButton(onClick = onOpenTrade) { Text(stringResource(Str.sf_btn_trade)) }
        }
        if (availability.canBuildAnything) {
            FilledTonalButton(onClick = onOpenBuild) { Text(stringResource(Str.sf_btn_build)) }
        }
        if (availability.canStartFlight) {
            Button(onClick = onStartFlight) { Text(stringResource(Str.sf_btn_shake)) }
        }
        if (selectedShipId != null && selectedShipId in availability.activeShipIds) {
            FilledTonalButton(onClick = onOpenShipActions) { Text(stringResource(Str.sf_btn_fly)) }
        }
        if (availability.canEndTurn) {
            Button(onClick = onEndTurn) { Text(stringResource(Str.sf_btn_end_turn)) }
        }
    }
}
