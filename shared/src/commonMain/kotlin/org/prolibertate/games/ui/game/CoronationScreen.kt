package org.prolibertate.games.ui.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.coronation.CoronationCard
import org.prolibertate.games.game.coronation.CoronationMeld
import org.prolibertate.games.game.coronation.CoronationMeldSolver
import org.prolibertate.games.game.coronation.CoronationMove
import org.prolibertate.games.game.coronation.CoronationPhase
import org.prolibertate.games.game.coronation.CoronationRank
import org.prolibertate.games.game.coronation.CoronationState
import org.prolibertate.games.game.coronation.CoronationTurnStep
import org.prolibertate.games.game.coronation.Discard
import org.prolibertate.games.game.coronation.DrawDiscard
import org.prolibertate.games.game.coronation.DrawStock
import org.prolibertate.games.game.coronation.FinishFinalTurn
import org.prolibertate.games.game.coronation.GoOut
import org.prolibertate.games.game.engine.seatColour
import org.prolibertate.games.i18n.Plr
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.CARD_ASPECT
import org.prolibertate.games.ui.common.CardBackView
import org.prolibertate.games.ui.common.ColourChip
import org.prolibertate.games.ui.common.nameText
import org.prolibertate.games.ui.theme.LocalHighlightColor
import org.prolibertate.games.ui.theme.Parchment
import org.prolibertate.games.ui.theme.WallaceGold

private enum class HandSort { MELDS, RANK, SUIT }

/** Soft bands under the cards of each meld, so groups read apart in a fanned hand. */
private val GroupBands = listOf(Color(0xFF42A5F5), Color(0xFFEF6C00), Color(0xFF8E24AA), Color(0xFF26A69A))

/**
 * The Coronation table: stock and discard on the felt, opponents above, and a
 * hand that can be sorted into the melds it already holds.
 */
@Composable
fun CoronationScreen(
    controller: MatchController<CoronationState, CoronationMove>,
    localSeat: Int,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val abandoned by controller.abandoned.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    var confirmingEnd by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(HandSort.MELDS) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(Str.cardsa_end_game)) }
    }
    val dialogs: @Composable () -> Unit = {
        abandoned?.let { PatienceLeftDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) {
            PatienceEndDialog(
                what = stringResource(Str.cardsa_end_game_what),
                onEnd = onExit,
                onKeepPlaying = { confirmingEnd = false },
            )
        }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.cardsa_title_coronation), onBack = onExit, actions = endGameAction) { modifier ->
            dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.cardsa_dealing)) }
        }
        return
    }

    // A card picked to discard belongs to one decision: it is dropped once the
    // hand, the step or the seat on turn changes.
    var selectedId by remember(
        current.round,
        current.turn,
        current.turnStep,
        current.phase,
        current.handCounts.getOrElse(localSeat) { 0 },
    ) { mutableStateOf<Int?>(null) }

    val myTurn = legal.isNotEmpty()
    val drawing = myTurn && current.turnStep == CoronationTurnStep.DRAW

    ScreenScaffold(title = stringResource(Str.cardsa_title_coronation), onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val cardWidth = (minOf(maxWidth, maxHeight) * 0.16f).coerceIn(44.dp, 92.dp)
            // A short landscape screen cannot give the felt its share of what is
            // left, so the whole table scrolls instead and the felt keeps a floor.
            val compact = maxHeight < 480.dp

            Column(
                modifier = if (compact) {
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxSize()
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeaderRow(current, localSeat)
                OpponentStrip(current, localSeat)

                FeltTableSurface(
                    modifier = if (compact) {
                        Modifier.fillMaxWidth().heightIn(min = 160.dp)
                    } else {
                        Modifier.fillMaxWidth().weight(1f).heightIn(min = 120.dp)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    TableArea(
                        scrollable = !compact,
                        state = current,
                        cardWidth = cardWidth * 0.9f,
                        localSeat = localSeat,
                        drawEnabled = drawing,
                        canDrawStock = legal.contains(DrawStock),
                        canTakeDiscard = legal.contains(DrawDiscard),
                        onDrawStock = { controller.submit(DrawStock) },
                        onTakeDiscard = { controller.submit(DrawDiscard) },
                    )
                }

                TurnControls(
                    state = current,
                    legal = legal,
                    myTurn = myTurn,
                    selectedId = selectedId,
                    hand = current.hands.getOrNull(localSeat).orEmpty(),
                    onMove = { selectedId = null; controller.submit(it) },
                )

                SortChips(sort) { sort = it }

                HandRow(
                    state = current,
                    localSeat = localSeat,
                    legal = legal,
                    sort = sort,
                    cardWidth = cardWidth,
                    compact = compact,
                    selectedId = selectedId,
                    canPick = myTurn && current.turnStep == CoronationTurnStep.DISCARD,
                    onTap = { card -> selectedId = if (selectedId == card.id) null else card.id },
                )
            }

            if (current.phase == CoronationPhase.ROUND_OVER || current.phase == CoronationPhase.GAME_OVER) {
                RoundScoreDialog(
                    state = current,
                    localSeat = localSeat,
                    onContinue = { controller.confirmAdvance() },
                    onExit = onExit,
                )
            }
        }
    }
}

