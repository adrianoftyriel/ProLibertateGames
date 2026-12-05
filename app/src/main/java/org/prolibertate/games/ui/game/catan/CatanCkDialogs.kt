package org.prolibertate.games.ui.game.catan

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.R
import org.prolibertate.games.game.catan.AcceptCounter
import org.prolibertate.games.game.catan.ActivateKnight
import org.prolibertate.games.game.catan.BuyImprovement
import org.prolibertate.games.game.catan.CatanCk
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.ChaseRobber
import org.prolibertate.games.game.catan.CounterGoods
import org.prolibertate.games.game.catan.DropProgress
import org.prolibertate.games.game.catan.GoodsBankTrade
import org.prolibertate.games.game.catan.Good
import org.prolibertate.games.game.catan.GoodsCounter
import org.prolibertate.games.game.catan.GoodsOffer
import org.prolibertate.games.game.catan.IMPROVEMENT_MAX
import org.prolibertate.games.game.catan.MoveKnight
import org.prolibertate.games.game.catan.OfferGoods
import org.prolibertate.games.game.catan.PickDeck
import org.prolibertate.games.game.catan.PlayProgress
import org.prolibertate.games.game.catan.ProgressCard
import org.prolibertate.games.game.catan.ProgressType
import org.prolibertate.games.game.catan.PromoteKnight
import org.prolibertate.games.game.catan.SpyTake
import org.prolibertate.games.game.catan.TakeAqueduct
import org.prolibertate.games.game.catan.Track
import org.prolibertate.games.ui.common.DieFaceView
import org.prolibertate.games.ui.common.DieTone

/*
 * The Cities & Knights dialogs. Like the base game's, each is a stateless
 * composable apart from the choice it is helping the player make, and what is
 * allowed is always asked of the engine's legal list through CatanInteraction.
 */

// ---------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------

/** A card tile with a minus and a plus, for choosing how many of a good. */
@Composable
private fun GoodCounter(good: Good, count: Int, max: Int, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        GoodTile(good, count, enabled = max > 0 || count > 0)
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

private fun Map<Good, Int>.asGoods(): List<Good> = Good.entries.flatMap { g -> List(this[g] ?: 0) { g } }

/** A track crest badge in the track's colour, used for decks and improvements. */
@Composable
private fun TrackChip(track: Track, style: CatanStyle = LocalCatanStyle.current) {
    val trackColor = style.track.getValue(track)
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(shape)
            .background(trackColor)
            .border(1.dp, Color(0x33000000), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(track.iconRes()),
            contentDescription = null,
            tint = seatInkColor(trackColor),
            modifier = Modifier.size(16.dp),
        )
    }
}

// ---------------------------------------------------------------------------
// Choosing cards to give up
// ---------------------------------------------------------------------------

