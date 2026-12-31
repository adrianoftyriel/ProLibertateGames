package org.prolibertate.games.ui.game

import org.prolibertate.games.ui.common.teamPhraseText
import org.prolibertate.games.ui.common.ColourChip
import org.prolibertate.games.game.engine.teamColour
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.colourLogLine
import org.prolibertate.games.i18n.Str

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import org.prolibertate.games.game.euchre.CallTrump
import org.prolibertate.games.game.euchre.Discard
import org.prolibertate.games.game.euchre.EuchreMove
import org.prolibertate.games.game.euchre.EuchrePhase
import org.prolibertate.games.game.euchre.EuchreState
import org.prolibertate.games.game.euchre.OrderUp
import org.prolibertate.games.game.euchre.Pass
import org.prolibertate.games.game.euchre.PlayCard
import org.prolibertate.games.game.euchre.teamOf
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.PrimaryAction
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.PlayingCardView
import org.prolibertate.games.ui.common.iconRes
import org.prolibertate.games.ui.theme.CardBlack
import org.prolibertate.games.ui.theme.CardRed
import org.prolibertate.games.ui.theme.Parchment
import org.prolibertate.games.ui.theme.WallaceGold

/**
 * The Euchre table.
 *
 * Layout is driven by the space available rather than by orientation checks:
 * card width is a fraction of the narrower dimension, so the same code lays out
 * sensibly on a phone held either way and on a tablet.
 */
@Composable
fun EuchreScreen(
    controller: MatchController<EuchreState, EuchreMove>,
    localSeat: Int,
    trickHoldMillis: Long,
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
    val notice by controller.notice.collectAsState()

    val current = state
    if (current == null) {
        ScreenScaffold(title = "Euchre", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.cardsa_dealing)) }
        }
        return
    }

    ScreenScaffold(title = "Euchre", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val compact = maxWidth < 600.dp
            val cardWidth = (minOf(maxWidth, maxHeight) * if (compact) 0.17f else 0.12f)
                .coerceIn(48.dp, 104.dp)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScoreBar(current, localSeat)

                FeltTableSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    TrickArea(current, localSeat, cardWidth, trickHoldMillis)
                }

                notice?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }

                when (current.phase) {
                    EuchrePhase.BID_ROUND_1,
                    EuchrePhase.BID_ROUND_2,
                    -> BiddingControls(current, localSeat, legal) { controller.submit(it) }

                    EuchrePhase.HAND_OVER -> Text(
                        text = colourLogLine(current.log.lastOrNull().orEmpty(), GameCatalog.EUCHRE) { it % 2 },
                        style = MaterialTheme.typography.titleSmall,
                    )

                    EuchrePhase.GAME_OVER -> {
                        Text(stringResource(Str.cardsa_game_over), fontWeight = FontWeight.Bold)
                        PrimaryAction(text = stringResource(Str.cardsa_back_to_menu)) { onExit() }
                    }

                    else -> Unit
                }

                HandRow(
                    state = current,
                    seat = localSeat,
                    legal = legal,
                    cardWidth = cardWidth,
                    onPlay = { controller.submit(it) },
                )
            }
        }
    }
}