@Composable
private fun wildName(rank: CoronationRank): String = when (rank) {
    CoronationRank.JACK -> stringResource(Str.cardsa_cor_wild_jacks)
    CoronationRank.QUEEN -> stringResource(Str.cardsa_cor_wild_queens)
    CoronationRank.KING -> stringResource(Str.cardsa_cor_wild_kings)
    else -> stringResource(Str.cardsa_cor_wild_num, rank.value)
}

@Composable
private fun HeaderRow(state: CoronationState, localSeat: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.isTieBreaker) {
                    stringResource(Str.cardsa_cor_tiebreaker_round)
                } else {
                    stringResource(Str.cardsa_round_of, state.round + 1, state.totalRounds)
                },
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(Str.cardsa_crazy_left_in_stock, state.drawPileCount),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Str.cardsa_cor_your_score, state.scores.getOrElse(localSeat) { 0 }),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = wildName(state.wildRank),
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1C1B1F),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .background(WallaceGold, RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OpponentStrip(state: CoronationState, localSeat: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.activeSeats.filter { it != localSeat }.forEach { seat ->
            val count = state.handCounts.getOrElse(seat) { 0 }
            val playing = state.turn == seat &&
                (state.phase == CoronationPhase.PLAYING || state.phase == CoronationPhase.FINAL_TURNS)
            // Keep whoever is on turn in view, however many are at the table.
            val requester = remember { BringIntoViewRequester() }
            LaunchedEffect(playing, state.turn, state.phase) { if (playing) requester.bringIntoView() }
            val shape = RoundedCornerShape(8.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .bringIntoViewRequester(requester)
                    .then(
                        if (playing) {
                            Modifier
                                .background(MaterialTheme.colorScheme.primaryContainer, shape)
                                .border(1.dp, MaterialTheme.colorScheme.primary, shape)
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                ColourChip(
                    colour = seatColour(seat),
                    text = seatColour(seat).nameText(),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (playing) MaterialTheme.colorScheme.onPrimaryContainer else Color.Unspecified,
                    fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal,
                    dotSize = 8.dp,
                )
                Text(
                    text = stringResource(Str.cardsa_cor_points, state.scores.getOrElse(seat) { 0 }),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (playing) MaterialTheme.colorScheme.onPrimaryContainer else Color.Unspecified,
                )
                if (state.firstOutSeat == seat) {
                    Text(
                        text = stringResource(Str.cardsa_cor_out),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF1C1B1F),
                        modifier = Modifier
                            .background(WallaceGold, RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp),
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        repeat(count.coerceAtMost(8)) { CardBackView(width = 12.dp) }
                    }
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (playing) MaterialTheme.colorScheme.onPrimaryContainer else Color.Unspecified,
                    )
                }
            }
        }
    }
}