/**
 * Pick exactly [quota] cards out of [held] — to discard on a seven or a saboteur,
 * or to hand over for a wedding or a commercial harbour. Not dismissable: the
 * game is waiting on it. [allowed] is the engine's structural check, so the
 * confirm button only lights when the move would be accepted.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanGoodsPickDialog(
    title: String,
    intro: String,
    held: Map<Good, Int>,
    quota: Int,
    confirmLabel: String,
    selectable: (Good) -> Boolean,
    allowed: (List<Good>) -> Boolean,
    onConfirm: (List<Good>) -> Unit,
) {
    var picked by remember { mutableStateOf(emptyMap<Good, Int>()) }
    val selection = picked.asGoods()
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.katanb_chosen_suffix, intro, selection.size, quota))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Good.entries.forEach { good ->
                        val have = held[good] ?: 0
                        if (have > 0 && selectable(good)) {
                            GoodCounter(
                                good = good,
                                count = picked[good] ?: 0,
                                max = if (selection.size < quota) have else (picked[good] ?: 0),
                                onChange = { n -> picked = picked + (good to n.coerceIn(0, have)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(selection) }, enabled = allowed(selection)) { Text(confirmLabel) }
        },
    )
}

// ---------------------------------------------------------------------------
// City improvements
// ---------------------------------------------------------------------------

/** The three improvement tracks: where the player stands, what the next level costs, and what it earns. */
@Composable
fun CatanImproveDialog(
    state: CatanState,
    seat: Int,
    legal: List<CatanMove>,
    onBuy: (BuyImprovement) -> Unit,
    onCancel: () -> Unit,
) {
    val ck = state.ck ?: return
    val buyable = CatanInteraction.improvable(legal)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(CatanText.IMPROVE) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Track.entries.forEach { track ->
                    val level = CatanCk.improvement(state, seat, track)
                    val have = ck.commodities[seat][track.commodity] ?: 0
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val trackColor = LocalCatanStyle.current.track.getValue(track)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TrackChip(track)
                            Text(CatanText.track(track), fontWeight = FontWeight.Bold)
                            Text(stringResource(R.string.katanb_level_of, level, IMPROVEMENT_MAX), style = MaterialTheme.typography.labelMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            for (seg in 1..IMPROVEMENT_MAX) {
                                val metroSeg = seg >= org.prolibertate.games.game.catan.METROPOLIS_LEVEL
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (seg <= level) trackColor else Color(0x22000000))
                                        .border(
                                            width = if (metroSeg) 1.dp else 0.dp,
                                            color = if (metroSeg) trackColor else Color.Transparent,
                                            shape = RoundedCornerShape(3.dp),
                                        ),
                                )
                            }
                        }
                        Text(CatanText.trackPower(track), style = MaterialTheme.typography.bodySmall)
                        if (level >= IMPROVEMENT_MAX) {
                            Text(stringResource(R.string.katanb_fully_built), style = MaterialTheme.typography.bodySmall)
                        } else {
                            val cost = CatanCk.improvementCost(state, seat, track)
                            Button(onClick = { onBuy(BuyImprovement(track)) }, enabled = track in buyable) {
                                Text(
                                    stringResource(
                                        R.string.katanb_improve_button,
                                        CatanCk.improvementName(track, level + 1),
                                        cost,
                                        CatanText.good(Good.of(track.commodity)),
                                        have,
                                    ),
                                )
                            }
                            if (level + 1 == org.prolibertate.games.game.catan.METROPOLIS_LEVEL ||
                                level + 1 == IMPROVEMENT_MAX
                            ) {
                                Text(
                                    stringResource(
                                        if (level + 1 == IMPROVEMENT_MAX) {
                                            R.string.katanb_level_five_note
                                        } else {
                                            R.string.katanb_level_four_note
                                        },
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.katanb_close)) } },
    )
}

// ---------------------------------------------------------------------------
// Progress cards
// ---------------------------------------------------------------------------

