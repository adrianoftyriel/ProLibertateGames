package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.resources.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.catan.CatanMove
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.CounterTrade
import org.prolibertate.games.game.catan.MaritimeTrade
import org.prolibertate.games.game.catan.OfferTrade
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.TradeOffer

/*
 * The trade board: the 2D version of Catan Universe's trade panel (see
 * docs/RE-catan-universe.md). One panel slides up over the bottom of the board:
 *
 *   header   [Player | Bank]   hint                          rival buttons
 *   top row    the cards you GET, tinted with the other side's colour
 *   arrows
 *   bottom row the cards you GIVE, tinted with your colour
 *   right      ▾ hide     ✕ deny     ✓ accept
 *
 * Like every Katan panel it decides nothing: what may be offered is asked of
 * [CatanInteraction], and what a bank trade costs comes from the engine's legal list.
 */

private enum class TradeMode { PLAYER, BANK }

private fun Map<Resource, Int>.cards(): List<Resource> =
    Resource.entries.flatMap { r -> List(this[r] ?: 0) { r } }

/** The panel for starting a trade: with the bank, or an offer to one rival or everyone. */
@Composable
fun CatanTradeBoard(
    state: CatanState,
    seat: Int,
    seats: CatanSeats,
    legal: List<CatanMove>,
    onBank: (MaritimeTrade) -> Unit,
    onOffer: (OfferTrade) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
) {
    var mode by remember { mutableStateOf(TradeMode.BANK) }
    var to by remember { mutableStateOf<Int?>(null) }
    var give by remember { mutableStateOf(emptyMap<Resource, Int>()) }
    var get by remember { mutableStateOf(emptyMap<Resource, Int>()) }
    var bankGive by remember { mutableStateOf<Resource?>(null) }
    var bankGet by remember { mutableStateOf<Resource?>(null) }

    val bank = CatanInteraction.bankTrades(legal)
    val giveCards = give.cards()
    val getCards = get.cards()
    val canSend = CatanInteraction.offerAllowed(state, seat, to, giveCards, getCards)
    val bankMove = bankGive?.let { g -> bankGet?.takeIf { it in bank[g].orEmpty() }?.let { MaritimeTrade(g, it) } }

    val rivals = (0 until state.playerCount).filter { it != seat }
    val headerRight: @Composable () -> Unit = {
        if (mode == TradeMode.PLAYER) {
            RivalButtons(rivals, to, style, seats) { to = if (to == it) null else it }
        }
    }

    TradeBoardFrame(
        modifier = modifier,
        topTint = if (mode == TradeMode.PLAYER && to != null) style.seats[to!!] else Color.Gray,
        bottomTint = style.seats[seat],
        header = {
            TradeTab(CatanText.TAB_BANK, mode == TradeMode.BANK) { mode = TradeMode.BANK }
            TradeTab(CatanText.TAB_PLAYER, mode == TradeMode.PLAYER) { mode = TradeMode.PLAYER }
        },
        headline = when {
            mode == TradeMode.PLAYER -> CatanText.TRADE_HINT_PLAYER
            bank.isEmpty() -> CatanText.TRADE_HINT_BANK_EMPTY
            else -> CatanText.TRADE_HINT_BANK
        },
        headerRight = headerRight,
        topLabel = CatanText.YOU_RECEIVE_ROW,
        bottomLabel = CatanText.YOU_GIVE_ROW,
        topRow = {
            if (mode == TradeMode.PLAYER) {
                TradeCardRow(
                    counts = get,
                    limit = { 9 },
                    onChange = { get = it },
                )
            } else {
                val choices = bankGive?.let { bank[it] }.orEmpty().toSet()
                TradeCardRow(
                    counts = bankGet?.let { mapOf(it to 1) } ?: emptyMap(),
                    limit = { if (it in choices) 1 else 0 },
                    enabledOf = { it in choices },
                    onChange = {},
                    pick = { bankGet = if (bankGet == it) null else it },
                )
            }
        },
        bottomRow = {
            if (mode == TradeMode.PLAYER) {
                TradeCardRow(
                    counts = give,
                    limit = { state.resources[seat][it] ?: 0 },
                    onChange = { give = it },
                )
            } else {
                TradeCardRow(
                    counts = bank.keys.associateWith { CatanInteraction.bankRatio(state, seat, it) },
                    limit = { 0 },
                    enabledOf = { it in bank },
                    selected = bankGive,
                    caption = { r -> if (r in bank) "${CatanInteraction.bankRatio(state, seat, r)} : 1" else " " },
                    onChange = {},
                    pick = { r ->
                        bankGive = if (bankGive == r) null else r
                        bankGet = null
                    },
                )
            }
        },
        acceptEnabled = if (mode == TradeMode.PLAYER) canSend else bankMove != null,
        onAccept = {
            if (mode == TradeMode.PLAYER) {
                onOffer(OfferTrade(to, giveCards, getCards))
            } else {
                bankMove?.let(onBank)
            }
        },
        denyEnabled = true,
        onDeny = {
            give = emptyMap()
            get = emptyMap()
            bankGive = null
            bankGet = null
            to = null
        },
        onHide = onClose,
    )
}

