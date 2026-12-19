package org.prolibertate.games.ui.game

import org.prolibertate.games.ui.common.ColourChip
import org.prolibertate.games.ui.common.nameText
import org.prolibertate.games.game.engine.seatColour
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr
import org.prolibertate.games.i18n.StringKey

import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.golf.DiscardAndFlip
import org.prolibertate.games.game.golf.DiscardOnly
import org.prolibertate.games.game.golf.DrawFromDiscard
import org.prolibertate.games.game.golf.DrawFromStock
import org.prolibertate.games.game.golf.GolfMove
import org.prolibertate.games.game.golf.GolfPhase
import org.prolibertate.games.game.golf.GolfState
import org.prolibertate.games.game.golf.ReplaceCard
import org.prolibertate.games.game.golf.RevealCard
import org.prolibertate.games.game.golf.golfValue
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.CardBackView
import org.prolibertate.games.ui.common.PlayingCardView
import org.prolibertate.games.ui.theme.Parchment
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.LocalHighlightColor

/** What tapping one of your own cards will do once you're holding a card. */
private enum class PlaceMode(val labelRes: StringKey) {
    SWAP(Str.cardsa_golf_swap_it_in),
    THROW(Str.cardsa_golf_throw_and_flip),
}

/**
 * The Golf table.
 *
 * The grid is the game, so it gets the space: your own cards are large and
 * tappable, everyone else's are small. Face-down cards are drawn as backs —
 * including your own, which you genuinely have not seen.
 */
@Composable
fun GolfScreen(
    controller: MatchController<GolfState, GolfMove>,
    localSeat: Int,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val abandoned by controller.abandoned.collectAsState()
    var confirmingEnd by remember { mutableStateOf(false) }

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
    val legal by controller.legalMoves.collectAsState()
    var mode by remember { mutableStateOf(PlaceMode.SWAP) }

    val current = state
    if (current == null) {
        ScreenScaffold(title = "Golf", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.cardsa_dealing)) }
        }
        return
    }

    ScreenScaffold(title = "Golf", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val shortest = minOf(maxWidth, maxHeight)
            val otherCard = (shortest * 0.07f).coerceIn(20.dp, 40.dp)
            // The player's own grid has to fit the window in both directions: the
            // width caps what a row of columns may take (each cell also carries
            // 2dp of padding a side and the felt 10dp), the height caps what the
            // whole stack of stock, opponents and rows may add up to. If even the
            // smallest card does not fit vertically the column scrolls rather than
            // cutting the grid off.
            val cols = current.options.cols
            val rows = current.options.rows
            val widthCap = (maxWidth - 20.dp - 4.dp * (cols - 1)) / cols - 4.dp
            val opponentsHeight = otherCard * 1.4f * rows + 4.dp * rows + 20.dp
            val heightCap = (maxHeight - 234.dp - 10.dp * rows - opponentsHeight) / (1.4f * (1 + rows))
            val ownCard = minOf((shortest * 0.16f).coerceIn(40.dp, 84.dp), widthCap, maxOf(heightCap, 28.dp))
                .coerceAtLeast(20.dp)

            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScoreLine(current, localSeat)

                FeltTableSurface(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        StockAndDiscard(current, localSeat, legal, ownCard) { controller.submit(it) }
                    }
                }

                OpponentGrids(current, localSeat, otherCard)

                if (current.phase == GolfPhase.PLACE && legal.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaceMode.entries.forEach { option ->
                            val enabled = option == PlaceMode.SWAP ||
                                legal.any { it is DiscardAndFlip }
                            FilterChip(
                                selected = mode == option,
                                enabled = enabled,
                                onClick = { mode = option },
                                label = { Text(stringResource(option.labelRes)) },
                            )
                        }
                    }
                    // Only offered on your last face-down card, and only with
                    // the option switched on in setup.
                    if (legal.contains(DiscardOnly)) {
                        OutlinedButton(
                            onClick = { controller.submit(DiscardOnly) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(Str.cardsa_golf_putt))
                        }
                    }
                }

                FeltTableSurface(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        OwnGrid(
                            state = current,
                            localSeat = localSeat,
                            cardWidth = ownCard,
                            legal = legal,
                            mode = mode,
                            onMove = { controller.submit(it); mode = PlaceMode.SWAP },
                        )
                    }
                }
            }

            // The card is read before the next one is dealt, so the scoreboard
            // is a dialog the players dismiss rather than a line that flashes by.
            if (current.phase == GolfPhase.HOLE_OVER || current.phase == GolfPhase.GAME_OVER) {
                ScoreCardDialog(
                    state = current,
                    localSeat = localSeat,
                    onContinue = { controller.confirmAdvance() },
                    onExit = onExit,
                )
            }
        }
    }
}