/**
 * The player's progress cards. A card with nothing to decide plays at once; one
 * that names a seat, a card or dice asks for it in a second step; one that
 * needs a tap on the board closes the dialog and arms the board (see [ArmedCard]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanProgressDialog(
    hand: List<ProgressInHand>,
    seats: CatanSeats,
    onPlay: (CatanMove) -> Unit,
    onArm: (ArmedCard) -> Unit,
    onCancel: () -> Unit,
) {
    var chosen by remember { mutableStateOf<ProgressInHand?>(null) }
    var target by remember { mutableStateOf<Int?>(null) }
    var yellow by remember { mutableStateOf(1) }
    var red by remember { mutableStateOf(1) }
    val entry = chosen

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(entry?.let { CatanText.progress(it.card.kind) } ?: stringResource(R.string.katanb_progress_cards)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (entry == null) {
                    if (hand.isEmpty()) Text(stringResource(R.string.katanb_no_progress_cards))
                    hand.forEach { card ->
                        ProgressRow(card) { picked ->
                            val kind = picked.card.kind
                            when {
                                kind in CatanInteraction.BOARD_CARDS -> onArm(ArmedCard(kind, picked.plays))
                                picked.plays.size == 1 && picked.plays[0].isBare() -> onPlay(picked.plays[0])
                                else -> {
                                    chosen = picked
                                    target = null
                                }
                            }
                        }
                    }
                } else {
                    Text(CatanText.progressHelp(entry.card.kind), style = MaterialTheme.typography.bodySmall)
                    val kind = entry.card.kind
                    val plays = entry.plays
                    when {
                        kind == ProgressType.ALCHEMIST -> {
                            Text(stringResource(R.string.katanb_die_production), fontWeight = FontWeight.Bold)
                            DiePicker(yellow, tone = DieTone.YELLOW) { yellow = it }
                            Text(stringResource(R.string.katanb_die_progress), fontWeight = FontWeight.Bold)
                            DiePicker(red, tone = DieTone.RED) { red = it }
                        }

                        kind == ProgressType.DESERTER || kind == ProgressType.SPY -> {
                            Text(stringResource(R.string.katanb_choose_player), fontWeight = FontWeight.Bold)
                            plays.mapNotNull { it.target }.distinct().forEach { seat ->
                                OutlinedButton(
                                    onClick = { plays.firstOrNull { it.target == seat }?.let(onPlay) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(seats.label(seat)) }
                            }
                        }

                        kind == ProgressType.MASTER_MERCHANT -> {
                            Text(stringResource(R.string.katanb_choose_player_more), fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                plays.mapNotNull { it.target }.distinct().forEach { seat ->
                                    if (target == seat) {
                                        FilledTonalButton(onClick = { target = seat }) { Text(seats.label(seat)) }
                                    } else {
                                        OutlinedButton(onClick = { target = seat }) { Text(seats.label(seat)) }
                                    }
                                }
                            }
                            val seat = target
                            if (seat != null) {
                                Text(stringResource(R.string.katanb_take_colon), fontWeight = FontWeight.Bold)
                                plays.filter { it.target == seat }.forEach { play ->
                                    OutlinedButton(
                                        onClick = { onPlay(play) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text(CatanText.goods(play.goods.orEmpty())) }
                                }
                            }
                        }

                        else -> {
                            val label = stringResource(
                                when (kind) {
                                    ProgressType.COMMERCIAL_HARBOR -> R.string.katanb_q_offer_resource
                                    ProgressType.MERCHANT_FLEET -> R.string.katanb_q_two_for_one
                                    ProgressType.RESOURCE_MONOPOLY -> R.string.katanb_q_name_resource
                                    else -> R.string.katanb_q_name_commodity
                                },
                            )
                            Text(label, fontWeight = FontWeight.Bold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                plays.mapNotNull { it.good }.distinct().forEach { good ->
                                    GoodTile(
                                        good = good,
                                        count = 0,
                                        onClick = { plays.firstOrNull { it.good == good }?.let(onPlay) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (entry != null && entry.card.kind == ProgressType.ALCHEMIST) {
                val play = entry.plays.firstOrNull { it.dice == listOf(yellow, red) }
                Button(onClick = { play?.let(onPlay) }, enabled = play != null) { Text(stringResource(R.string.katanb_play)) }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (entry == null) {
                        onCancel()
                    } else {
                        chosen = null
                        target = null
                    }
                },
            ) { Text(if (entry == null) CatanText.CANCEL else stringResource(R.string.katanb_back)) }
        },
    )
}

private fun PlayProgress.isBare(): Boolean =
    target == null && vertex == null && edge == null && hexA == null && hexB == null &&
        good == null && dice == null && goods == null

@Composable
private fun DiePicker(selected: Int, tone: DieTone, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..6).forEach { n ->
            DieFaceView(
                face = n,
                size = 38.dp,
                tone = tone,
                selected = n == selected,
                dimmed = n != selected,
                onClick = { onPick(n) },
            )
        }
    }
}

@Composable
private fun ProgressRow(entry: ProgressInHand, onChoose: (ProgressInHand) -> Unit) {
    val kind = entry.card.kind
    val trackColor = LocalCatanStyle.current.track.getValue(kind.track)
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, trackColor.copy(alpha = 0.55f), shape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TrackChip(kind.track)
        Column(modifier = Modifier.weight(1f)) {
            Text(CatanText.progress(kind), fontWeight = FontWeight.Bold)
            Text(CatanText.progressHelp(kind), style = MaterialTheme.typography.bodySmall)
        }
        if (entry.playable) {
            Button(onClick = { onChoose(entry) }) { Text(stringResource(R.string.katanb_play)) }
        } else {
            Text(stringResource(R.string.katanb_not_now), style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ---------------------------------------------------------------------------
// Knights
// ---------------------------------------------------------------------------

/** What the knight on one crossing can do: wake, promote, move, chase the robber. */
@Composable
fun CatanKnightDialog(
    state: CatanState,
    vertex: Int,
    actions: List<CatanMove>,
    onDo: (CatanMove) -> Unit,
    onMove: (Int) -> Unit,
    onCancel: () -> Unit,
) {
    val knight = state.ck?.knights?.firstOrNull { it.vertex == vertex }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(knight?.let { CatanText.knightName(it.level) } ?: stringResource(R.string.katanb_knight)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (knight != null) {
                    val mood = when {
                        !knight.active -> stringResource(R.string.katanb_knight_asleep, CatanText.ACTIVATE_COST)
                        knight.activatedTurn == state.turnNumber -> stringResource(R.string.katanb_knight_just_woke)
                        else -> stringResource(R.string.katanb_knight_ready)
                    }
                    Text(mood, style = MaterialTheme.typography.bodySmall)
                }
                actions.forEach { move ->
                    when (move) {
                        is ActivateKnight ->
                            Button(onClick = { onDo(move) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.katanb_knight_wake, CatanText.ACTIVATE_COST))
                            }

                        is PromoteKnight ->
                            Button(onClick = { onDo(move) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.katanb_knight_promote, CatanText.KNIGHT_COST))
                            }

                        is MoveKnight ->
                            OutlinedButton(onClick = { onMove(move.from) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.katanb_knight_move))
                            }

                        is ChaseRobber ->
                            OutlinedButton(onClick = { onDo(move) }, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.katanb_knight_chase))
                            }

                        else -> Unit
                    }
                }
                if (actions.isEmpty()) Text(stringResource(R.string.katanb_knight_idle))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.katanb_close)) } },
    )
}

