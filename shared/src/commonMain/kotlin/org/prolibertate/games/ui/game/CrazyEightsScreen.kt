package org.prolibertate.games.ui.game

import org.prolibertate.games.ui.common.ColourChip
import org.prolibertate.games.ui.common.nameText
import org.prolibertate.games.game.engine.seatColour
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.i18n.AppText
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.crazyeights.CrazyEightsMove
import org.prolibertate.games.game.crazyeights.CrazyEightsPhase
import org.prolibertate.games.game.crazyeights.CrazyEightsState
import org.prolibertate.games.game.crazyeights.DrawCard
import org.prolibertate.games.game.crazyeights.PassTurn
import org.prolibertate.games.game.crazyeights.PlayCard
import org.prolibertate.games.game.crazyeights.crazyEightsPenalty
import org.prolibertate.games.game.crazyeights.isWild
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.CardBackView
import org.prolibertate.games.ui.common.PlayingCardView

/**
 * The Crazy 8s table.
 *
 * The one thing this screen has to get right is that the suit being followed is
 * not always the suit on top of the pile — an eight changes it — so the suit in
 * force is stated in words rather than left to be read off the card.
 */
@Composable
fun CrazyEightsScreen(
    controller: MatchController<CrazyEightsState, CrazyEightsMove>,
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

    // Playing an eight is two decisions: the card, then the suit it turns the
    // game to. The card is held here while the suit is chosen.
    var pendingWild by remember { mutableStateOf<Card?>(null) }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.cardsa_title_crazy), onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.cardsa_dealing)) }
        }
        return
    }

    ScreenScaffold(title = stringResource(Str.cardsa_title_crazy), onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val cardWidth = (minOf(maxWidth, maxHeight) * 0.16f).coerceIn(44.dp, 92.dp)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScoreLine(current, localSeat)

                FeltTableSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    PileArea(current, cardWidth)
                }

                OpponentCounts(current, localSeat)

                if (current.phase == CrazyEightsPhase.PLAYING) {
                    TurnControls(
                        state = current,
                        localSeat = localSeat,
                        legal = legal,
                        pendingWild = pendingWild,
                        onCancelWild = { pendingWild = null },
                        onMove = { pendingWild = null; controller.submit(it) },
                    )
                }

                HandRow(
                    state = current,
                    localSeat = localSeat,
                    legal = legal,
                    cardWidth = cardWidth,
                    pendingWild = pendingWild,
                    onTap = { card ->
                        if (isWild(card)) {
                            pendingWild = if (pendingWild == card) null else card
                        } else {
                            pendingWild = null
                            controller.submit(PlayCard(card))
                        }
                    },
                )
            }

            if (current.phase != CrazyEightsPhase.PLAYING) {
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
private fun ScoreLine(state: CrazyEightsState, localSeat: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                text = stringResource(Str.cardsa_round_of, state.roundNumber + 1, state.options.roundsToPlay),
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(Str.cardsa_crazy_penalty_so_far, state.scores[localSeat]),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(stringResource(Str.cardsa_crazy_play_suit, state.suitInForce.symbol), fontWeight = FontWeight.Bold)
            Text(
                text = stringResource(Str.cardsa_crazy_left_in_stock, state.stock.size),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PileArea(state: CrazyEightsState, cardWidth: Dp) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(Str.cardsa_crazy_stock),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                if (state.stock.isEmpty()) {
                    Text(
                        text = stringResource(Str.cardsa_crazy_empty),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    // A pack, not a single back: the stock is the one thing on
                    // this screen that is visibly a stack of card, and drawing
                    // it as one is most of what makes the table look real.
                    CardBackStack(count = state.stock.size, width = cardWidth)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(Str.cardsa_crazy_pile),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
                // The discard heap rather than only its top card, so a card
                // played onto it lands on something.
                CardPile(cards = state.discard, width = cardWidth)
            }
        }
        // An eight on top says nothing about what may be played next, so the
        // suit in force is spelled out under the pile.
        Text(
            text = stringResource(
                Str.cardsa_crazy_following,
                state.suitInForce.symbol,
                cardsaSuitName(state.suitInForce).lowercase(),
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun OpponentCounts(state: CrazyEightsState, localSeat: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        (0 until state.options.playerCount)
            .filter { it != localSeat }
            .forEach { seat ->
                val count = state.handCounts.getOrElse(seat) { 0 }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ColourChip(
                        colour = seatColour(seat),
                        text = seatColour(seat).nameText(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (seat == state.turn) FontWeight.Bold else FontWeight.Normal,
                        dotSize = 8.dp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        repeat(count.coerceAtMost(8)) { CardBackView(width = 12.dp) }
                    }
                    Text("$count", style = MaterialTheme.typography.labelSmall)
                }
            }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TurnControls(
    state: CrazyEightsState,
    localSeat: Int,
    legal: List<CrazyEightsMove>,
    pendingWild: Card?,
    onCancelWild: () -> Unit,
    onMove: (CrazyEightsMove) -> Unit,
) {
    if (legal.isEmpty()) {
        Text(stringResource(Str.cardsa_seat_to_play, seatColour(state.turn).nameText()), style = MaterialTheme.typography.bodySmall)
        return
    }

    if (pendingWild != null) {
        val suits = legal.filterIsInstance<PlayCard>()
            .filter { it.card == pendingWild }
            .mapNotNull { move -> move.nominatedSuit?.let { it to move } }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Str.cardsa_crazy_name_the_suit, pendingWild.label), fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                suits.forEach { (suit, move) ->
                    Button(onClick = { onMove(move) }) {
                        Text("${suit.symbol} ${cardsaSuitName(suit).lowercase()}")
                    }
                }
            }
            OutlinedButton(onClick = onCancelWild, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Str.cardsa_crazy_pick_different))
            }
        }
        return
    }

    val canDraw = legal.contains(DrawCard)
    val canPass = legal.contains(PassTurn)
    val playable = legal.filterIsInstance<PlayCard>().isNotEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = when {
                playable -> stringResource(Str.cardsa_crazy_your_turn_tap)
                canDraw -> stringResource(Str.cardsa_crazy_nothing_to_play)
                else -> stringResource(Str.cardsa_crazy_nothing_nothing)
            },
            fontWeight = FontWeight.Bold,
        )
        if (canDraw) {
            Button(onClick = { onMove(DrawCard) }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (state.options.drawUntilPlayable) {
                        stringResource(Str.cardsa_crazy_draw_until)
                    } else {
                        stringResource(Str.cardsa_crazy_draw_a_card)
                    }
                )
            }
        }
        if (canPass) {
            OutlinedButton(onClick = { onMove(PassTurn) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Str.cardsa_pass))
            }
        }
    }
}