/**
 * The panel for an offer made to the local player: the same layout, read-only. ✓ accepts,
 * ✕ declines, and *Counter…* turns the rows editable, pre-filled with the mirror of the offer.
 */
@Composable
fun CatanTradeReplyBoard(
    state: CatanState,
    seat: Int,
    offer: TradeOffer,
    seats: CatanSeats,
    canAccept: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onCounter: (CounterTrade) -> Unit,
    modifier: Modifier = Modifier,
    style: CatanStyle = LocalCatanStyle.current,
) {
    var countering by remember(offer) { mutableStateOf(false) }
    var give by remember(offer) { mutableStateOf(offer.get.groupingBy { it }.eachCount()) }
    var get by remember(offer) { mutableStateOf(offer.give.groupingBy { it }.eachCount()) }
    val counter = CounterTrade(give.cards(), get.cards())

    TradeBoardFrame(
        modifier = modifier,
        topTint = style.seats[offer.by],
        bottomTint = style.seats[seat],
        header = {
            TradeTab(CatanText.COUNTER, countering) { countering = !countering }
        },
        headline = if (countering) {
            CatanText.TRADE_HINT_COUNTER
        } else {
            CatanText.tradeSummary(
                by = seats.label(offer.by),
                to = if (offer.to == null) CatanText.TRADE_TO_TABLE else CatanText.TRADE_TO_YOU,
                give = offer.give,
                get = offer.get,
            )
        },
        headerRight = {},
        topLabel = CatanText.YOU_RECEIVE_ROW,
        bottomLabel = CatanText.YOU_GIVE_ROW,
        topRow = {
            if (countering) {
                TradeCardRow(get, limit = { state.resources[offer.by][it] ?: 0 }, onChange = { get = it })
            } else {
                TradeCardRow(offer.give.groupingBy { it }.eachCount(), limit = { 0 }, onChange = {})
            }
        },
        bottomRow = {
            if (countering) {
                TradeCardRow(give, limit = { state.resources[seat][it] ?: 0 }, onChange = { give = it })
            } else {
                TradeCardRow(offer.get.groupingBy { it }.eachCount(), limit = { 0 }, onChange = {})
            }
        },
        acceptEnabled = if (countering) {
            CatanInteraction.counterAllowed(state, seat, counter.give, counter.get)
        } else {
            canAccept
        },
        onAccept = { if (countering) onCounter(counter) else onAccept() },
        denyEnabled = true,
        onDeny = onDecline,
        onHide = null,
    )
}

// ---------------------------------------------------------------------------
// Pieces
// ---------------------------------------------------------------------------