// ---------------------------------------------------------------------------
// Chores that are answered in a dialog
// ---------------------------------------------------------------------------

/** Choose a colour of progress deck to draw from. */
@Composable
fun CatanPickDeckDialog(legal: List<CatanMove>, onPick: (PickDeck) -> Unit) {
    val open = legal.filterIsInstance<PickDeck>()
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.katanb_draw_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.katanb_draw_body))
                open.forEach { pick ->
                    Button(onClick = { onPick(pick) }, modifier = Modifier.fillMaxWidth()) {
                        TrackChip(pick.track)
                        Text("  ${CatanText.track(pick.track)}")
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** The hand is over its limit: give one progress card back. */
@Composable
fun CatanDropProgressDialog(hand: List<ProgressCard>, onDrop: (DropProgress) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.katanb_drop_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.katanb_drop_body))
                hand.forEach { card ->
                    OutlinedButton(onClick = { onDrop(DropProgress(card.id)) }, modifier = Modifier.fillMaxWidth()) {
                        TrackChip(card.kind.track)
                        Text("  ${CatanText.progress(card.kind)}")
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** The aqueduct pays: take any one resource. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanAqueductDialog(legal: List<CatanMove>, onTake: (TakeAqueduct) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.katanb_aqueduct_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.katanb_aqueduct_body))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    legal.filterIsInstance<TakeAqueduct>().forEach { take ->
                        ResourceTile(resource = take.resource, count = 1, onClick = { onTake(take) })
                    }
                }
            }
        },
        confirmButton = {},
    )
}

/** A spy: these are the progress cards the other player holds; take one. */
@Composable
fun CatanSpyDialog(cards: List<ProgressCard>, legal: List<CatanMove>, onTake: (SpyTake) -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.katanb_spy_title)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.katanb_spy_body))
                cards.forEach { card ->
                    val take = SpyTake(card.id)
                    OutlinedButton(
                        onClick = { onTake(take) },
                        enabled = take in legal,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        TrackChip(card.kind.track)
                        Text("  ${CatanText.progress(card.kind)}")
                    }
                }
            }
        },
        confirmButton = {},
    )
}

// ---------------------------------------------------------------------------
// Trading in goods
// ---------------------------------------------------------------------------

private enum class GoodsTab { BANK, PLAYER }