@Composable
private fun TableArea(
    state: CoronationState,
    cardWidth: Dp,
    localSeat: Int,
    scrollable: Boolean,
    drawEnabled: Boolean,
    canDrawStock: Boolean,
    canTakeDiscard: Boolean,
    onDrawStock: () -> Unit,
    onTakeDiscard: () -> Unit,
) {
    val wild = state.wildRank
    val highlight = LocalHighlightColor.current
    val shape = RoundedCornerShape(cardWidth * 0.12f)
    val emptyLabel = stringResource(Str.cardsa_crazy_empty)
    fun pileModifier(active: Boolean, onClick: () -> Unit) =
        if (active) {
            Modifier.border(2.dp, highlight, shape).clickable(onClick = onClick)
        } else {
            Modifier
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(Str.cardsa_crazy_stock),
                    style = MaterialTheme.typography.labelSmall,
                    color = Parchment,
                )
                if (state.drawPileCount == 0) {
                    EmptySpace(label = emptyLabel, width = cardWidth)
                } else {
                    Box(modifier = pileModifier(drawEnabled && canDrawStock, onDrawStock)) {
                        CardBackStack(count = state.drawPileCount, width = cardWidth)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(Str.cardsa_crazy_pile),
                    style = MaterialTheme.typography.labelSmall,
                    color = Parchment,
                )
                val pile = state.discardPile
                if (pile.isEmpty()) {
                    EmptySpace(label = emptyLabel, width = cardWidth)
                } else {
                    val takeable = drawEnabled && canTakeDiscard
                    // Room for the card underneath to peek out without being clipped.
                    Box(
                        modifier = Modifier
                            .padding(end = 6.dp, bottom = 6.dp)
                            .then(if (takeable) Modifier.clickable(onClick = onTakeDiscard) else Modifier),
                    ) {
                        if (pile.size > 1) {
                            val below = pile[pile.size - 2]
                            CoronationCardView(
                                card = below,
                                width = cardWidth,
                                isWild = below.isWild(wild),
                                modifier = Modifier.offset(x = 6.dp, y = 6.dp).rotate(3f),
                            )
                        }
                        val top = pile.last()
                        CoronationCardView(
                            card = top,
                            width = cardWidth,
                            isWild = top.isWild(wild),
                            selected = takeable,
                        )
                    }
                }
            }
        }

        if (state.phase == CoronationPhase.FINAL_TURNS) {
            val out = state.firstOutSeat
            Text(
                text = if (out == localSeat) {
                    stringResource(Str.cardsa_cor_final_you)
                } else {
                    stringResource(Str.cardsa_cor_final_other, out?.let { seatColour(it).nameText() }.orEmpty())
                },
                fontWeight = FontWeight.Bold,
                color = WallaceGold,
            )
            val laid = state.activeSeats.filter { state.laidMelds[it].isNotEmpty() }
            if (laid.isNotEmpty()) {
                Text(
                    text = stringResource(Str.cardsa_cor_on_table),
                    style = MaterialTheme.typography.labelSmall,
                    color = Parchment,
                )
                laid.forEach { seat ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ColourChip(
                            colour = seatColour(seat),
                            text = if (seat == localSeat) stringResource(Str.cardsa_you) else seatColour(seat).nameText(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Parchment,
                            dotSize = 8.dp,
                        )
                        MeldBoard(state.laidMelds[seat], wild, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** Melds laid on the table: each a short row of small cards, side by side so none is cut in half. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeldBoard(
    melds: List<CoronationMeld>,
    wild: CoronationRank,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 26.dp,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        melds.forEach { meld ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                meld.cards.forEach { card ->
                    CoronationCardView(
                        card = card,
                        width = cardWidth,
                        isWild = card.isWild(wild),
                        elevation = 0.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TurnControls(
    state: CoronationState,
    legal: List<CoronationMove>,
    myTurn: Boolean,
    selectedId: Int?,
    hand: List<CoronationCard>,
    onMove: (CoronationMove) -> Unit,
) {
    val inPlay = state.phase == CoronationPhase.PLAYING || state.phase == CoronationPhase.FINAL_TURNS
    if (!myTurn) {
        if (inPlay) {
            Text(
                text = stringResource(Str.cardsa_seat_to_play, seatColour(state.turn).nameText()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        return
    }
    val tight = PaddingValues(horizontal = 8.dp, vertical = 8.dp)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (state.turnStep == CoronationTurnStep.DRAW) {
            Text(stringResource(Str.cardsa_cor_draw_prompt), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (legal.contains(DrawStock)) {
                    Button(onClick = { onMove(DrawStock) }, modifier = Modifier.weight(1f), contentPadding = tight) {
                        Text(stringResource(Str.cardsa_cor_draw_stock), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val top = state.discardPile.lastOrNull()
                if (top != null && legal.contains(DrawDiscard)) {
                    OutlinedButton(onClick = { onMove(DrawDiscard) }, modifier = Modifier.weight(1f), contentPadding = tight) {
                        Text(stringResource(Str.cardsa_cor_take_card, top.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            return
        }

        val picked = hand.firstOrNull { it.id == selectedId }
        if (state.phase == CoronationPhase.PLAYING) {
            val goOuts = legal.filterIsInstance<GoOut>()
            if (goOuts.isNotEmpty()) {
                Text(
                    text = stringResource(Str.cardsa_cor_can_go_out),
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (picked == null) {
                Text(stringResource(Str.cardsa_cor_tap_to_discard), style = MaterialTheme.typography.bodyMedium)
                return
            }
            val out = goOuts.firstOrNull { it.discardCardId == picked.id }
            if (out != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onMove(out) }, modifier = Modifier.weight(1f), contentPadding = tight) {
                        Text(stringResource(Str.cardsa_cor_go_out, picked.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onMove(Discard(picked.id)) },
                        modifier = Modifier.weight(1f),
                        contentPadding = tight,
                    ) {
                        Text(stringResource(Str.cardsa_cor_discard_only), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                Button(onClick = { onMove(Discard(picked.id)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Str.cardsa_cor_discard_card, picked.label))
                }
            }
        } else {
            if (picked == null) {
                Text(stringResource(Str.cardsa_cor_tap_to_discard), style = MaterialTheme.typography.bodyMedium)
                return
            }
            val finish = legal.filterIsInstance<FinishFinalTurn>().firstOrNull { it.discardCardId == picked.id }
            if (finish != null) {
                val laid = finish.melds.flatMap { it.cards }.map { it.id }.toSet()
                val points = hand
                    .filter { it.id != picked.id && it.id !in laid }
                    .sumOf { it.points(state.wildRank) }
                if (finish.melds.isEmpty()) {
                    Text(
                        text = stringResource(Str.cardsa_cor_no_melds_preview, points),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { onMove(finish) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(Str.cardsa_cor_discard_card, picked.label))
                    }
                } else {
                    Text(
                        text = pluralStringResource(Plr.cardsa_cor_lay_down_preview, finish.melds.size, finish.melds.size, points),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(onClick = { onMove(finish) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(Str.cardsa_cor_lay_down_discard, picked.label))
                    }
                }
            }
        }
    }
}

@Composable
private fun SortChips(sort: HandSort, onSelect: (HandSort) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(Str.cardsa_cor_sort_label), style = MaterialTheme.typography.labelMedium)
        listOf(
            HandSort.MELDS to Str.cardsa_cor_sort_melds,
            HandSort.RANK to Str.cardsa_cor_sort_rank,
            HandSort.SUIT to Str.cardsa_cor_sort_suit,
        ).forEach { (mode, label) ->
            FilterChip(
                selected = sort == mode,
                onClick = { onSelect(mode) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

/** The hand in the order it is shown, and which meld each card belongs to when sorted by melds. */
private class HandLayout(val cards: List<CoronationCard>, val groupOf: Map<Int, Int>)

private fun layoutHand(hand: List<CoronationCard>, wild: CoronationRank, sort: HandSort): HandLayout {
    val byRank = compareBy<CoronationCard> { it.isJoker }.thenBy { it.rank.value }.thenBy { it.suit?.ordinal ?: 0 }
    return when (sort) {
        HandSort.RANK -> HandLayout(hand.sortedWith(byRank), emptyMap())
        HandSort.SUIT -> HandLayout(
            hand.sortedWith(compareBy<CoronationCard> { it.isJoker }.thenBy { it.suit?.ordinal ?: 0 }.thenBy { it.rank.value }),
            emptyMap(),
        )

        HandSort.MELDS -> {
            val solution = CoronationMeldSolver.solveBestMelds(hand, wild)
            val groups = HashMap<Int, Int>()
            solution.melds.forEachIndexed { index, meld -> meld.cards.forEach { groups[it.id] = index } }
            HandLayout(
                solution.melds.flatMap { it.cards } + solution.unusedCards.sortedWith(byRank),
                groups,
            )
        }
    }
}

@Composable
private fun HandRow(
    state: CoronationState,
    localSeat: Int,
    legal: List<CoronationMove>,
    sort: HandSort,
    cardWidth: Dp,
    compact: Boolean,
    selectedId: Int?,
    canPick: Boolean,
    onTap: (CoronationCard) -> Unit,
) {
    val hand = state.hands.getOrNull(localSeat).orEmpty()
    val wild = state.wildRank
    val layout = remember(hand, wild, sort) { layoutHand(hand, wild, sort) }
    val goOutIds = remember(legal) { legal.filterIsInstance<GoOut>().map { it.discardCardId }.toSet() }

    Column {
        Text(stringResource(Str.cardsa_cor_your_hand), style = MaterialTheme.typography.labelLarge)
        if (hand.isEmpty()) Text("—", style = MaterialTheme.typography.bodySmall)
        CardHand(
            cards = layout.cards,
            preferredCardWidth = cardWidth,
            // Inside a scrolling table the hand gets a fixed height of its own.
            modifier = (if (compact) Modifier.height(cardWidth / CARD_ASPECT + 24.dp) else Modifier)
                .padding(vertical = 4.dp),
            liftFraction = 0.14f,
            minCardWidth = 46.dp,
            minStep = 28.dp,
            isSelected = { it.id == selectedId },
        ) { card, width ->
            val group = layout.groupOf[card.id]
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // Never dimmed: the hand has to stay readable while it is not your turn.
                CoronationCardView(
                    card = card,
                    width = width,
                    isWild = card.isWild(wild),
                    selected = card.id == selectedId,
                    badge = if (canPick && card.id in goOutIds) stringResource(Str.cardsa_cor_go_badge) else null,
                    onClick = if (canPick) ({ onTap(card) }) else null,
                )
                Box(
                    modifier = Modifier
                        .width(width * 0.8f)
                        .height(4.dp)
                        .then(
                            if (group != null) {
                                Modifier.background(GroupBands[group % GroupBands.size], RoundedCornerShape(2.dp))
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }
    }
}

/** What everyone was left holding, and where the totals now stand. */
@Composable
private fun RoundScoreDialog(
    state: CoronationState,
    localSeat: Int,
    onContinue: () -> Unit,
    onExit: () -> Unit,
) {
    var dismissed by remember(state.round, state.phase, state.isTieBreaker) { mutableStateOf(false) }
    if (dismissed) return

    val gameOver = state.phase == CoronationPhase.GAME_OVER
    val wild = state.wildRank
    // Everyone is listed at the end, finalists of a tie-breaker first.
    val standings = if (gameOver) {
        val everyone = state.scores.indices.toList()
        everyone.filter { it in state.activeSeats }.sortedBy { state.scores[it] } +
            everyone.filter { it !in state.activeSeats }.sortedBy { state.scores[it] }
    } else {
        state.activeSeats.sortedBy { state.scores[it] }
    }
    val breakerNext = !gameOver && state.round == state.totalRounds - 1 && !state.isTieBreaker

    AlertDialog(
        onDismissRequest = { },
        title = {
            Text(
                if (gameOver) {
                    stringResource(Str.cardsa_wizard_final_score)
                } else if (state.isTieBreaker) {
                    stringResource(Str.cardsa_cor_tiebreaker_round)
                } else {
                    stringResource(Str.cardsa_round_of, state.round + 1, state.totalRounds)
                },
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val out = state.firstOutSeat
                Text(
                    text = when {
                        out == null -> stringResource(Str.cardsa_cor_called)
                        out == localSeat -> stringResource(Str.cardsa_crazy_you_went_out)
                        else -> stringResource(Str.cardsa_crazy_seat_went_out, seatColour(out).nameText())
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (gameOver) {
                    val winners = state.leaders.filter { it in state.activeSeats }
                    Text(
                        text = when {
                            winners.size != 1 -> stringResource(Str.cardsa_cor_shared)
                            winners.single() == localSeat -> stringResource(Str.cardsa_cor_you_win)
                            else -> stringResource(Str.cardsa_cor_seat_wins, seatColour(winners.single()).nameText())
                        },
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                standings.forEach { seat ->
                    val you = seat == localSeat
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ColourChip(
                                colour = seatColour(seat),
                                text = if (you) stringResource(Str.cardsa_you) else seatColour(seat).nameText(),
                                modifier = Modifier.weight(1f),
                                fontWeight = if (you) FontWeight.Bold else FontWeight.Normal,
                            )
                            Text(
                                text = stringResource(Str.cardsa_cor_round_points, state.roundScores[seat]),
                                modifier = Modifier.padding(end = 12.dp),
                            )
                            Text(stringResource(Str.cardsa_cor_total, state.scores[seat]), fontWeight = FontWeight.Bold)
                        }
                        if (state.laidMelds[seat].isNotEmpty()) {
                            Text(stringResource(Str.cardsa_cor_laid_down), style = MaterialTheme.typography.labelSmall)
                            MeldBoard(state.laidMelds[seat], wild)
                        }
                        if (state.unusedCards[seat].isNotEmpty()) {
                            Text(stringResource(Str.cardsa_cor_unused), style = MaterialTheme.typography.labelSmall)
                            MeldBoard(
                                melds = state.unusedCards[seat].map {
                                    CoronationMeld(org.prolibertate.games.game.coronation.CoronationMeldType.BOOK, listOf(it))
                                },
                                wild = wild,
                            )
                        }
                    }
                }
                Text(stringResource(Str.cardsa_golf_lowest_wins), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                if (gameOver) onExit() else onContinue()
            }) {
                Text(
                    stringResource(
                        when {
                            gameOver -> Str.cardsa_back_to_menu
                            breakerNext -> Str.cardsa_cor_deal_tiebreaker
                            else -> Str.cardsa_deal_next_round
                        },
                    ),
                )
            }
        },
    )
}