@Composable
private fun TradeBoardFrame(
    topTint: Color,
    bottomTint: Color,
    header: @Composable () -> Unit,
    headline: String,
    headerRight: @Composable () -> Unit,
    topLabel: String,
    bottomLabel: String,
    topRow: @Composable () -> Unit,
    bottomRow: @Composable () -> Unit,
    acceptEnabled: Boolean,
    onAccept: () -> Unit,
    denyEnabled: Boolean,
    onDeny: () -> Unit,
    onHide: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 6.dp,
        shadowElevation = 12.dp,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    header()
                    Text(
                        headline,
                        style = MaterialTheme.typography.bodySmall,
                        // Two lines, always: the panel keeps its height whatever is said.
                        minLines = 2,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                    headerRight()
                }
                HorizontalDivider()
                TintedRow(topTint, topLabel, topRow)
                Row(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_catan_hud_hide),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                TintedRow(bottomTint, bottomLabel, bottomRow)
            }
            Column(
                modifier = Modifier.padding(start = 10.dp).width(72.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Always three slots, so the column does not shift when there is nothing to hide.
                if (onHide != null) {
                    HudRoundButton(Res.drawable.ic_catan_hud_hide, caption = CatanText.HIDE, diameter = 48.dp, onClick = onHide)
                } else {
                    Box(Modifier.size(48.dp))
                }
                HudRoundButton(Res.drawable.ic_catan_hud_cancel, caption = CatanText.DENY, enabled = denyEnabled, tint = Color(0xFFC62828), diameter = 52.dp, onClick = onDeny)
                HudRoundButton(Res.drawable.ic_catan_hud_confirm, caption = CatanText.ACCEPT, enabled = acceptEnabled, tint = Color(0xFF2E7D32), diameter = 60.dp, onClick = onAccept)
            }
        }
    }
}

@Composable
private fun TintedRow(tint: Color, label: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tint.copy(alpha = 0.18f))
            .border(1.dp, tint.copy(alpha = 0.5f), shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.horizontalScroll(rememberScrollState())) { content() }
    }
}

/**
 * Five resource cards in a row. Tapping a card adds one (up to [limit]); the "−" under it
 * takes one back. A bank row passes [pick] instead, and a tap selects the card.
 */
@Composable
private fun TradeCardRow(
    counts: Map<Resource, Int>,
    limit: (Resource) -> Int,
    onChange: (Map<Resource, Int>) -> Unit,
    enabledOf: (Resource) -> Boolean = { true },
    selected: Resource? = null,
    caption: ((Resource) -> String)? = null,
    pick: ((Resource) -> Unit)? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Resource.entries.forEach { resource ->
            val n = counts[resource] ?: 0
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ResourceTile(
                    resource = resource,
                    count = n,
                    selected = selected == resource,
                    enabled = enabledOf(resource) && (pick != null || n > 0 || limit(resource) > 0),
                    onClick = {
                        if (pick != null) {
                            pick(resource)
                        } else if (n < limit(resource)) {
                            onChange(counts + (resource to n + 1))
                        }
                    },
                )
                if (caption != null) {
                    Text(caption(resource), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                } else {
                    // Always laid out so the row never changes height.
                    Text(
                        "−",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .alpha(if (n > 0 && pick == null && limit(resource) >= 0) 1f else 0f)
                            .clickable(enabled = n > 0 && pick == null) {
                                onChange(counts + (resource to n - 1))
                            }
                            .padding(horizontal = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TradeTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

/** One round button per rival: tap to address the offer to them alone, tap again for everyone. */
@Composable
private fun RivalButtons(
    rivals: List<Int>,
    chosen: Int?,
    style: CatanStyle,
    seats: CatanSeats,
    onTap: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        rivals.forEach { rival ->
            val picked = chosen == rival
            val seatColor = style.seats[rival % style.seats.size]
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(seatColor)
                    .border(if (picked) 4.dp else 1.dp, if (picked) Color.White else Color(0x55000000), CircleShape)
                    .clickable { onTap(rival) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    seats.label(rival).take(1).uppercase(),
                    color = seatInkColor(seatColor),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