/**
 * Trade with the bank at the best ratio each card has, or offer cards —
 * commodities included — to one other player.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanGoodsTradeDialog(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    legal: List<CatanMove>,
    onBank: (GoodsBankTrade) -> Unit,
    onOffer: (OfferGoods) -> Unit,
    onCancel: () -> Unit,
) {
    var tab by remember { mutableStateOf(GoodsTab.BANK) }
    var bankGive by remember { mutableStateOf<Good?>(null) }
    var everyone by remember { mutableStateOf(true) }
    var partner by remember { mutableStateOf<Int?>(null) }
    var give by remember { mutableStateOf(emptyMap<Good, Int>()) }
    var get by remember { mutableStateOf(emptyMap<Good, Int>()) }
    val held = CatanCk.goodsOf(state, seat)

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(CatanText.TRADE) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoodsTabButton(CatanText.TRADE_WITH_BANK, tab == GoodsTab.BANK) { tab = GoodsTab.BANK }
                    GoodsTabButton(CatanText.TRADE_WITH_PLAYER, tab == GoodsTab.PLAYER) { tab = GoodsTab.PLAYER }
                }
                if (tab == GoodsTab.BANK) {
                    val trades = CatanInteraction.goodsBankTrades(legal)
                    if (trades.isEmpty()) {
                        Text(stringResource(R.string.katanb_bank_cannot_trade_card))
                    } else {
                        Text(stringResource(R.string.katanb_give_colon), fontWeight = FontWeight.Bold)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            trades.keys.forEach { good ->
                                val ratio = CatanCk.bankRatio(state, seat, good)
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    GoodTile(good, ratio, selected = bankGive == good, onClick = { bankGive = good })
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
                                trades.getValue(chosen).forEach { good ->
                                    GoodTile(good, 1, onClick = { onBank(GoodsBankTrade(chosen, good)) })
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
                        GoodsTabButton(CatanText.EVERYONE, everyone) {
                            everyone = true
                            partner = null
                        }
                        (0 until state.playerCount).filter { it != seat }.forEach { other ->
                            GoodsTabButton(seats.label(other), !everyone && partner == other) {
                                everyone = false
                                partner = other
                            }
                        }
                    }
                    Text(CatanText.YOU_GIVE, fontWeight = FontWeight.Bold)
                    GoodCounters(give, { held[it] ?: 0 }) { give = it }
                    Text(CatanText.YOU_GET, fontWeight = FontWeight.Bold)
                    GoodCounters(get, { 9 }) { get = it }
                }
            }
        },
        confirmButton = {
            if (tab == GoodsTab.PLAYER) {
                val to = if (everyone) null else partner
                val giveCards = give.asGoods()
                val getCards = get.asGoods()
                val allowed = (everyone || partner != null) &&
                    CatanInteraction.goodsOfferAllowed(state, seat, to, giveCards, getCards)
                Button(
                    onClick = { onOffer(OfferGoods(to, giveCards, getCards)) },
                    enabled = allowed,
                ) { Text(CatanText.SEND_OFFER) }
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(CatanText.CANCEL) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoodCounters(counts: Map<Good, Int>, limit: (Good) -> Int, onChange: (Map<Good, Int>) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Good.entries.forEach { good ->
            GoodCounter(
                good = good,
                count = counts[good] ?: 0,
                max = limit(good),
                onChange = { n -> onChange(counts + (good to n.coerceIn(0, limit(good)))) },
            )
        }
    }
}

@Composable
private fun GoodsTabButton(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) {
        FilledTonalButton(onClick = onClick) { Text(label) }
    } else {
        OutlinedButton(onClick = onClick) { Text(label) }
    }
}

/**
 * A goods offer has reached the local player: accept it, decline it, or answer
 * with different terms. The counter's two sides start as the offer turned around.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatanGoodsTradeResponseDialog(
    state: CatanState,
    seat: Int,
    offer: GoodsOffer,
    seats: CatanSeats,
    canAccept: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCounter: (CounterGoods) -> Unit,
) {
    var countering by remember(offer) { mutableStateOf(false) }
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
                    stringResource(
                        if (offer.to == null) R.string.katanb_goods_offer_table else R.string.katanb_goods_offer_you,
                        seats.label(offer.by),
                        CatanText.goods(offer.give),
                        CatanText.goods(offer.get),
                    ),
                )
                if (countering) {
                    Text(CatanText.YOU_GIVE, fontWeight = FontWeight.Bold)
                    GoodCounters(give, { CatanCk.goodsOf(state, seat)[it] ?: 0 }) { give = it }
                    Text(CatanText.YOU_GET, fontWeight = FontWeight.Bold)
                    GoodCounters(get, { CatanCk.goodsOf(state, offer.by)[it] ?: 0 }) { get = it }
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
                val move = CounterGoods(give.asGoods(), get.asGoods())
                Button(
                    onClick = { onCounter(move) },
                    enabled = CatanInteraction.goodsCounterAllowed(state, seat, move.give, move.get),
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

/** The offerer's choice once nobody accepted a goods offer: take a counter-offer, or none. */
@Composable
fun CatanGoodsCounterChoiceDialog(
    counters: List<GoodsCounter>,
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
                if (counters.isEmpty()) Text(stringResource(R.string.katanb_counters_unmet))
                counters.forEach { counter ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(
                                R.string.katanb_goods_counter,
                                seats.label(counter.by),
                                CatanText.goods(counter.give),
                                CatanText.goods(counter.get),
                            ),
                        )
                        Button(onClick = { onTake(AcceptCounter(counter.by)) }) { Text(CatanText.ACCEPT) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onNoDeal) { Text(CatanText.NO_DEAL) } },
    )
}
