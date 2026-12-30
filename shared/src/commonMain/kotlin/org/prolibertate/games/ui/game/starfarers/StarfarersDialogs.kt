package org.prolibertate.games.ui.game.starfarers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.game.starfarers.AlienCiv
import org.prolibertate.games.game.starfarers.EncounterCategory
import org.prolibertate.games.game.starfarers.PlanetTokenKind
import org.prolibertate.games.game.starfarers.SF_MAX_BOOSTERS
import org.prolibertate.games.game.starfarers.SF_MAX_CANNONS
import org.prolibertate.games.game.starfarers.SF_MAX_FREIGHT_PODS
import org.prolibertate.games.game.starfarers.SF_MAX_SPACEPORTS
import org.prolibertate.games.game.starfarers.SF_PIECES_PER_MEDAL
import org.prolibertate.games.game.starfarers.SF_SUPPLY_PER_RESOURCE
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.SfResource
import org.prolibertate.games.game.starfarers.SfShip
import org.prolibertate.games.game.starfarers.ShipKind
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.game.starfarers.UpgradeKind
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.ui.LocalEndGameHandle

// ---------------------------------------------------------------------------
// Shared Resource Counter Chip (comfortable >= 40dp touch targets)
// ---------------------------------------------------------------------------

@Composable
private fun SfResourceCounter(
    resource: SfResource,
    count: Int,
    max: Int,
    onChange: (Int) -> Unit,
    style: StarfarersStyle = LocalStarfarersStyle.current,
) {
    val color = style.resource[resource] ?: Color.Gray
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = color.copy(alpha = if (max > 0 || count > 0) 0.92f else 0.35f),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    painter = painterResource(resource.iconRes()),
                    contentDescription = StarfarersText.resource(resource),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = StarfarersText.resourceShort(resource),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(
                onClick = { onChange((count - 1).coerceAtLeast(0)) },
                enabled = count > 0,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(40.dp).height(40.dp),
            ) { Text("−") }
            OutlinedButton(
                onClick = { onChange((count + 1).coerceAtMost(max)) },
                enabled = count < max,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(40.dp).height(40.dp),
            ) { Text("+") }
        }
    }
}

// ---------------------------------------------------------------------------
// Player Detail & Friendship Cards Inspector
// ---------------------------------------------------------------------------