@Composable
private fun ScoreBar(state: EuchreState, localSeat: Int) {
    val myTeam = teamOf(localSeat)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                stringResource(Str.cardsa_score, state.scores[myTeam], state.scores[1 - myTeam]),
                fontWeight = FontWeight.Bold,
            )
            val myColour = teamColour(myTeam)
            ColourChip(
                colour = myColour,
                text = stringResource(Str.gamesc_seq_you_team, myColour.teamPhraseText()),
                style = MaterialTheme.typography.bodySmall,
                dotSize = 10.dp,
            )
            val tricks = state.tricksWon.filterIndexed { seat, _ -> teamOf(seat) == myTeam }.sum()
            Text(stringResource(Str.cardsa_euchre_tricks_this_hand, tricks), style = MaterialTheme.typography.bodySmall)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val trump = state.trump
            if (trump != null) {
                val trumpShape = RoundedCornerShape(8.dp)
                Row(
                    modifier = Modifier
                        .clip(trumpShape)
                        .background(Color(0xFFFFFDF8))
                        .border(1.dp, Color(0x33000000), trumpShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(trump.iconRes()),
                        contentDescription = cardsaSuitName(trump),
                        tint = if (trump.isRed) CardRed else CardBlack,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(Str.cardsa_trump),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = CardBlack,
                    )
                }
                trumpCallerSummary(state, localSeat)?.let { caller ->
                    Text(caller, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                val roundLabel = stringResource(
                    if (state.phase == EuchrePhase.BID_ROUND_2) Str.cardsa_euchre_round2 else Str.cardsa_euchre_round1,
                )
                Text(stringResource(Str.cardsa_euchre_bidding_round, roundLabel), fontWeight = FontWeight.Bold)
                val dealerWho = euchreSeatLabel(euchreRelativePosition(state.dealer, localSeat))
                Text(stringResource(Str.cardsa_euchre_dealer, dealerWho), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/**
 * Where a seat sits relative to you: 0 is you, then clockwise round the table.
 * Euchre seats are numbered clockwise and partners sit opposite, so 2 is always
 * your partner.
 */
internal fun euchreRelativePosition(seat: Int, localSeat: Int): Int = ((seat - localSeat) % 4 + 4) % 4

internal fun euchreSeatLabel(relative: Int): String = AppText.get(
    when (relative) {
        0 -> Str.cardsa_you
        1 -> Str.cardsa_seat_left
        2 -> Str.cardsa_seat_partner
        else -> Str.cardsa_seat_right
    },
)

/** Seats that have passed so far in the active bidding round. */
internal fun passedSeatsInBidRound(state: EuchreState): Set<Int> {
    if (state.phase != EuchrePhase.BID_ROUND_1 && state.phase != EuchrePhase.BID_ROUND_2) {
        return emptySet()
    }
    return (0 until state.passes.coerceIn(0, 4))
        .map { (state.dealer + 1 + it) % 4 }
        .toSet()
}

internal enum class SeatBidStatus {
    PASSED,
    BIDDING,
    DISCARDING,
    CALLED_TRUMP,
    CALLED_ALONE,
    SITTING_OUT,
    NONE,
}

internal fun seatBidStatus(state: EuchreState, seat: Int): SeatBidStatus {
    if (state.phase == EuchrePhase.DEALER_DISCARD && state.dealer == seat) {
        return SeatBidStatus.DISCARDING
    }
    if (state.sittingOut == seat) return SeatBidStatus.SITTING_OUT
    if (state.maker == seat) {
        return if (state.aloneSeat == seat) SeatBidStatus.CALLED_ALONE else SeatBidStatus.CALLED_TRUMP
    }
    val inBidRound = state.phase == EuchrePhase.BID_ROUND_1 || state.phase == EuchrePhase.BID_ROUND_2
    if (inBidRound && seat in passedSeatsInBidRound(state)) return SeatBidStatus.PASSED
    if (inBidRound && state.turn == seat) return SeatBidStatus.BIDDING
    return SeatBidStatus.NONE
}

internal fun trumpCallerSummary(state: EuchreState, localSeat: Int): String? {
    val maker = state.maker ?: return null
    val who = euchreSeatLabel(euchreRelativePosition(maker, localSeat))
    return AppText.get(
        if (state.aloneSeat == maker) Str.cardsa_euchre_called_by_alone else Str.cardsa_euchre_called_by,
        who,
    )
}

/**
 * The table. Each card sits on the side of the player who played it and is
 * turned to face them, so you can read a trick at a glance instead of matching
 * seat numbers to cards.
 */
/** How long a completed trick rests on the table before being swept away. */
const val TRICK_HOLD_MILLIS = 1_000L

@Composable
private fun TrickArea(
    state: EuchreState,
    localSeat: Int,
    cardWidth: Dp,
    trickHoldMillis: Long,
) {
    // A finished trick stays put for a beat so it can be read, then slides off
    // towards whoever won it.
    val sweeping = state.trick.isEmpty() && state.completedTrick.isNotEmpty()
    val cardsOnTable = if (sweeping) state.completedTrick else state.trick

    var sweepStarted by remember(state.completedTrick) { mutableStateOf(false) }
    LaunchedEffect(state.completedTrick) {
        if (state.completedTrick.isNotEmpty()) {
            delay(trickHoldMillis)
            sweepStarted = true
        }
    }
    // Driven linearly, because the shape of the sweep belongs to each card
    // rather than to the clock: sweepProgress gives them their own start and
    // their own acceleration off this one value.
    val sweep by animateFloatAsState(
        targetValue = if (sweeping && sweepStarted) 1f else 0f,
        animationSpec = tween(durationMillis = motionMillis(CARD_SWEEP_MILLIS), easing = LinearEasing),
        label = "trickSweep",
    )

    // Everything travels towards the winner's edge of the table together.
    val winnerRelative = state.lastTrickWinner?.let { euchreRelativePosition(it, localSeat) } ?: 0
    val (dirX, dirY) = when (winnerRelative) {
        0 -> 0f to 1f
        1 -> -1f to 0f
        2 -> 0f to -1f
        else -> 1f to 0f
    }
    val cardWidthPx = with(LocalDensity.current) { cardWidth.toPx() }
    val travelPx = cardWidthPx * 2.5f
    val throwMillis = motionMillis(CARD_THROW_MILLIS)

    // The count follows the cards rather than the rules, so a pile grows as the
    // trick reaches it and not the moment the last card was played.
    val arrived = rememberArrivedTricks(
        tricksWon = state.tricksWon,
        sweeping = sweeping,
        sweepStarted = sweepStarted,
        sweepMillis = motionMillis(CARD_SWEEP_MILLIS),
    )

    Box(modifier = Modifier.fillMaxSize().padding(6.dp)) {

        // What each player has taken, face down in front of them. Drawn first
        // so a trick still being gathered passes over the pile it is joining.
        TakenTricks(arrived, localSeat, cardWidth)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = (cardWidth * 0.42f).coerceAtLeast(24.dp),
                    vertical = 26.dp,
                ),
        ) {
            // The turn card sits in the middle of the table during bidding Round 1.
            state.upCard?.let { up ->
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(Str.cardsa_euchre_turned_up),
                        style = MaterialTheme.typography.labelSmall,
                        color = Parchment,
                    )
                    PlayingCardView(card = up, width = cardWidth)
                }
            }

            // Round 2 indicator showing the turned-down suit that cannot be named.
            if (state.phase == EuchrePhase.BID_ROUND_2 && state.turnedDown != null) {
                val turned = state.turnedDown
                val pillShape = RoundedCornerShape(10.dp)
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(pillShape)
                        .background(Color(0x88000000))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), pillShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = stringResource(Str.cardsa_euchre_round2_turned_down),
                        style = MaterialTheme.typography.labelSmall,
                        color = Parchment,
                    )
                    Icon(
                        painter = painterResource(turned.suit.iconRes()),
                        contentDescription = cardsaSuitName(turned.suit),
                        tint = if (turned.suit.isRed) Color(0xFFFF8A80) else Parchment,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = turned.rank.short,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Parchment,
                    )
                }
            }

            if (state.upCard == null && cardsOnTable.isEmpty() &&
                state.phase == EuchrePhase.PLAYING
            ) {
                Text(
                    text = stringResource(
                        if (state.turn == localSeat) Str.cardsa_lead_a_card else Str.cardsa_waiting,
                    ),
                    color = Parchment,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // Keyed by seat: one card per seat per trick, so this holds a card's
            // flight steady while the trick fills up and while the finished trick
            // is swapped for the copy that gets swept away. Without it the list
            // position would decide identity and every card would jump back into
            // the air whenever another one landed.
            cardsOnTable.forEach { played ->
                key(played.seat) {
                    val relative = euchreRelativePosition(played.seat, localSeat)
                    val alignment = when (relative) {
                        0 -> Alignment.BottomCenter
                        1 -> Alignment.CenterStart
                        2 -> Alignment.TopCenter
                        else -> Alignment.CenterEnd
                    }
                    // Turned to face the player who played it: the side seats end
                    // up landscape, the partner's card upside down from your side.
                    val facing = when (relative) {
                        1 -> 90f
                        2 -> 180f
                        3 -> -90f
                        else -> 0f
                    }

                    val rest = cardRest(cardSeed(played.card, played.seat))
                    val (fromX, fromY) = seatOrigin(relative)
                    val landing = rememberCardLanding(
                        key = played.card,
                        rest = rest,
                        facingDegrees = facing,
                        fromX = fromX * cardWidthPx,
                        fromY = fromY * cardWidthPx,
                        cardWidthPx = cardWidthPx,
                        durationMillis = throwMillis,
                    )
                    val leaving = sweepProgress(sweep, rest)

                    Box(
                        modifier = Modifier
                            .align(alignment)
                            .offset {
                                IntOffset(
                                    x = (landing.offsetX + dirX * travelPx * leaving).roundToInt(),
                                    y = (landing.offsetY + dirY * travelPx * leaving).roundToInt(),
                                )
                            }
                            .graphicsLayer {
                                // Squared down into the bundle it is joining, and
                                // still whole until it gets there.
                                val gathered = landing.scale * gatherScale(leaving)
                                scaleX = gathered
                                scaleY = gathered
                                alpha = landing.alpha * gatherAlpha(leaving)
                            },
                    ) {
                        PlayingCardView(
                            card = played.card,
                            width = cardWidth,
                            elevation = landing.elevation,
                            // The turn it picks up on the way out is the same turn
                            // it carried on the way in, so a card leaves the table
                            // the way it arrived.
                            modifier = Modifier
                                .rotate(landing.rotation + rest.spinDegrees * leaving),
                        )
                    }
                }
            }

            // Name the winner while their cards are still on the table.
            if (sweeping && state.lastTrickWinner != null) {
                Text(
                    text = stringResource(Str.cardsa_takes_it, euchreSeatLabel(winnerRelative)),
                    style = MaterialTheme.typography.labelLarge,
                    color = Parchment,
                    modifier = Modifier.align(Alignment.Center).alpha(1f - sweep),
                )
            }
        }

        // Who is on the clock, shown where they sit rather than as a seat number.
        if (state.phase == EuchrePhase.PLAYING && state.trick.size < state.activeSeatCount) {
            val waitingOn = euchreRelativePosition(state.turn, localSeat)
            if (waitingOn != 0 && state.trick.none { it.seat == state.turn }) {
                Text(
                    text = stringResource(Str.cardsa_to_play, euchreSeatLabel(waitingOn)),
                    style = MaterialTheme.typography.labelSmall,
                    color = Parchment,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }

        EuchreSeatIndicators(state = state, localSeat = localSeat, cardWidth = cardWidth)
    }
}

@Composable
private fun BoxScope.EuchreSeatIndicators(
    state: EuchreState,
    localSeat: Int,
    cardWidth: Dp,
) {
    val inBiddingOrDiscard = state.phase == EuchrePhase.BID_ROUND_1 ||
        state.phase == EuchrePhase.BID_ROUND_2 ||
        state.phase == EuchrePhase.DEALER_DISCARD
    val leftOffsetY by animateDpAsState(
        targetValue = if (inBiddingOrDiscard) 0.dp else -(cardWidth * 0.85f),
        animationSpec = tween(durationMillis = 200),
        label = "leftSeatOffsetY",
    )
    val rightOffsetY by animateDpAsState(
        targetValue = if (inBiddingOrDiscard) 0.dp else cardWidth * 0.85f,
        animationSpec = tween(durationMillis = 200),
        label = "rightSeatOffsetY",
    )

    for (seat in 0 until 4) {
        val relative = euchreRelativePosition(seat, localSeat)
        val alignment = when (relative) {
            0 -> Alignment.BottomCenter
            1 -> Alignment.CenterStart
            2 -> Alignment.TopCenter
            else -> Alignment.CenterEnd
        }
        val yOffset = when (relative) {
            1 -> leftOffsetY
            3 -> rightOffsetY
            else -> 0.dp
        }
        EuchreSeatBadge(
            state = state,
            seat = seat,
            relative = relative,
            modifier = Modifier
                .align(alignment)
                .offset(y = yOffset),
        )
    }
}

@Composable
private fun EuchreSeatBadge(
    state: EuchreState,
    seat: Int,
    relative: Int,
    modifier: Modifier = Modifier,
) {
    val isActiveTurn = (
        state.phase == EuchrePhase.BID_ROUND_1 ||
            state.phase == EuchrePhase.BID_ROUND_2 ||
            state.phase == EuchrePhase.DEALER_DISCARD ||
            state.phase == EuchrePhase.PLAYING
        ) && state.turn == seat
    val isDealer = seat == state.dealer
    val status = seatBidStatus(state, seat)
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = modifier
            .clip(shape)
            .background(Color(0x88000000))
            .border(
                width = 1.dp,
                color = if (isActiveTurn) WallaceGold else Color.White.copy(alpha = 0.22f),
                shape = shape,
            )
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = euchreSeatLabel(relative),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Parchment,
            maxLines = 1,
        )
        if (isDealer) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(WallaceGold),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(Str.cardsa_euchre_dealer_badge),
                    fontSize = 9.sp,
                    lineHeight = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = CardBlack,
                    maxLines = 1,
                )
            }
        }
        // Always show who determined trump when trump has been named.
        val trump = state.trump
        if (state.maker == seat && trump != null) {
            val makerShape = RoundedCornerShape(6.dp)
            Row(
                modifier = Modifier
                    .clip(makerShape)
                    .background(Color(0xFFFFFDF8))
                    .border(1.dp, WallaceGold, makerShape)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Icon(
                    painter = painterResource(trump.iconRes()),
                    contentDescription = cardsaSuitName(trump),
                    tint = if (trump.isRed) CardRed else CardBlack,
                    modifier = Modifier.size(11.dp),
                )
                Text(
                    text = stringResource(
                        if (state.aloneSeat == seat) Str.cardsa_euchre_alone else Str.cardsa_euchre_called,
                    ),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = CardBlack,
                    maxLines = 1,
                )
            }
        }
        when (status) {
            SeatBidStatus.PASSED -> SeatStatusTag(
                label = stringResource(Str.cardsa_euchre_passed),
                bg = Color(0x66000000),
                ink = Parchment.copy(alpha = 0.72f),
            )
            SeatBidStatus.BIDDING -> SeatStatusTag(
                label = stringResource(Str.cardsa_euchre_bidding),
                bg = WallaceGold.copy(alpha = 0.25f),
                ink = WallaceGold,
            )
            SeatBidStatus.DISCARDING -> SeatStatusTag(
                label = stringResource(Str.cardsa_euchre_discarding),
                bg = WallaceGold.copy(alpha = 0.25f),
                ink = WallaceGold,
            )
            SeatBidStatus.SITTING_OUT -> SeatStatusTag(
                label = stringResource(Str.cardsa_euchre_sitting_out),
                bg = Color(0x66000000),
                ink = Parchment.copy(alpha = 0.72f),
            )
            SeatBidStatus.CALLED_TRUMP,
            SeatBidStatus.CALLED_ALONE,
            SeatBidStatus.NONE,
            -> Unit
        }
    }
}

