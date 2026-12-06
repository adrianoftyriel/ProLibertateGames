package org.prolibertate.games.ui.game

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.prolibertate.games.R
import org.prolibertate.games.i18n.AppText
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.wizard.ChooseTrump
import org.prolibertate.games.game.wizard.MakeBid
import org.prolibertate.games.game.wizard.PlayCard
import org.prolibertate.games.game.wizard.WizardMove
import org.prolibertate.games.game.wizard.WizardPhase
import org.prolibertate.games.game.wizard.WizardState
import org.prolibertate.games.game.wizard.isJester
import org.prolibertate.games.game.wizard.isWizardCard
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.PlayingCardView
import org.prolibertate.games.ui.common.iconRes
import org.prolibertate.games.ui.theme.CardBlack
import org.prolibertate.games.ui.theme.CardRed

/**
 * The Wizard table.
 *
 * Three to six can play, so seats are placed round a circle rather than at four
 * fixed edges: you are always at the bottom and everyone else is spaced out from
 * there, which keeps the same layout code working at every table size.
 */
@Composable
fun WizardScreen(
    controller: MatchController<WizardState, WizardMove>,
    localSeat: Int,
    trickHoldMillis: Long,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val abandoned by controller.abandoned.collectAsState()
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(R.string.cardsa_end_game)) }
    }
    val dialogs: @Composable () -> Unit = {
        abandoned?.let { PatienceLeftDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) {
            PatienceEndDialog(
                what = stringResource(R.string.cardsa_end_game_what),
                onEnd = onExit,
                onKeepPlaying = { confirmingEnd = false },
            )
        }
    }
    val legal by controller.legalMoves.collectAsState()
    val notice by controller.notice.collectAsState()

    val current = state
    if (current == null) {
        ScreenScaffold(title = "Wizard", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.cardsa_dealing)) }
        }
        return
    }

    ScreenScaffold(title = "Wizard", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val cardWidth = (minOf(maxWidth, maxHeight) * 0.14f).coerceIn(40.dp, 88.dp)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoundBar(current, localSeat)
                BidTally(current, localSeat)

                FeltTableSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    TrickArea(current, localSeat, cardWidth, trickHoldMillis)
                }

                notice?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

                if (current.phase == WizardPhase.BIDDING) {
                    BiddingControls(current, localSeat, legal) { controller.submit(it) }
                }

                HandRow(current, localSeat, legal, cardWidth) { controller.submit(it) }
            }

            if (current.phase == WizardPhase.ROUND_OVER || current.phase == WizardPhase.GAME_OVER) {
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
private fun RoundBar(state: WizardState, localSeat: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.cardsa_round_of, state.round + 1, state.options.totalRounds()) +
                    " — " +
                    pluralStringResource(R.plurals.cardsa_wizard_cards_count, state.cardsThisRound, state.cardsThisRound),
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.cardsa_your_score, state.scores[localSeat]),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val pillShape = RoundedCornerShape(8.dp)
            Row(
                modifier = Modifier
                    .clip(pillShape)
                    .background(Color(0xFFFFFDF8))
                    .border(1.dp, Color(0x33000000), pillShape)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val suit = state.trump
                if (suit != null) {
                    val suitColor = if (suit.isRed) CardRed else CardBlack
                    Icon(
                        painter = painterResource(suit.iconRes()),
                        contentDescription = cardsaSuitName(suit),
                        tint = suitColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.cardsa_trump),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = CardBlack,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.cardsa_no_trump),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = CardBlack,
                    )
                }
            }
            state.trumpCard?.let {
                PlayingCardView(card = it, width = 34.dp)
            }
        }
    }
}

