package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.R
import org.prolibertate.games.ui.LocalEndGameHandle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.Discard
import org.prolibertate.games.game.catan.MaritimeTrade
import org.prolibertate.games.game.catan.OfferTrade
import org.prolibertate.games.game.catan.TradeCounter
import org.prolibertate.games.game.catan.CounterTrade
import org.prolibertate.games.game.catan.AcceptCounter
import org.prolibertate.games.game.catan.PlayKnight
import org.prolibertate.games.game.catan.PlayRoadBuilding
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.TradeOffer

/*
 * Every Katan dialog. Each is a stateless composable apart from the selection it
 * is helping the player make (cards picked, a partner chosen); the move it ends
 * in is reported through a lambda and sent by the screen. What is *allowed* is
 * always asked of [CatanInteraction], never decided here.
 */

/** A plural string in the language the app is showing (pluralStringResource is still experimental). */
@Composable
internal fun katanbPlural(@androidx.annotation.PluralsRes id: Int, quantity: Int, vararg args: Any): String =
    LocalContext.current.resources.getQuantityString(id, quantity, *args)

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

/** A resource tile with a minus and a plus, for choosing how many cards. */
@Composable
private fun ResourceCounter(
    resource: Resource,
    count: Int,
    max: Int,
    onChange: (Int) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ResourceTile(resource, count, enabled = max > 0 || count > 0)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(
                onClick = { onChange(count - 1) },
                enabled = count > 0,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(34.dp).height(32.dp),
            ) { Text("−") }
            OutlinedButton(
                onClick = { onChange(count + 1) },
                enabled = count < max,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.width(34.dp).height(32.dp),
            ) { Text("+") }
        }
    }
}

private fun Map<Resource, Int>.asCards(): List<Resource> =
    Resource.entries.flatMap { r -> List(this[r] ?: 0) { r } }

// ---------------------------------------------------------------------------
// Discarding on a seven
// ---------------------------------------------------------------------------

/**
 * A seven was rolled and this player holds more than seven cards: choose which
 * half to give up. Not dismissable — the game is waiting on it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanDiscardDialog(
    held: Map<Resource, Int>,
    quota: Int,
    legal: List<CatanMove>,
    onSubmit: (Discard) -> Unit,
) {
    var picked by remember { mutableStateOf(emptyMap<Resource, Int>()) }
    val selection = picked.asCards()
    val move = CatanInteraction.discardMove(legal, selection)

    AlertDialog(
        onDismissRequest = {},
        title = { Text(katanbPlural(R.plurals.katanb_discard_title, quota, quota)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(katanbPlural(R.plurals.katanb_discard_intro, quota, quota, selection.size))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Resource.entries.forEach { resource ->
                        val have = held[resource] ?: 0
                        if (have > 0) {
                            ResourceCounter(
                                resource = resource,
                                count = picked[resource] ?: 0,
                                max = if (selection.size < quota) have else (picked[resource] ?: 0),
                                onChange = { n -> picked = picked + (resource to n.coerceIn(0, have)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { move?.let(onSubmit) }, enabled = move != null) { Text(stringResource(R.string.katanb_discard)) }
        },
    )
}

// ---------------------------------------------------------------------------
// Gold (Seafarers)
// ---------------------------------------------------------------------------

/**
 * A gold field paid out: choose the resource cards it gives. Not dismissable: the game
 * is waiting. The engine's list says which resources the bank can still pay.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanGoldDialog(
    legal: List<CatanMove>,
    onSubmit: (org.prolibertate.games.game.catan.PickGold) -> Unit,
) {
    val count = CatanInteraction.goldCount(legal)
    var picked by remember { mutableStateOf(emptyMap<Resource, Int>()) }
    val selection = picked.asCards()
    val move = CatanInteraction.goldMove(legal, selection)
    // A resource is on offer if some legal pick names it.
    val offered = legal.filterIsInstance<org.prolibertate.games.game.catan.PickGold>()
        .flatMap { it.cards }.toSet()

    AlertDialog(
        onDismissRequest = {},
        title = { Text(CatanText.GOLD_TITLE) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(katanbPlural(R.plurals.katanb_gold_intro, count, count, selection.size))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Resource.entries.filter { it in offered }.forEach { resource ->
                        ResourceCounter(
                            resource = resource,
                            count = picked[resource] ?: 0,
                            max = if (selection.size < count) count else (picked[resource] ?: 0),
                            onChange = { n -> picked = picked + (resource to n.coerceIn(0, count)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { move?.let(onSubmit) }, enabled = move != null) { Text(CatanText.GOLD_TAKE) }
        },
    )
}

// ---------------------------------------------------------------------------
// The robber
// ---------------------------------------------------------------------------

/** More than one player can be robbed from this hex: choose whom. */
@Composable
fun CatanVictimDialog(
    victims: List<Int>,
    seats: CatanSeats,
    onPick: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    val style = LocalCatanStyle.current
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.katanb_steal_from)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                victims.forEach { seat ->
                    OutlinedButton(onClick = { onPick(seat) }, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SeatCrestBadge(
                                seat = seat,
                                seatColor = style.seats[seat % style.seats.size],
                                outline = style.pieceOutline,
                                size = 18.dp,
                            )
                            Text(seats.label(seat))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(CatanText.CANCEL) } },
    )
}