@Composable
private fun SeatStatusTag(label: String, bg: Color, ink: Color) {
    Text(
        text = label,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = ink,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BiddingControls(
    state: EuchreState,
    localSeat: Int,
    legal: List<EuchreMove>,
    onMove: (EuchreMove) -> Unit,
) {
    if (legal.isEmpty()) {
        val waitingOn = euchreRelativePosition(state.turn, localSeat)
        Text(stringResource(Str.cardsa_waiting_for_bid, euchreSeatLabel(waitingOn)))
        return
    }

    // Controls only render on your turn, so the seat on the clock is you —
    // which means being the dealer is what decides whether ordering up hands
    // the turn card to somebody else or to yourself.
    val youAreDealer = state.turn == state.dealer
    val upCard = state.upCard
    val canPass = Pass in legal
    val choices = legal.filter { it != Pass }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val upCardText = upCard?.let { "${it.rank.short} of ${cardsaSuitName(it.suit)}" }.orEmpty()
        Text(
            text = when {
                state.phase != EuchrePhase.BID_ROUND_1 -> stringResource(Str.cardsa_euchre_name_a_suit)
                youAreDealer -> stringResource(Str.cardsa_euchre_pick_up_or_pass, upCardText)
                else -> stringResource(Str.cardsa_euchre_order_up_or_pass, upCardText)
            },
            fontWeight = FontWeight.Bold,
        )
        if (state.phase == EuchrePhase.BID_ROUND_1 && upCard != null) {
            Text(
                text = stringResource(
                    if (youAreDealer) Str.cardsa_euchre_take_explain else Str.cardsa_euchre_order_explain,
                    cardsaSuitName(upCard.suit),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        // Stick the dealer is the one case where there is genuinely no way out,
        // so say so rather than leaving it looking like a missing button.
        if (!canPass) {
            Text(
                text = stringResource(Str.cardsa_euchre_stick_the_dealer),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // Wraps rather than scrolls. A scrolling row pushed Pass off the right
        // edge of a phone screen, which made bidding look compulsory.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            choices.forEach { move ->
                val suitIcon = when (move) {
                    is OrderUp -> if (!youAreDealer && !move.alone) upCard?.suit else null
                    is CallTrump -> move.suit
                    is Discard -> move.card.suit
                    is PlayCard -> move.card.suit
                    is Pass -> null
                }
                val label = when (move) {
                    is OrderUp -> when {
                        youAreDealer && move.alone -> stringResource(Str.cardsa_euchre_pick_it_up_alone)
                        youAreDealer -> stringResource(Str.cardsa_euchre_pick_it_up)
                        move.alone -> stringResource(Str.cardsa_euchre_order_up_alone)
                        else -> stringResource(Str.cardsa_euchre_order_up, upCard?.let { cardsaSuitName(it.suit) }.orEmpty())
                    }

                    is CallTrump ->
                        stringResource(
                            if (move.alone) Str.cardsa_euchre_suit_alone else Str.cardsa_euchre_make_it,
                            cardsaSuitName(move.suit),
                        )

                    is Discard -> stringResource(Str.cardsa_euchre_discard_card, "${move.card.rank.short} of ${cardsaSuitName(move.card.suit)}")
                    is PlayCard -> "${move.card.rank.short} of ${cardsaSuitName(move.card.suit)}"
                    is Pass -> stringResource(Str.cardsa_pass)
                }
                Button(onClick = { onMove(move) }) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (suitIcon != null) {
                            Icon(
                                painter = painterResource(suitIcon.iconRes()),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(label)
                    }
                }
            }
        }

        // Kept out of the wrapping group and full width so it can never be
        // clipped, scrolled away or mistaken for one of the bids.
        if (canPass) {
            OutlinedButton(
                onClick = { onMove(Pass) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Str.cardsa_pass))
            }
        }
    }
}

@Composable
private fun HandRow(
    state: EuchreState,
    seat: Int,
    legal: List<EuchreMove>,
    cardWidth: Dp,
    onPlay: (EuchreMove) -> Unit,
) {
    val hand = state.hands.getOrNull(seat).orEmpty()
    val playable = legal.filterIsInstance<PlayCard>().map { it.card }.toSet()
    val discardable = legal.filterIsInstance<Discard>().map { it.card }.toSet()

    Column {
        Text(
            text = when {
                discardable.isNotEmpty() -> stringResource(Str.cardsa_euchre_discard_a_card)
                playable.isNotEmpty() -> stringResource(Str.cardsa_your_turn)
                else -> stringResource(Str.cardsa_your_hand)
            },
            style = MaterialTheme.typography.labelLarge,
        )
        if (hand.isEmpty()) {
            Box(modifier = Modifier.size(cardWidth)) {
                Text("—", style = MaterialTheme.typography.bodySmall)
            }
        }
        CardHand(
            cards = hand,
            preferredCardWidth = cardWidth,
            modifier = Modifier.padding(vertical = 4.dp),
            tiltDegrees = HAND_TILT_DEGREES,
            gap = 6.dp,
        ) { card, width ->
            val canPlay = card in playable
            val canDiscard = card in discardable
            PlayingCardView(
                card = card,
                width = width,
                enabled = canPlay || canDiscard,
                // A hand that has been squared up is still not square. Two
                // degrees is below the threshold at which anyone notices a
                // tilt and above the one at which a row of cards stops
                // looking printed.
                modifier = Modifier.rotate(handTilt(cardSeed(card))),
                onClick = {
                    when {
                        canDiscard -> onPlay(Discard(card))
                        canPlay -> onPlay(PlayCard(card))
                    }
                },
            )
        }
    }
}