@Composable
private fun HandRow(
    state: CrazyEightsState,
    localSeat: Int,
    legal: List<CrazyEightsMove>,
    cardWidth: Dp,
    pendingWild: Card?,
    onTap: (Card) -> Unit,
) {
    val hand = state.hands.getOrNull(localSeat).orEmpty()
    val playable = legal.filterIsInstance<PlayCard>().map { it.card }.toSet()

    Column {
        Text(
            text = stringResource(Str.cardsa_crazy_hand_penalties, hand.sumOf { crazyEightsPenalty(it) }),
            style = MaterialTheme.typography.labelLarge,
        )
        if (hand.isEmpty()) Text("—", style = MaterialTheme.typography.bodySmall)
        CardHand(
            cards = hand,
            preferredCardWidth = cardWidth,
            modifier = Modifier.padding(vertical = 4.dp),
            tiltDegrees = HAND_TILT_DEGREES,
            isSelected = { it == pendingWild },
        ) { card, width ->
            val canPlay = card in playable
            PlayingCardView(
                card = card,
                width = width,
                enabled = canPlay,
                selected = card == pendingWild,
                caption = if (isWild(card)) stringResource(Str.cardsa_crazy_wild) else null,
                modifier = Modifier.rotate(handTilt(cardSeed(card))),
                onClick = { onTap(card) },
            )
        }
    }
}

/** The card at the end of a round: what everyone was caught holding. */
@Composable
private fun RoundScoreDialog(
    state: CrazyEightsState,
    localSeat: Int,
    onContinue: () -> Unit,
    onExit: () -> Unit,
) {
    var dismissed by remember(state.roundNumber, state.phase) { mutableStateOf(false) }
    if (dismissed) return

    val finalRound = state.phase == CrazyEightsPhase.GAME_OVER
    val standings = (0 until state.options.playerCount).sortedBy { state.scores[it] }

    AlertDialog(
        onDismissRequest = { },
        title = {
            Text(
                if (finalRound) {
                    stringResource(Str.cardsa_wizard_final_score)
                } else {
                    stringResource(Str.cardsa_round_of, state.roundNumber + 1, state.options.roundsToPlay)
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = state.roundWinner?.let {
                        if (it == localSeat) {
                            stringResource(Str.cardsa_crazy_you_went_out)
                        } else {
                            stringResource(Str.cardsa_crazy_seat_went_out, seatColour(it).nameText())
                        }
                    } ?: stringResource(Str.cardsa_crazy_blocked),
                    style = MaterialTheme.typography.bodyMedium,
                )
                standings.forEach { seat ->
                    val you = seat == localSeat
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ColourChip(
                            colour = seatColour(seat),
                            text = if (you) stringResource(Str.cardsa_you) else seatColour(seat).nameText(),
                            modifier = Modifier.weight(1f),
                            fontWeight = if (you) FontWeight.Bold else FontWeight.Normal,
                        )
                        Text("${state.scores[seat]}")
                    }
                }
                Text(stringResource(Str.cardsa_crazy_lowest_wins), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                if (finalRound) onExit() else onContinue()
            }) {
                Text(
                    stringResource(if (finalRound) Str.cardsa_back_to_menu else Str.cardsa_deal_next_round),
                )
            }
        },
    )
}