/** Everyone's bid against what they have actually taken — the whole game in a row. */
@Composable
private fun BidTally(state: WizardState, localSeat: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        (0 until state.options.playerCount).forEach { seat ->
            val bid = state.bids[seat]
            val won = state.tricksWon[seat]
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = seatLabel(seat, localSeat),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (seat == state.turn) FontWeight.Bold else FontWeight.Normal,
                )
                Text(
                    text = bid?.let { "$won / $it" } ?: "—",
                    style = MaterialTheme.typography.labelLarge,
                    // Green while the bid is still on, red once it cannot be made.
                    color = when {
                        bid == null -> MaterialTheme.colorScheme.onSurface
                        won == bid -> MaterialTheme.colorScheme.primary
                        won > bid -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}

/** Seats are named by how far round the table they sit from you. */
private fun seatLabel(seat: Int, localSeat: Int): String =
    if (seat == localSeat) AppText.get(R.string.cardsa_you) else AppText.get(R.string.cardsa_seat_n, seat)

@Composable
private fun TrickArea(
    state: WizardState,
    localSeat: Int,
    cardWidth: Dp,
    trickHoldMillis: Long,
) {
    val players = state.options.playerCount
    val sweeping = state.trick.isEmpty() && state.completedTrick.isNotEmpty()
    val cardsOnTable = if (sweeping) state.completedTrick else state.trick

    var sweepStarted by remember(state.completedTrick) { mutableStateOf(false) }
    LaunchedEffect(state.completedTrick) {
        if (state.completedTrick.isNotEmpty()) {
            delay(trickHoldMillis)
            sweepStarted = true
        }
    }
    val sweep by animateFloatAsState(
        targetValue = if (sweeping && sweepStarted) 1f else 0f,
        animationSpec = tween(durationMillis = motionMillis(CARD_SWEEP_MILLIS), easing = LinearEasing),
        label = "wizardSweep",
    )

    val winnerRelative = state.lastTrickWinner
        ?.let { ((it - localSeat) % players + players) % players }
        ?: 0
    val winnerAngle = 2.0 * PI * winnerRelative / players

    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(4.dp)) {
        // Cards sit on a circle that fits inside whatever space the table has.
        val radius = (minOf(maxWidth, maxHeight) / 2 - cardWidth * 0.7f).coerceAtLeast(0.dp)
        val radiusPx = with(LocalDensity.current) { radius.toPx() }
        val cardWidthPx = with(LocalDensity.current) { cardWidth.toPx() }
        val travelPx = cardWidthPx * 2f
        val throwMillis = motionMillis(CARD_THROW_MILLIS)

        val arrived = rememberArrivedTricks(
            tricksWon = state.tricksWon,
            sweeping = sweeping,
            sweepStarted = sweepStarted,
            sweepMillis = motionMillis(CARD_SWEEP_MILLIS),
        )

        // What each player has taken, face down beside their own place at the
        // ring. Drawn first so a trick being gathered passes over its pile.
        TakenTricksAround(
            tricksWon = arrived,
            localSeat = localSeat,
            players = players,
            cardWidth = cardWidth,
            radiusPx = radiusPx,
        )

        if (cardsOnTable.isEmpty()) {
            Text(
                text = when {
                    state.phase == WizardPhase.BIDDING -> stringResource(R.string.cardsa_wizard_bid_pending)
                    state.turn == localSeat -> stringResource(R.string.cardsa_lead_a_card)
                    else -> stringResource(R.string.cardsa_waiting)
                },
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        cardsOnTable.forEach { played ->
            key(played.seat) {
                val relative = ((played.seat - localSeat) % players + players) % players
                val angle = 2.0 * PI * relative / players
                // Relative seat 0 is you, at the bottom; the rest run clockwise.
                val x = -sin(angle) * radiusPx
                val y = cos(angle) * radiusPx
                // Turn each card to face whoever played it.
                val facing = (relative * 360f / players)

                // A card comes in along the ray it sits on, from further out —
                // which on a round table is the direction its player is in,
                // however many of them there are.
                val rest = cardRest(cardSeed(played.card, played.seat))
                val landing = rememberCardLanding(
                    key = played.card,
                    rest = rest,
                    facingDegrees = facing,
                    fromX = (-sin(angle) * THROW_DISTANCE * cardWidthPx).toFloat(),
                    fromY = (cos(angle) * THROW_DISTANCE * cardWidthPx).toFloat(),
                    cardWidthPx = cardWidthPx,
                    durationMillis = throwMillis,
                )
                val leaving = sweepProgress(sweep, rest)

                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                x = (x + landing.offsetX +
                                    -sin(winnerAngle) * travelPx * leaving).roundToInt(),
                                y = (y + landing.offsetY +
                                    cos(winnerAngle) * travelPx * leaving).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            val gathered = landing.scale * gatherScale(leaving)
                            scaleX = gathered
                            scaleY = gathered
                            alpha = landing.alpha * gatherAlpha(leaving)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlayingCardView(
                        card = played.card,
                        width = cardWidth,
                        caption = specialCaption(played.card),
                        elevation = landing.elevation,
                        modifier = Modifier
                            .rotate(landing.rotation + rest.spinDegrees * leaving),
                    )
                    Text(
                        text = seatLabel(played.seat, localSeat),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }

        if (sweeping && state.lastTrickWinner != null) {
            Text(
                text = stringResource(R.string.cardsa_takes_it, seatLabel(state.lastTrickWinner!!, localSeat)),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.align(Alignment.Center).alpha(1f - sweep),
            )
        }
    }
}

/**
 * Wizards and jesters carry no rank or suit anyone can read off the face, so
 * they say what they do instead.
 */
private fun specialCaption(card: Card): String? = when {
    isWizardCard(card) -> AppText.get(R.string.cardsa_wizard_caption_wizard)
    isJester(card) -> AppText.get(R.string.cardsa_wizard_caption_jester)
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BiddingControls(
    state: WizardState,
    localSeat: Int,
    legal: List<WizardMove>,
    onMove: (WizardMove) -> Unit,
) {
    if (legal.isEmpty()) {
        Text(
            text = stringResource(R.string.cardsa_waiting_for_bid, seatLabel(state.turn, localSeat)),
            style = MaterialTheme.typography.bodySmall,
        )
        return
    }

    val trumpChoices = legal.filterIsInstance<ChooseTrump>()
    if (trumpChoices.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.cardsa_wizard_wizard_turned), fontWeight = FontWeight.Bold)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                trumpChoices.forEach { move ->
                    Button(onClick = { onMove(move) }) {
                        Text("${move.suit.symbol} ${cardsaSuitName(move.suit).lowercase(AppText.locale)}")
                    }
                }
            }
        }
        return
    }

    val bids = legal.filterIsInstance<MakeBid>()
    val bidSoFar = state.bids.filterNotNull().sum()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = pluralStringResource(R.plurals.cardsa_wizard_how_many, state.cardsThisRound, state.cardsThisRound),
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.cardsa_wizard_bid_rules, bidSoFar),
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.options.screwTheDealer && state.turn == state.dealer) {
            Text(
                text = stringResource(R.string.cardsa_wizard_screw_dealer),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            bids.forEach { move ->
                Button(onClick = { onMove(move) }) { Text("${move.tricks}") }
            }
        }
    }
}