/**
 * The card at the end of a hole: this hole's strokes and the running total for
 * everyone, lowest first.
 */
@Composable
private fun ScoreCardDialog(
    state: GolfState,
    localSeat: Int,
    onContinue: () -> Unit,
    onExit: () -> Unit,
) {
    var dismissed by remember(state.hole, state.phase) { mutableStateOf(false) }
    if (dismissed) return

    val finalHole = state.phase == GolfPhase.GAME_OVER
    val standings = (0 until state.options.playerCount).sortedBy { state.scores[it] }

    AlertDialog(
        onDismissRequest = { },
        title = {
            Text(
                if (finalHole) {
                    stringResource(Str.cardsa_golf_final_card)
                } else {
                    stringResource(Str.cardsa_golf_hole_of, state.hole + 1, state.options.holes)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(Str.cardsa_col_player), modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Text(stringResource(Str.cardsa_golf_col_hole), fontWeight = FontWeight.Bold)
                    Text("  " + stringResource(Str.cardsa_col_total), fontWeight = FontWeight.Bold)
                }
                standings.forEach { seat ->
                    val you = seat == localSeat
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ColourChip(
                            colour = seatColour(seat),
                            text = if (you) stringResource(Str.cardsa_you) else seatColour(seat).nameText(),
                            modifier = Modifier.weight(1f),
                            fontWeight = if (you) FontWeight.Bold else FontWeight.Normal,
                        )
                        Text("${state.holeScores[seat]}")
                        Text("  ${state.scores[seat]}",
                            fontWeight = if (you) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                Text(
                    text = if (finalHole) {
                        stringResource(Str.cardsa_golf_lowest_wins_seat, seatColour(standings.first()).nameText())
                    } else {
                        stringResource(Str.cardsa_golf_lowest_wins)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                if (finalHole) onExit() else onContinue()
            }) {
                Text(
                    stringResource(if (finalHole) Str.cardsa_back_to_menu else Str.cardsa_golf_deal_next_hole),
                )
            }
        },
    )
}

@Composable
private fun ScoreLine(state: GolfState, localSeat: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(stringResource(Str.cardsa_golf_hole_of, state.hole + 1, state.options.holes), fontWeight = FontWeight.Bold)
            Text(
                text = stringResource(Str.cardsa_golf_your_total, state.scores[localSeat]),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        state.closedBy?.let {
            Text(
                text = if (it == localSeat) {
                    stringResource(Str.cardsa_golf_you_closed)
                } else {
                    stringResource(Str.cardsa_golf_seat_out, seatColour(it).nameText())
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun StockAndDiscard(
    state: GolfState,
    localSeat: Int,
    legal: List<GolfMove>,
    cardWidth: Dp,
    onMove: (GolfMove) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(Str.cardsa_golf_stock), style = MaterialTheme.typography.labelSmall, color = Parchment)
            // Drawing the pack rather than one back also means an empty stock
            // now looks empty, where before it showed a card that was not there.
            if (state.stock.isEmpty()) {
                Text(stringResource(Str.cardsa_golf_empty), style = MaterialTheme.typography.labelSmall, color = Parchment.copy(alpha = 0.75f))
            } else {
                CardBackStack(count = state.stock.size, width = cardWidth)
            }
            if (legal.contains(DrawFromStock)) {
                Button(onClick = { onMove(DrawFromStock) }) { Text(stringResource(Str.cardsa_golf_draw)) }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(Str.cardsa_golf_discard), style = MaterialTheme.typography.labelSmall, color = Parchment)
            CardPile(cards = state.discard, width = cardWidth)
            if (legal.contains(DrawFromDiscard)) {
                Button(onClick = { onMove(DrawFromDiscard) }) { Text(stringResource(Str.cardsa_golf_take)) }
            }
        }

        state.drawn?.let { drawn ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Str.cardsa_golf_holding), style = MaterialTheme.typography.labelSmall, color = Parchment)
                PlayingCardView(card = drawn, width = cardWidth, selected = true)
                Text(
                    text = stringResource(Str.cardsa_golf_worth, golfValue(drawn)),
                    style = MaterialTheme.typography.labelSmall,
                    color = Parchment,
                )
            }
        }

        if (state.phase == GolfPhase.DRAW && state.turn != localSeat) {
            Text(
                text = stringResource(Str.cardsa_seat_playing, seatColour(state.turn).nameText()),
                color = Parchment,
            )
        }
    }
}

@Composable
private fun OwnGrid(
    state: GolfState,
    localSeat: Int,
    cardWidth: Dp,
    legal: List<GolfMove>,
    mode: PlaceMode,
    onMove: (GolfMove) -> Unit,
) {
    val options = state.options
    val replacements = legal.filterIsInstance<ReplaceCard>().map { it.index }.toSet()
    val flips = legal.filterIsInstance<DiscardAndFlip>().map { it.index }.toSet()
    val reveals = legal.filterIsInstance<RevealCard>().map { it.index }.toSet()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = when {
                state.phase == GolfPhase.SETUP && reveals.isNotEmpty() -> {
                    val left = state.options.startingReveals - state.revealed[localSeat].count { it }
                    pluralStringResource(Plr.cardsa_golf_choose_more, left, left)
                }

                state.phase == GolfPhase.SETUP -> stringResource(Str.cardsa_wait_others)

                state.phase == GolfPhase.PLACE && mode == PlaceMode.SWAP ->
                    stringResource(Str.cardsa_golf_tap_swap)

                state.phase == GolfPhase.PLACE ->
                    stringResource(Str.cardsa_golf_tap_flip)

                else -> stringResource(Str.cardsa_golf_your_cards)
            },
            style = MaterialTheme.typography.labelLarge,
            color = Parchment,
        )
        for (row in 0 until options.rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (col in 0 until options.cols) {
                    val index = row * options.cols + col
                    val tappable = if (state.phase == GolfPhase.SETUP) {
                        index in reveals
                    } else {
                        when (mode) {
                            PlaceMode.SWAP -> index in replacements
                            PlaceMode.THROW -> index in flips
                        }
                    }
                    GridCard(
                        card = state.grids[localSeat].getOrNull(index),
                        faceUp = state.revealed[localSeat].getOrElse(index) { false },
                        width = cardWidth,
                        tappable = tappable,
                        onClick = {
                            when {
                                state.phase == GolfPhase.SETUP -> onMove(RevealCard(index))
                                mode == PlaceMode.SWAP -> onMove(ReplaceCard(index))
                                else -> onMove(DiscardAndFlip(index))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GridCard(
    card: org.prolibertate.games.game.cards.Card?,
    faceUp: Boolean,
    width: Dp,
    tappable: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(width * 0.12f)
    val highlight = LocalHighlightColor.current
    Box(
        modifier = Modifier
            .clip(shape)
            .border(
                width = if (tappable) 3.dp else 0.dp,
                color = if (tappable) {
                    highlight
                } else {
                    androidx.compose.ui.graphics.Color.Transparent
                },
                shape = shape,
            )
            .then(if (tappable) Modifier.clickable { onClick() } else Modifier)
            .padding(2.dp),
    ) {
        if (faceUp && card != null) {
            PlayingCardView(card = card, width = width)
        } else {
            CardBackView(width = width)
        }
    }
}

@Composable
private fun OpponentGrids(state: GolfState, localSeat: Int, cardWidth: Dp) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        (0 until state.options.playerCount)
            .filter { it != localSeat }
            .forEach { seat ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ColourChip(
                        colour = seatColour(seat),
                        text = seatColour(seat).nameText(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (seat == state.turn) FontWeight.Bold else FontWeight.Normal,
                        dotSize = 8.dp,
                    )
                    for (row in 0 until state.options.rows) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (col in 0 until state.options.cols) {
                                val index = row * state.options.cols + col
                                val faceUp = state.revealed[seat].getOrElse(index) { false }
                                if (faceUp) {
                                    PlayingCardView(
                                        card = state.grids[seat][index],
                                        width = cardWidth,
                                    )
                                } else {
                                    CardBackView(width = cardWidth)
                                }
                            }
                        }
                    }
                }
            }
    }
}