@Composable
fun StarfarersPlayerInfoDialog(
    state: StarfarersState,
    seat: Int,
    seats: SfSeats,
    onDismiss: () -> Unit,
    style: StarfarersStyle = LocalStarfarersStyle.current,
) {
    val player = state.players.getOrNull(seat) ?: return
    val vp = state.victoryPoints(seat)
    val markers = AlienCiv.entries.filter { state.friendshipMarkers[it] == seat }
    val looseVp = player.famePieces / SF_PIECES_PER_MEDAL

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SfSeatBadge(seat, style.seatColor(seat), style.pieceOutline, size = 20.dp)
                Text(seats.fullName(seat), fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(Str.sf_lbl_vp_count, vp, state.options.pointsToWin),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(Str.sf_mod_mothership), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${stringResource(Str.sf_mod_booster)}: ${player.boosters}/$SF_MAX_BOOSTERS " +
                                "(+${player.speedBonusFromCards} = +${player.effectiveSpeedBonus})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "${stringResource(Str.sf_mod_cannon)}: ${player.cannons}/$SF_MAX_CANNONS " +
                                "(+${player.combatBonusFromCards} = ${player.effectiveCombat})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "${stringResource(Str.sf_mod_freight_pod)}: ${player.freightPods}/$SF_MAX_FREIGHT_PODS",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(Str.sf_vp_colonies, player.colonies.size) + " · " +
                                stringResource(Str.sf_vp_spaceports, player.spaceports.size),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            "${StarfarersText.medalsPlural(player.fameMedals)} · " +
                                stringResource(Str.sf_vp_loose_medals, player.famePieces, looseVp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                if (markers.isNotEmpty()) {
                    Text(stringResource(Str.sf_alien_friendship_markers), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    for (civ in markers) {
                        Text(
                            "• ${StarfarersText.alien(civ)} (${stringResource(Str.sf_alien_marker_vp)})",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Text(stringResource(Str.sf_alien_friendship_cards), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (player.friendshipCards.isEmpty()) {
                    Text(stringResource(Str.sf_lbl_none), style = MaterialTheme.typography.bodySmall)
                } else {
                    for (card in player.friendshipCards) {
                        val civColor = style.alien[card.civ] ?: MaterialTheme.colorScheme.primary
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = civColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, civColor.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${StarfarersText.alien(card.civ)} · ${card.title}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(card.description, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_btn_close)) }
        },
    )
}

// ---------------------------------------------------------------------------
// Discard Picker (exact quota on rolling 7)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarfarersDiscardDialog(
    state: StarfarersState,
    localSeat: Int,
    onConfirm: (SfMove.DiscardResources) -> Unit,
) {
    val player = state.players.getOrNull(localSeat) ?: return
    val needed = state.pendingDiscards[localSeat] ?: return
    val chosen = remember(needed, state.turnNumber) {
        mutableStateMapOf<SfResource, Int>().apply {
            SfResource.entries.forEach { this[it] = 0 }
        }
    }
    val totalChosen = chosen.values.sum()

    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(Str.sf_phase_discard)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = StarfarersText.discardIntro(needed, totalChosen),
                    style = MaterialTheme.typography.bodySmall,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (res in SfResource.entries) {
                        val owned = player.countOf(res)
                        val cur = chosen[res] ?: 0
                        val canAdd = owned.coerceAtMost(cur + (needed - totalChosen))
                        SfResourceCounter(
                            resource = res,
                            count = cur,
                            max = canAdd,
                            onChange = { chosen[res] = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = totalChosen == needed,
                onClick = {
                    onConfirm(SfMove.DiscardResources(chosen.filterValues { it > 0 }))
                },
            ) {
                Text(StarfarersText.discardConfirm(needed))
            }
        },
    )
}

// ---------------------------------------------------------------------------
// Steal Target Picker
// ---------------------------------------------------------------------------

@Composable
fun StarfarersStealDialog(
    state: StarfarersState,
    seats: SfSeats,
    targets: List<SfMove.StealResource>,
    onSteal: (SfMove.StealResource) -> Unit,
    style: StarfarersStyle = LocalStarfarersStyle.current,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(Str.sf_phase_steal)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Str.sf_prompt_steal), style = MaterialTheme.typography.bodySmall)
                for (move in targets) {
                    val target = state.players.getOrNull(move.targetSeat) ?: continue
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSteal(move) },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SfSeatBadge(move.targetSeat, style.seatColor(move.targetSeat), style.pieceOutline, size = 18.dp)
                            Text(seats.fullName(move.targetSeat), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Text(StarfarersText.cardsPlural(target.handCount), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}

// ---------------------------------------------------------------------------
// Bank & Domestic Trade Dialog
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarfarersTradeDialog(
    state: StarfarersState,
    localSeat: Int,
    seats: SfSeats,
    legal: List<SfMove>,
    onSubmit: (SfMove) -> Unit,
    onDismiss: () -> Unit,
) {
    val player = state.players.getOrNull(localSeat) ?: return
    val bankGives = remember(legal) { StarfarersInteraction.legalBankGives(legal) }
    var tab by remember { mutableStateOf(if (bankGives.isNotEmpty()) 0 else 1) }

    var selectedGive by remember(bankGives) { mutableStateOf(bankGives.firstOrNull()) }
    val validBankTrades = selectedGive?.let { StarfarersInteraction.bankTradesFrom(legal, it) }.orEmpty()

    val offerGive = remember { mutableStateMapOf<SfResource, Int>() }
    val offerWant = remember { mutableStateMapOf<SfResource, Int>() }
    var targetSeat by remember { mutableStateOf<Int?>(null) }

    val giveSum = offerGive.values.sum()
    val wantSum = offerWant.values.sum()
    val overlap = offerGive.any { (r, n) -> n > 0 && (offerWant[r] ?: 0) > 0 }
    val offerMove = SfMove.OfferTrade(
        give = offerGive.filterValues { it > 0 },
        want = offerWant.filterValues { it > 0 },
        targetSeat = targetSeat,
    )
    val canSendOffer = giveSum > 0 && wantSum > 0 && !overlap && StarfarersRules.isLegalMove(state, localSeat, offerMove)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Str.sf_trade_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        label = { Text(stringResource(Str.sf_trade_bank_tab)) },
                    )
                    FilterChip(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        label = { Text(stringResource(Str.sf_trade_players_tab)) },
                    )
                }

                if (tab == 0) {
                    if (bankGives.isEmpty()) {
                        Text(stringResource(Str.sf_trade_bank_unavailable), style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text(stringResource(Str.sf_trade_give), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (res in bankGives) {
                                val ratio = player.bankTradeRatio(res)
                                FilterChip(
                                    selected = selectedGive == res,
                                    onClick = { selectedGive = res },
                                    label = { Text("${StarfarersText.resourceShort(res)} (${ratio}:1)") },
                                )
                            }
                        }
                        if (selectedGive != null) {
                            Text(stringResource(Str.sf_trade_get), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (trade in validBankTrades) {
                                    FilledTonalButton(onClick = { onSubmit(trade) }) {
                                        Icon(painterResource(trade.receive.iconRes()), contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(StarfarersText.resourceShort(trade.receive))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(stringResource(Str.sf_trade_give), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (res in SfResource.entries) {
                            SfResourceCounter(
                                resource = res,
                                count = offerGive[res] ?: 0,
                                max = player.countOf(res),
                                onChange = { offerGive[res] = it },
                            )
                        }
                    }
                    Text(stringResource(Str.sf_trade_get), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (res in SfResource.entries) {
                            SfResourceCounter(
                                resource = res,
                                count = offerWant[res] ?: 0,
                                max = SF_SUPPLY_PER_RESOURCE,
                                onChange = { offerWant[res] = it },
                            )
                        }
                    }
                    Text(stringResource(Str.sf_trade_offer_to), style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = targetSeat == null,
                            onClick = { targetSeat = null },
                            label = { Text(stringResource(Str.sf_trade_table)) },
                        )
                        for (p in state.players) {
                            if (p.seat == localSeat) continue
                            FilterChip(
                                selected = targetSeat == p.seat,
                                onClick = { targetSeat = p.seat },
                                label = { Text(seats.label(p.seat)) },
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_btn_close)) }
        },
        confirmButton = {
            if (tab == 1) {
                Button(
                    enabled = canSendOffer,
                    onClick = { onSubmit(offerMove) },
                ) {
                    Text(stringResource(Str.sf_trade_send_offer))
                }
            }
        },
    )
}

/** Reply / Counter dialog keyed on [offer] so stale counter selections never carry over. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarfarersTradeReplyDialog(
    state: StarfarersState,
    localSeat: Int,
    seats: SfSeats,
    legal: List<SfMove>,
    onSubmit: (SfMove) -> Unit,
) {
    val offer = state.tradeOffer ?: return
    val player = state.players.getOrNull(localSeat) ?: return
    var countering by remember(offer) { mutableStateOf(false) }
    val cGive = remember(offer) { mutableStateMapOf<SfResource, Int>() }
    val cWant = remember(offer) { mutableStateMapOf<SfResource, Int>() }
    val canAccept = legal.any { it is SfMove.AcceptTrade }
    val counterMove = SfMove.CounterTrade(cGive.filterValues { it > 0 }, cWant.filterValues { it > 0 })
    val canCounter = cGive.values.sum() > 0 && cWant.values.sum() > 0 &&
        cGive.none { (r, n) -> n > 0 && (cWant[r] ?: 0) > 0 } &&
        StarfarersRules.isLegalMove(state, localSeat, counterMove)

    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(Str.sf_trade_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(
                        Str.sf_trade_offer_summary_you,
                        seats.label(offer.fromSeat),
                        StarfarersText.formatResourceMap(offer.give),
                        StarfarersText.formatResourceMap(offer.want),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (countering) {
                    HorizontalDivider()
                    Text(stringResource(Str.sf_trade_give), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (res in SfResource.entries) {
                            SfResourceCounter(res, cGive[res] ?: 0, player.countOf(res), { cGive[res] = it })
                        }
                    }
                    Text(stringResource(Str.sf_trade_get), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (res in SfResource.entries) {
                            SfResourceCounter(res, cWant[res] ?: 0, SF_SUPPLY_PER_RESOURCE, { cWant[res] = it })
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onSubmit(SfMove.DeclineTrade) }) {
                    Text(stringResource(Str.sf_btn_decline))
                }
                TextButton(onClick = { countering = !countering }) {
                    Text(stringResource(Str.sf_btn_counter))
                }
            }
        },
        confirmButton = {
            if (countering) {
                Button(enabled = canCounter, onClick = { onSubmit(counterMove) }) {
                    Text(stringResource(Str.sf_btn_send_counter))
                }
            } else {
                Button(enabled = canAccept, onClick = { onSubmit(SfMove.AcceptTrade) }) {
                    Text(stringResource(Str.sf_btn_accept))
                }
            }
        },
    )
}

/** Counter-offer selection dialog for the active player. */
@Composable
fun StarfarersTradeCountersDialog(
    state: StarfarersState,
    seats: SfSeats,
    legal: List<SfMove>,
    onSubmit: (SfMove) -> Unit,
) {
    val accepts = StarfarersInteraction.acceptCounters(legal)
    AlertDialog(
        onDismissRequest = { onSubmit(SfMove.CancelTrade) },
        title = { Text(stringResource(Str.sf_trade_counter_offers)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (accepts.isEmpty()) {
                    Text(stringResource(Str.sf_trade_counters_unmet), style = MaterialTheme.typography.bodySmall)
                }
                for (move in accepts) {
                    val counter = state.tradeCounters[move.fromSeat] ?: continue
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSubmit(move) },
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = stringResource(
                                    Str.sf_trade_counter_summary,
                                    seats.label(move.fromSeat),
                                    StarfarersText.formatResourceMap(counter.give),
                                    StarfarersText.formatResourceMap(counter.want),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(SfMove.CancelTrade) }) { Text(stringResource(Str.sf_btn_cancel)) }
        },
    )
}

// ---------------------------------------------------------------------------
// Build & Mothership Upgrade Dialog
// ---------------------------------------------------------------------------

@Composable
fun StarfarersBuildDialog(
    state: StarfarersState,
    localSeat: Int,
    availability: StarfarersInteraction.ActionAvailability,
    legal: List<SfMove>,
    onStartPlacement: (StarfarersInteraction.BuildPlacementMode) -> Unit,
    onSubmit: (SfMove) -> Unit,
    onDismiss: () -> Unit,
) {
    val player = state.players.getOrNull(localSeat) ?: return
    val freeTransporters = state.freeTransporters(localSeat)
    val colonyReason = when {
        availability.canBuildColonyShip -> null
        freeTransporters == 0 -> stringResource(Str.sf_build_need_transporter)
        state.freeColonies(localSeat) == 0 -> stringResource(Str.sf_build_cap_reached)
        player.spaceports.isEmpty() -> stringResource(Str.sf_build_need_spaceport)
        else -> null
    }
    val tradeReason = when {
        availability.canBuildTradeShip -> null
        freeTransporters == 0 -> stringResource(Str.sf_build_need_transporter)
        state.freeStations(localSeat) == 0 -> stringResource(Str.sf_build_cap_reached)
        player.spaceports.isEmpty() -> stringResource(Str.sf_build_need_spaceport)
        else -> null
    }
    val spaceportReason = when {
        availability.canBuildSpaceport -> null
        player.spaceports.size >= SF_MAX_SPACEPORTS -> stringResource(Str.sf_build_cap_reached)
        player.colonies.isEmpty() -> stringResource(Str.sf_build_need_colony)
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Str.sf_btn_build)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BuildOptionRow(
                    icon = ShipKind.COLONY.iconRes(),
                    title = stringResource(Str.sf_piece_colony_ship),
                    cost = stringResource(Str.sf_build_colony_ship_cost),
                    detail = colonyReason ?: stringResource(Str.sf_lbl_active_ships, state.shipsOf(localSeat).size),
                    enabled = availability.canBuildColonyShip,
                    onClick = {
                        val spawns = legal.filterIsInstance<SfMove.BuildColonyShip>()
                        if (spawns.size == 1) onSubmit(spawns.first())
                        else onStartPlacement(StarfarersInteraction.BuildPlacementMode.COLONY_SHIP)
                    },
                )
                BuildOptionRow(
                    icon = ShipKind.TRADE.iconRes(),
                    title = stringResource(Str.sf_piece_trade_ship),
                    cost = stringResource(Str.sf_build_trade_ship_cost),
                    detail = tradeReason ?: stringResource(Str.sf_lbl_active_ships, state.shipsOf(localSeat).size),
                    enabled = availability.canBuildTradeShip,
                    onClick = {
                        val spawns = legal.filterIsInstance<SfMove.BuildTradeShip>()
                        if (spawns.size == 1) onSubmit(spawns.first())
                        else onStartPlacement(StarfarersInteraction.BuildPlacementMode.TRADE_SHIP)
                    },
                )
                BuildOptionRow(
                    icon = StarfarersIcons.spaceport,
                    title = "${stringResource(Str.sf_piece_spaceport)} (${player.spaceports.size}/$SF_MAX_SPACEPORTS)",
                    cost = stringResource(Str.sf_build_spaceport_cost),
                    detail = spaceportReason ?: stringResource(Str.sf_lbl_owned, player.spaceports.size),
                    enabled = availability.canBuildSpaceport,
                    onClick = {
                        val ports = legal.filterIsInstance<SfMove.BuildSpaceport>()
                        if (ports.size == 1) onSubmit(ports.first())
                        else onStartPlacement(StarfarersInteraction.BuildPlacementMode.SPACEPORT)
                    },
                )
                HorizontalDivider()
                Text(
                    text = stringResource(Str.sf_mod_mothership),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                val caps = mapOf(
                    UpgradeKind.BOOSTER to (player.boosters to SF_MAX_BOOSTERS),
                    UpgradeKind.CANNON to (player.cannons to SF_MAX_CANNONS),
                    UpgradeKind.FREIGHT_POD to (player.freightPods to SF_MAX_FREIGHT_PODS),
                )
                for (kind in UpgradeKind.entries) {
                    val (owned, max) = caps.getValue(kind)
                    val atCap = owned >= max
                    BuildOptionRow(
                        icon = kind.iconRes(),
                        title = "${StarfarersText.upgrade(kind)} ($owned/$max)",
                        cost = StarfarersText.upgradeCost(kind),
                        detail = if (atCap) stringResource(Str.sf_build_cap_reached) else StarfarersText.upgradeDesc(kind),
                        enabled = kind in availability.availableUpgrades,
                        onClick = { onSubmit(SfMove.BuildUpgrade(kind)) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_btn_close)) }
        },
    )
}

@Composable
private fun BuildOptionRow(
    icon: DrawableResource,
    title: String,
    cost: String,
    detail: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = BorderStroke(1.dp, if (enabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = title,
                tint = if (enabled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(26.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(cost, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Encounter Card Dialog
// ---------------------------------------------------------------------------

@Composable
fun StarfarersEncounterDialog(
    state: StarfarersState,
    choices: List<SfMove.EncounterChoice>,
    onChoose: (SfMove.EncounterChoice) -> Unit,
) {
    val enc = state.activeEncounter ?: return
    AlertDialog(
        onDismissRequest = {},
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(StarfarersIcons.encounter), contentDescription = null, modifier = Modifier.size(24.dp))
                Column {
                    Text(enc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        StarfarersText.encounterCategory(enc.category),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(enc.prompt, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Str.sf_enc_choose_option), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                for (move in choices) {
                    val label = enc.choices.getOrElse(move.choiceIndex) {
                        stringResource(Str.sf_option_fallback, move.choiceIndex + 1)
                    }
                    Button(
                        onClick = { onChoose(move) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(label)
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** Popup displaying the outcome of a resolved Encounter Card before continuing to Flight. */
@Composable
fun StarfarersEncounterResultDialog(
    title: String,
    category: EncounterCategory,
    choiceLabel: String,
    outcomeMessage: String,
    flightSpeed: Int?,
    onContinue: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(StarfarersIcons.encounter), contentDescription = null, modifier = Modifier.size(24.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        StarfarersText.encounterCategory(category),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (choiceLabel.isNotBlank()) {
                    Text(
                        text = "Choice: $choiceLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(outcomeMessage, style = MaterialTheme.typography.bodyMedium)
                if (flightSpeed != null && flightSpeed > 0) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                    ) {
                        Text(
                            text = "Flight speed this turn: $flightSpeed MP per ship",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onContinue) { Text("Continue") }
        },
    )
}

// ---------------------------------------------------------------------------
// Ship Action Dialog (Move / ResolveHazard / LandColony / LandTrade)
// ---------------------------------------------------------------------------

@Composable
fun StarfarersShipActionDialog(
    state: StarfarersState,
    ship: SfShip,
    actions: StarfarersInteraction.ShipActionSet,
    onSubmit: (SfMove) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(ship.kind.iconRes()), contentDescription = null, modifier = Modifier.size(22.dp))
                Text("${StarfarersText.shipKind(ship.kind)} #${ship.id}")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Str.sf_lbl_ship_mp, ship.mpLeft), style = MaterialTheme.typography.labelMedium)

                actions.landColony?.let { move ->
                    Button(onClick = { onSubmit(move) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(painterResource(StarfarersIcons.colony), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Str.sf_btn_found_colony))
                    }
                }

                actions.landTrade?.let { move ->
                    val need = StarfarersInteraction.requiredPodsToDock(state, move.outpostCiv)
                    val podsLabel = stringResource(Str.sf_dock_pods_fmt, need)
                    Button(onClick = { onSubmit(move) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(painterResource(StarfarersIcons.station), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${stringResource(Str.sf_btn_dock)} · ${StarfarersText.alien(move.outpostCiv)} ($podsLabel)")
                    }
                }

                for (haz in actions.hazards) {
                    val planet = state.board.planets.getOrNull(haz.planetId) ?: continue
                    val isPirate = planet.tokenKind == PlanetTokenKind.PIRATE_BASE
                    val player = state.players[ship.owner]
                    val label = if (isPirate) {
                        val combat = player.effectiveCombat
                        val status = if (combat < planet.challengeThreshold) {
                            stringResource(Str.sf_combat_risk_fmt, combat, planet.challengeThreshold)
                        } else {
                            "$combat/${planet.challengeThreshold}"
                        }
                        "${stringResource(Str.sf_btn_clear_pirate)} ($status)"
                    } else {
                        "${stringResource(Str.sf_btn_clear_ice)} (${player.freightPods}/${planet.challengeThreshold})"
                    }
                    Button(onClick = { onSubmit(haz) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(
                            painterResource(if (isPirate) StarfarersIcons.pirate else StarfarersIcons.ice),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(label)
                    }
                }

                if (actions.moves.isNotEmpty()) {
                    Text(
                        text = stringResource(Str.sf_prompt_flight_move),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_btn_close)) }
        },
    )
}

// ---------------------------------------------------------------------------
// Game Over VP Breakdown, Table Log, End Game Confirm, Abandoned
// ---------------------------------------------------------------------------

@Composable
fun StarfarersGameOverDialog(
    state: StarfarersState,
    seats: SfSeats,
    onExit: () -> Unit,
    onLook: () -> Unit,
) {
    val ranked = state.players.sortedByDescending { state.victoryPoints(it.seat) }
    AlertDialog(
        onDismissRequest = onLook,
        title = { Text(StarfarersText.winnerHeadline(state, seats)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (p in ranked) {
                    val vp = state.victoryPoints(p.seat)
                    val markers = state.friendshipMarkers.values.count { it == p.seat }
                    val looseVp = p.famePieces / SF_PIECES_PER_MEDAL
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                stringResource(Str.sf_vp_line, seats.fullName(p.seat), vp),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(stringResource(Str.sf_vp_colonies, p.colonies.size), style = MaterialTheme.typography.labelSmall)
                            Text(stringResource(Str.sf_vp_spaceports, p.spaceports.size), style = MaterialTheme.typography.labelSmall)
                            if (markers > 0) {
                                Text(stringResource(Str.sf_vp_friendship_markers, markers), style = MaterialTheme.typography.labelSmall)
                            }
                            if (p.fameMedals > 0) {
                                Text(
                                    "${stringResource(Str.sf_piece_fame_medal)}: ${StarfarersText.medalsPlural(p.fameMedals)} (${p.fameMedals} VP)",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                            if (p.famePieces > 0) {
                                Text(stringResource(Str.sf_vp_loose_medals, p.famePieces, looseVp), style = MaterialTheme.typography.labelSmall)
                            }
                            if (p.totalStations > 0) {
                                Text(stringResource(Str.sf_vp_trade_stations, p.totalStations), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onExit) { Text(stringResource(Str.sf_btn_leave)) }
        },
        dismissButton = {
            TextButton(onClick = onLook) { Text(stringResource(Str.sf_btn_look_board)) }
        },
    )
}

@Composable
fun StarfarersLogDialog(
    log: List<String>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Str.sf_btn_log)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (log.isEmpty()) {
                    Text(stringResource(Str.sf_lbl_none), style = MaterialTheme.typography.bodySmall)
                } else {
                    for (entry in log.asReversed()) {
                        Text("• $entry", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Str.sf_btn_close)) }
        },
    )
}

@Composable
fun StarfarersEndGameDialog(
    onEnd: () -> Unit,
    onKeepPlaying: () -> Unit,
    isGameOver: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = {
            Text(
                stringResource(if (isGameOver) Str.sf_lbl_game_over else Str.sf_lbl_end_game_title),
            )
        },
        text = {
            Text(
                stringResource(if (isGameOver) Str.sf_end_game_over_msg else Str.sf_lbl_end_game_body),
            )
        },
        confirmButton = {
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) {
                Text(stringResource(if (isGameOver) Str.sf_btn_leave else Str.sf_btn_end_game))
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepPlaying) {
                Text(stringResource(if (isGameOver) Str.sf_btn_look_board else Str.sf_btn_keep_playing))
            }
        },
    )
}

@Composable
fun StarfarersAbandonedDialog(
    notice: String,
    onExit: () -> Unit,
    onStay: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(Str.sf_lbl_game_ended)) },
        text = { Text(notice) },
        confirmButton = {
            TextButton(onClick = onExit) { Text(stringResource(Str.sf_btn_leave)) }
        },
        dismissButton = {
            TextButton(onClick = onStay) { Text(stringResource(Str.sf_btn_look_board)) }
        },
    )
}

// ---------------------------------------------------------------------------
// Legend: Icons, Board Markers & Building Resource Costs
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StarfarersLegendDialog(
    onDismiss: () -> Unit,
    style: StarfarersStyle = LocalStarfarersStyle.current,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Legend & Building Costs", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Resources", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (res in SfResource.entries) {
                        val color = style.resource[res] ?: Color.Gray
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = color.copy(alpha = 0.92f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    painter = painterResource(res.iconRes()),
                                    contentDescription = StarfarersText.resource(res),
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "${StarfarersText.resourceAbbr(res)} · ${StarfarersText.resource(res)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Building Costs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LegendCostRow("Colony Ship (1 VP site)", "Needs 1 Colony + 1 Transporter", StarfarersRules.COLONY_SHIP_COST, ShipKind.COLONY.iconRes(), style)
                LegendCostRow("Trade Ship (Outpost)", "Needs 1 Trade Station + 1 Transporter", StarfarersRules.TRADE_SHIP_COST, ShipKind.TRADE.iconRes(), style)
                LegendCostRow("Spaceport (2 VP total)", "Upgrades an existing Colony", StarfarersRules.SPACEPORT_COST, StarfarersIcons.spaceport, style)
                LegendCostRow("Booster (max $SF_MAX_BOOSTERS)", "+1 flight speed per ship", StarfarersRules.BOOSTER_COST, StarfarersIcons.booster, style)
                LegendCostRow("Cannon (max $SF_MAX_CANNONS)", "+1 combat vs Pirates / Encounters", StarfarersRules.CANNON_COST, StarfarersIcons.cannon, style)
                LegendCostRow("Freight Pod (max $SF_MAX_FREIGHT_PODS)", "Ice Planets & Alien Outpost docking", StarfarersRules.FREIGHT_POD_COST, StarfarersIcons.freight, style)

                HorizontalDivider()
                Text("Board Icons & Tokens", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                LegendBullet("Hollow ring between worlds", "Open colony site (produces from both adjacent planets)")
                LegendBullet("Circle / Square with crest", "Colony (1 VP) / Spaceport (2 VP, launches ships)")
                LegendBullet("Grey X circle", "Blocked 4th home site (3-player balancing)")
                LegendBullet("?", "Unexplored deep-space planet disc")
                LegendBullet("P# (red rim)", "Pirate Base — clear with Cannons + combat shake (+1 VP)")
                LegendBullet("I# (ice rim)", "Ice Planet — terraform with Freight Pods (+1 VP)")
                LegendBullet("C / T ship badge", "Colony Ship / Trade Ship (number badge = MP left)")
                LegendBullet("Octagon (top row)", "Alien Outpost (shows stations/5, pods needed, cards left; 2 VP marker)")
                LegendBullet("E# · ?# · !#", "Earth supply draw · Reserve pile · Encounter deck")

                HorizontalDivider()
                Text("Mothership Balls (draw 2)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "• 2 Yellow (value 2)  • 1 Red (value 3)  • 1 Blue (value 1)  • 1 Black (Encounter, speed 3, combat 0)",
                    style = MaterialTheme.typography.bodySmall,
                )

                HorizontalDivider()
                Text("Bank Trade & Catch-Up", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "• Supply trade: 3:1 standard, 2:1 Trade Goods (Merchants improve rates)\n" +
                        "• Supplies from Earth (on your turn): 4–7 VP → 2 cards, 8–9 VP → 1 card, 10+ VP → 0 cards",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegendCostRow(
    title: String,
    note: String,
    cost: Map<SfResource, Int>,
    icon: DrawableResource,
    style: StarfarersStyle,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painter = painterResource(icon), contentDescription = title, modifier = Modifier.size(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((res, count) in cost) {
                    val color = style.resource[res] ?: Color.Gray
                    Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.90f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                painter = painterResource(res.iconRes()),
                                contentDescription = StarfarersText.resource(res),
                                tint = Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "$count ${StarfarersText.resourceShort(res)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendBullet(symbol: String, meaning: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Text("• $symbol:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Text(meaning, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}