@Composable
private fun HandRow(
    state: WizardState,
    seat: Int,
    legal: List<WizardMove>,
    cardWidth: Dp,
    onPlay: (WizardMove) -> Unit,
) {
    val hand = state.hands.getOrNull(seat).orEmpty()
    val playable = legal.filterIsInstance<PlayCard>().map { it.card }.toSet()

    Column {
        Text(
            text = stringResource(if (playable.isNotEmpty()) R.string.cardsa_your_turn else R.string.cardsa_your_hand),
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (hand.isEmpty()) {
                Box(modifier = Modifier.size(cardWidth)) {
                    Text("—", style = MaterialTheme.typography.bodySmall)
                }
            }
            hand.forEach { card ->
                val canPlay = card in playable
                PlayingCardView(
                    card = card,
                    width = cardWidth,
                    enabled = canPlay,
                    caption = specialCaption(card),
                    modifier = Modifier.rotate(handTilt(cardSeed(card))),
                    onClick = { if (canPlay) onPlay(PlayCard(card)) },
                )
            }
        }
    }
}

/** Bids against tricks taken, and what that was worth, before the next deal. */
@Composable
private fun RoundScoreDialog(
    state: WizardState,
    localSeat: Int,
    onContinue: () -> Unit,
    onExit: () -> Unit,
) {
    var dismissed by remember(state.round, state.phase) { mutableStateOf(false) }
    if (dismissed) return

    val finalRound = state.phase == WizardPhase.GAME_OVER
    val standings = (0 until state.options.playerCount).sortedByDescending { state.scores[it] }

    AlertDialog(
        onDismissRequest = { },
        title = {
            Text(
                if (finalRound) {
                    stringResource(R.string.cardsa_wizard_final_score)
                } else {
                    stringResource(R.string.cardsa_round_of, state.round + 1, state.options.totalRounds())
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cardsa_col_player), modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.cardsa_wizard_col_bid), fontWeight = FontWeight.Bold)
                    Text("  " + stringResource(R.string.cardsa_wizard_col_took), fontWeight = FontWeight.Bold)
                    Text("  " + stringResource(R.string.cardsa_wizard_col_round), fontWeight = FontWeight.Bold)
                    Text("  " + stringResource(R.string.cardsa_col_total), fontWeight = FontWeight.Bold)
                }
                standings.forEach { seat ->
                    val you = seat == localSeat
                    val weight = if (you) FontWeight.Bold else FontWeight.Normal
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (you) stringResource(R.string.cardsa_you) else stringResource(R.string.cardsa_seat_n, seat),
                            modifier = Modifier.weight(1f),
                            fontWeight = weight,
                        )
                        Text("${state.bids[seat] ?: 0}")
                        Text("  ${state.tricksWon[seat]}")
                        Text("  ${state.roundScores[seat]}")
                        Text("  ${state.scores[seat]}", fontWeight = weight)
                    }
                }
                Text(
                    text = if (finalRound) {
                        stringResource(R.string.cardsa_wizard_highest_wins_seat, standings.first())
                    } else {
                        stringResource(R.string.cardsa_wizard_highest_wins)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                if (finalRound) onExit() else onContinue()
            }) {
                Text(
                    stringResource(if (finalRound) R.string.cardsa_back_to_menu else R.string.cardsa_deal_next_round),
                )
            }
        },
    )
}