// ---------------------------------------------------------------------------
// Development cards
// ---------------------------------------------------------------------------

/**
 * The player's development cards. A Knight or Road Building plays at once; a
 * Monopoly or Year of Plenty asks for its resource choice in a second step.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanPlayCardDialog(
    hand: List<DevCardInHand>,
    onPlay: (CatanMove) -> Unit,
    onCancel: () -> Unit,
) {
    var chosen by remember { mutableStateOf<DevCardInHand?>(null) }
    var picked by remember { mutableStateOf(emptyList<Resource>()) }
    val card = chosen

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(card?.let { CatanText.devCard(it.card.type) } ?: stringResource(R.string.katanb_dev_cards)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    card == null -> {
                        if (hand.isEmpty()) Text(stringResource(R.string.katanb_no_dev_cards))
                        hand.forEach { entry -> DevCardRow(entry, onPlay) { chosen = it } }
                    }

                    card.card.type == DevCardType.MONOPOLY -> {
                        Text(stringResource(R.string.katanb_monopoly_prompt))
                        val choices = CatanInteraction.monopolyChoices(card.plays)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Resource.entries.forEach { resource ->
                                val move = choices[resource]
                                ResourceTile(
                                    resource = resource,
                                    count = 0,
                                    enabled = move != null,
                                    onClick = { move?.let(onPlay) },
                                )
                            }
                        }
                    }

                    card.card.type == DevCardType.YEAR_OF_PLENTY -> {
                        Text(stringResource(R.string.katanb_plenty_prompt, picked.size))
                        val available = CatanInteraction.plentyAvailable(card.plays, picked)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Resource.entries.forEach { resource ->
                                ResourceTile(
                                    resource = resource,
                                    count = picked.count { it == resource },
                                    selected = resource in picked,
                                    enabled = resource in available,
                                    onClick = { picked = picked + resource },
                                )
                            }
                        }
                        if (picked.isNotEmpty()) {
                            TextButton(onClick = { picked = emptyList() }) { Text(stringResource(R.string.katanb_clear)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (card != null && card.card.type == DevCardType.YEAR_OF_PLENTY) {
                val move = CatanInteraction.plentyMove(card.plays, picked)
                Button(onClick = { move?.let(onPlay) }, enabled = move != null) { Text(stringResource(R.string.katanb_take)) }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (card == null) {
                        onCancel()
                    } else {
                        chosen = null
                        picked = emptyList()
                    }
                },
            ) { Text(if (card == null) CatanText.CANCEL else stringResource(R.string.katanb_back)) }
        },
    )
}

@Composable
private fun DevCardRow(
    entry: DevCardInHand,
    onPlay: (CatanMove) -> Unit,
    onChoose: (DevCardInHand) -> Unit,
) {
    val type = entry.card.type
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, Color(0x22000000), shape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(type.iconRes()),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(CatanText.devCard(type), fontWeight = FontWeight.Bold)
            Text(CatanText.devCardHelp(type), style = MaterialTheme.typography.bodySmall)
        }
        when {
            type == DevCardType.VICTORY_POINT -> Text(stringResource(R.string.katanb_hidden), style = MaterialTheme.typography.labelSmall)
            !entry.playable -> Text(stringResource(R.string.katanb_not_now), style = MaterialTheme.typography.labelSmall)
            entry.plays.size == 1 && (entry.plays[0] is PlayKnight || entry.plays[0] is PlayRoadBuilding) ->
                Button(onClick = { onPlay(entry.plays[0]) }) { Text(stringResource(R.string.katanb_play)) }

            else -> Button(onClick = { onChoose(entry) }) { Text(stringResource(R.string.katanb_play_more)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Trading
// ---------------------------------------------------------------------------

private enum class TradeTab { BANK, PLAYER }

/**
 * Trade with the bank at the best ratio the player has, or offer cards to one
 * other player. Offers are free-form, so they are checked with the engine's
 * structural rule ([CatanInteraction.offerAllowed]) rather than looked up in
 * the legal list.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanTradeDialog(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    legal: List<CatanMove>,
    onBank: (MaritimeTrade) -> Unit,
    onOffer: (OfferTrade) -> Unit,
    onCancel: () -> Unit,
) {
    var tab by remember { mutableStateOf(TradeTab.BANK) }
    var bankGive by remember { mutableStateOf<Resource?>(null) }
    var everyone by remember { mutableStateOf(true) }
    var partner by remember { mutableStateOf<Int?>(null) }
    var give by remember { mutableStateOf(emptyMap<Resource, Int>()) }
    var get by remember { mutableStateOf(emptyMap<Resource, Int>()) }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(CatanText.TRADE) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TabButton(CatanText.TRADE_WITH_BANK, tab == TradeTab.BANK) { tab = TradeTab.BANK }
                    TabButton(CatanText.TRADE_WITH_PLAYER, tab == TradeTab.PLAYER) { tab = TradeTab.PLAYER }
                }

                if (tab == TradeTab.BANK) {
                    val trades = CatanInteraction.bankTrades(legal)
                    if (trades.isEmpty()) {
                        Text(stringResource(R.string.katanb_bank_cannot_trade))
                    } else {
                        Text(stringResource(R.string.katanb_give_colon), fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            trades.keys.forEach { resource ->
                                val ratio = CatanInteraction.bankRatio(state, seat, resource)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    ResourceTile(
                                        resource = resource,
                                        count = ratio,
                                        selected = bankGive == resource,
                                        onClick = { bankGive = resource },
                                    )
                                    Text("$ratio : 1", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        val chosen = bankGive
                        if (chosen != null && chosen in trades) {
                            Text(stringResource(R.string.katanb_get_one), fontWeight = FontWeight.Bold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                trades.getValue(chosen).forEach { resource ->
                                    ResourceTile(
                                        resource = resource,
                                        count = 1,
                                        onClick = { onBank(MaritimeTrade(chosen, resource)) },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(stringResource(R.string.katanb_offer_to), fontWeight = FontWeight.Bold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TabButton(CatanText.EVERYONE, everyone) { everyone = true; partner = null }
                        (0 until state.playerCount).filter { it != seat }.forEach { other ->
                            TabButton(seats.label(other), !everyone && partner == other) {
                                everyone = false
                                partner = other
                            }
                        }
                    }
                    Text(CatanText.YOU_GIVE, fontWeight = FontWeight.Bold)
                    CounterRow(
                        counts = give,
                        limit = { state.resources[seat][it] ?: 0 },
                        onChange = { give = it },
                    )
                    Text(CatanText.YOU_GET, fontWeight = FontWeight.Bold)
                    CounterRow(counts = get, limit = { 9 }, onChange = { get = it })
                }
            }
        },
        confirmButton = {
            if (tab == TradeTab.PLAYER) {
                val to = if (everyone) null else partner
                val giveCards = give.asCards()
                val getCards = get.asCards()
                val allowed = (everyone || partner != null) &&
                    CatanInteraction.offerAllowed(state, seat, to, giveCards, getCards)
                Button(
                    onClick = { onOffer(OfferTrade(to, giveCards, getCards)) },
                    enabled = allowed,
                ) { Text(CatanText.SEND_OFFER) }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(CatanText.CANCEL) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CounterRow(
    counts: Map<Resource, Int>,
    limit: (Resource) -> Int,
    onChange: (Map<Resource, Int>) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Resource.entries.forEach { resource ->
            ResourceCounter(
                resource = resource,
                count = counts[resource] ?: 0,
                max = limit(resource),
                onChange = { n -> onChange(counts + (resource to n.coerceIn(0, limit(resource)))) },
            )
        }
    }
}

@Composable
private fun TabButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        FilledTonalButton(onClick = onClick) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick) { Text(label) }
    }
}

/**
 * Another player has put an offer to the local player (alone, or as one of the
 * table). Accept, decline, or — via a second step — answer with different terms.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanTradeResponseDialog(
    state: CatanState,
    seat: Int,
    offer: TradeOffer,
    seats: CatanSeats,
    canAccept: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCounter: (CounterTrade) -> Unit,
) {
    var countering by remember(offer) { mutableStateOf(false) }
    // What we would give the offerer, and what we would ask of them.
    var give by remember(offer) { mutableStateOf(offer.get.groupingBy { it }.eachCount()) }
    var get by remember(offer) { mutableStateOf(offer.give.groupingBy { it }.eachCount()) }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(if (countering) R.string.katanb_counter_offer else R.string.katanb_trade_offer)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    CatanText.tradeSummary(
                        by = seats.label(offer.by),
                        to = stringResource(if (offer.to == null) R.string.katanb_to_table else R.string.katanb_to_you),
                        give = offer.give,
                        get = offer.get,
                    ),
                )
                if (countering) {
                    Text(CatanText.YOU_GIVE, fontWeight = FontWeight.Bold)
                    CounterRow(
                        counts = give,
                        limit = { state.resources[seat][it] ?: 0 },
                        onChange = { give = it },
                    )
                    Text(CatanText.YOU_GET, fontWeight = FontWeight.Bold)
                    CounterRow(
                        counts = get,
                        limit = { state.resources[offer.by][it] ?: 0 },
                        onChange = { get = it },
                    )
                } else if (!canAccept) {
                    Text(
                        stringResource(R.string.katanb_cannot_accept),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            if (countering) {
                val move = CounterTrade(give.asCards(), get.asCards())
                Button(
                    onClick = { onCounter(move) },
                    enabled = CatanInteraction.counterAllowed(state, seat, move.give, move.get),
                ) { Text(CatanText.SEND_COUNTER) }
            } else {
                Button(onClick = onAccept, enabled = canAccept) { Text(CatanText.ACCEPT) }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (countering) {
                    TextButton(onClick = { countering = false }) { Text(CatanText.CANCEL) }
                } else {
                    TextButton(onClick = { countering = true }) { Text(CatanText.COUNTER) }
                }
                TextButton(onClick = onDecline) { Text(CatanText.DECLINE) }
            }
        },
    )
}

/** The offerer's choice once nobody accepted: take a counter-offer, or none. */
@Composable
fun CatanCounterChoiceDialog(
    counters: List<TradeCounter>,
    seats: CatanSeats,
    onTake: (AcceptCounter) -> Unit,
    onNoDeal: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.katanb_counter_offers)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (counters.isEmpty()) {
                    Text(stringResource(R.string.katanb_counters_unmet))
                }
                counters.forEach { counter ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(CatanText.counterSummary(seats.label(counter.by), counter.give, counter.get))
                        Button(onClick = { onTake(AcceptCounter(counter.by)) }) { Text(CatanText.ACCEPT) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onNoDeal) { Text(CatanText.NO_DEAL) } },
    )
}

// ---------------------------------------------------------------------------
// Ending
// ---------------------------------------------------------------------------

/** The game is over: who won, and what everyone finished with. */
@Composable
fun CatanGameOverDialog(
    state: CatanState,
    seats: CatanSeats,
    onExit: () -> Unit,
    onLook: () -> Unit,
) {
    val points = (0 until state.playerCount).map { seat ->
        // The winner's hidden victory-point cards are revealed by winning; the
        // host's copy of the state has them, a client's has only its own.
        seat to if (seat == seats.me) CatanRules.victoryPoints(state, seat)
        else CatanRules.publicVictoryPoints(state)[seat]
    }
    AlertDialog(
        onDismissRequest = onLook,
        title = { Text(CatanText.winnerHeadline(state, seats)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                points.sortedByDescending { it.second }.forEach { (seat, vp) ->
                    Text(katanbPlural(R.plurals.katanb_points_line, vp, seats.label(seat), vp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onExit) { Text(CatanText.LEAVE_GAME) } },
        dismissButton = { TextButton(onClick = onLook) { Text(CatanText.LOOK_AT_BOARD) } },
    )
}

@Composable
fun CatanEndGameDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text(stringResource(R.string.katanb_end_title)) },
        text = {
            Text(stringResource(R.string.katanb_end_body))
        },
        confirmButton = {
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text(stringResource(R.string.katanb_end_confirm)) }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text(stringResource(R.string.katanb_keep_playing)) } },
    )
}

@Composable
fun CatanAbandonedDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(R.string.katanb_ended_title)) },
        text = { Text(stringResource(R.string.katanb_ended_body, notice)) },
        confirmButton = { TextButton(onClick = onExit) { Text(CatanText.LEAVE_GAME) } },
        dismissButton = { TextButton(onClick = onStay) { Text(CatanText.LOOK_AT_BOARD) } },
    )
}
