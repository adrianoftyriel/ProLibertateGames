package org.prolibertate.games.ui.game

import androidx.compose.ui.res.stringResource
import org.prolibertate.games.R
import org.prolibertate.games.i18n.AppText
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cribbage.CribbageMove
import org.prolibertate.games.game.cribbage.CribbagePhase
import org.prolibertate.games.game.cribbage.CribbageState
import org.prolibertate.games.game.cribbage.LayAway
import org.prolibertate.games.game.cribbage.PegCard
import org.prolibertate.games.game.cribbage.ShowScore
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.CardBackView
import org.prolibertate.games.ui.common.PlayingCardView
import org.prolibertate.games.ui.common.drawWoodGrain
import org.prolibertate.games.ui.theme.Parchment
import org.prolibertate.games.ui.theme.TeamColours
import org.prolibertate.games.ui.theme.WallaceGold

/**
 * The cribbage table.
 *
 * Two things have to be legible at a glance, because the whole game turns on
 * them: the count, which decides what can be played at all, and where the pegs
 * are. The board is drawn as a track per side with both pegs on it — the pale
 * one is where that side stood before its last score, which is exactly what the
 * back peg on a real board is for.
 */
@Composable
fun CribbageScreen(
    controller: MatchController<CribbageState, CribbageMove>,
    localSeat: Int,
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

    val current = state
    if (current == null) {
        ScreenScaffold(title = "Cribbage", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.cardsa_dealing)) }
        }
        return
    }

    // Cards picked out for the crib, held here until they are laid away
    // together. Forgotten whenever a new hand is dealt.
    var chosen by remember(current.handNumber) { mutableStateOf(emptySet<Card>()) }

    ScreenScaffold(title = "Cribbage", onBack = onExit, actions = endGameAction) { modifier ->
        dialogs()
        BoxWithConstraints(modifier = modifier) {
            val cardWidth = (minOf(maxWidth, maxHeight) * 0.16f).coerceIn(44.dp, 92.dp)

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PegBoard(current, localSeat)

                FeltTableSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    TableArea(current, localSeat, cardWidth)
                }

                StatusLine(current, localSeat)

                if (current.phase == CribbagePhase.DISCARD) {
                    LayAwayControls(
                        state = current,
                        localSeat = localSeat,
                        chosen = chosen,
                        onLayAway = {
                            controller.submit(LayAway.of(chosen))
                            chosen = emptySet()
                        },
                    )
                }

                HandRow(
                    state = current,
                    localSeat = localSeat,
                    legal = legal,
                    cardWidth = cardWidth,
                    chosen = chosen,
                    onTap = { card ->
                        when (current.phase) {
                            CribbagePhase.DISCARD -> {
                                chosen = if (card in chosen) {
                                    chosen - card
                                } else if (chosen.size < current.options.layAwaySize) {
                                    chosen + card
                                } else {
                                    // Already holding a full lay-away: the newest
                                    // tap replaces the oldest rather than being
                                    // ignored, so no card has to be untapped first.
                                    chosen.drop(1).toSet() + card
                                }
                            }

                            CribbagePhase.PLAY -> controller.submit(PegCard(card))

                            else -> Unit
                        }
                    },
                )
            }

            if (current.phase == CribbagePhase.SHOW || current.phase == CribbagePhase.GAME_OVER) {
                ShowDialog(
                    state = current,
                    localSeat = localSeat,
                    onContinue = { controller.confirmAdvance() },
                    onExit = onExit,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// The board
// ---------------------------------------------------------------------------

@Composable
private fun PegBoard(state: CribbageState, localSeat: Int) {
    val boardShape = RoundedCornerShape(10.dp)
    val boardInk = Color(0xFF23190E)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(boardShape)
            .drawBehind {
                drawWoodGrain(
                    baseColor = Color(0xFFDFC191),
                    grainColor = Color(0xFF8C5B2B),
                    horizontal = true,
                )
            }
            .border(1.5.dp, Color(0xFF5D3A1A), boardShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        (0 until state.options.teamCount).forEach { team ->
            val ours = team == state.options.teamOf(localSeat)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = sideLabel(state, team, localSeat),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (ours) FontWeight.Bold else FontWeight.Medium,
                    color = boardInk,
                )
                Text(
                    text = stringResource(R.string.cardsa_n_of_m, state.scores[team], state.options.pointsToWin),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = boardInk,
                )
            }
            PegTrack(
                score = state.scores[team],
                previous = state.previousScores[team],
                target = state.options.pointsToWin,
                colour = TeamColours[team % TeamColours.size],
            )
        }
    }
}

/** One street of the board: routed groove, 5-hole clusters, skunk marks and 3D pegs. */
@Composable
private fun PegTrack(score: Int, previous: Int, target: Int, colour: Color) {
    val grooveColor = Color(0xFF3E2412).copy(alpha = 0.24f)
    val holeRimColor = Color(0xFFF6E7CC).copy(alpha = 0.5f)
    val holeColor = Color(0xFF2E1B0E).copy(alpha = 0.72f)
    Canvas(modifier = Modifier.fillMaxWidth().height(20.dp)) {
        val middle = size.height / 2f
        val pegSize = size.height * 0.28f
        val pad = pegSize + 2f
        val track = size.height * 0.16f
        fun at(points: Int): Float =
            pad + (size.width - pad * 2f) * (points.coerceIn(0, target).toFloat() / target.toFloat())

        // Routed channel along the wooden street.
        drawLine(
            color = grooveColor,
            start = Offset(pad, middle),
            end = Offset(size.width - pad, middle),
            strokeWidth = track,
        )
        // Progress indicator to current lead peg.
        drawLine(
            color = colour.copy(alpha = 0.75f),
            start = Offset(pad, middle),
            end = Offset(at(score), middle),
            strokeWidth = track * 0.7f,
        )
        // Gold skunk / double-skunk threshold ticks.
        val skunkMarks = when {
            target >= 121 -> listOf(61, 91)
            target == 61 -> listOf(31)
            else -> emptyList()
        }
        for (skunk in skunkMarks) {
            val sx = at(skunk)
            drawLine(
                color = WallaceGold,
                start = Offset(sx, middle - pegSize * 1.15f),
                end = Offset(sx, middle + pegSize * 1.15f),
                strokeWidth = 2f,
            )
        }
        // Grouped drilled holes every five points.
        var mark = 5
        while (mark <= target) {
            val cx = at(mark)
            drawCircle(color = holeRimColor, radius = pegSize * 0.34f, center = Offset(cx, middle))
            drawCircle(color = holeColor, radius = pegSize * 0.26f, center = Offset(cx, middle))
            mark += 5
        }
        // 3D-shaded pegs (back peg slightly translucent, front peg solid).
        val pegs = listOf(previous to 0.55f, score to 1f)
        for ((pts, alpha) in pegs) {
            val center = Offset(at(pts), middle)
            drawCircle(
                color = Color(0x55000000),
                radius = pegSize * 1.05f,
                center = Offset(center.x + 1.5f, center.y + 1.5f),
            )
            drawCircle(
                color = colour.copy(alpha = alpha),
                radius = pegSize,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.45f * alpha),
                radius = pegSize * 0.32f,
                center = Offset(center.x - pegSize * 0.28f, center.y - pegSize * 0.28f),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// The table
// ---------------------------------------------------------------------------

@Composable
private fun TableArea(state: CribbageState, localSeat: Int, cardWidth: Dp) {
    val ink = Parchment
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.cardsa_crib_starter), style = MaterialTheme.typography.labelSmall, color = ink)
                val starter = state.starter
                if (starter == null) {
                    CardBackView(width = cardWidth)
                } else {
                    PlayingCardView(card = starter, width = cardWidth)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = cribLabel(state, localSeat),
                    style = MaterialTheme.typography.labelSmall,
                    color = ink,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (state.crib.isEmpty()) {
                        repeat(state.cribCount) { CardBackView(width = cardWidth * 0.45f) }
                    } else {
                        // Face up from the show onwards, when it is counted.
                        state.crib.forEach { PlayingCardView(card = it, width = cardWidth * 0.45f) }
                    }
                }
            }
        }

        if (state.phase == CribbagePhase.PLAY || state.played.isNotEmpty()) {
            Text(
                text = stringResource(R.string.cardsa_crib_count_is, state.count),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = ink,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (state.series.isEmpty()) {
                    Text(
                        text = stringResource(R.string.cardsa_crib_fresh_count),
                        style = MaterialTheme.typography.labelSmall,
                        color = ink,
                    )
                }
                // The series stays on the table until it is counted out, so each
                // card is laid beside the last rather than replacing it. Keyed
                // by its place in the series so only the card just pegged is
                // thrown down.
                val pegWidth = cardWidth * 0.7f
                val pegWidthPx = with(LocalDensity.current) { pegWidth.toPx() }
                val throwMillis = motionMillis(CARD_THROW_MILLIS)
                state.series.forEachIndexed { place, pegged ->
                    key(place) {
                        val seed = cardSeed(pegged.card, place)
                        val rest = cardRest(seed)
                        val (fromX, fromY) = pileOrigin(seed)
                        val landing = rememberCardLanding(
                            key = place,
                            rest = rest,
                            facingDegrees = 0f,
                            fromX = fromX * pegWidthPx,
                            fromY = fromY * pegWidthPx,
                            cardWidthPx = pegWidthPx,
                            durationMillis = throwMillis,
                        )
                        PlayingCardView(
                            card = pegged.card,
                            width = pegWidth,
                            elevation = landing.elevation,
                            modifier = Modifier.landed(landing),
                        )
                    }
                }
            }
        }

        OpponentCards(state, localSeat, ink)
    }
}

@Composable
private fun OpponentCards(state: CribbageState, localSeat: Int, ink: Color) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        (0 until state.options.playerCount)
            .filter { it != localSeat }
            .forEach { seat ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (seat == state.dealer) {
                            stringResource(R.string.cardsa_crib_seat_deals, seatLabel(seat, localSeat))
                        } else {
                            seatLabel(seat, localSeat)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ink,
                        fontWeight = if (seat == state.turn && !state.saidGo.contains(seat)) {
                            FontWeight.Bold
                        } else {
                            FontWeight.Normal
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        repeat(state.handCounts.getOrElse(seat) { 0 }) {
                            CardBackView(width = 14.dp)
                        }
                    }
                }
            }
    }
}

// ---------------------------------------------------------------------------
// Your side of the table
// ---------------------------------------------------------------------------

@Composable
private fun StatusLine(state: CribbageState, localSeat: Int) {
    val yours = state.turn == localSeat &&
        (state.phase == CribbagePhase.DISCARD || state.phase == CribbagePhase.PLAY)
    val headline = when {
        state.phase == CribbagePhase.DISCARD && yours ->
            if (state.dealer == localSeat) {
                stringResource(R.string.cardsa_crib_choose_for_yours, state.options.layAwaySize)
            } else {
                stringResource(R.string.cardsa_crib_choose_for_seat, state.options.layAwaySize, state.dealer)
            }

        state.phase == CribbagePhase.DISCARD ->
            stringResource(R.string.cardsa_crib_choosing, seatLabel(state.turn, localSeat))

        state.phase == CribbagePhase.PLAY && yours ->
            stringResource(R.string.cardsa_crib_your_turn_count, state.count)
        state.phase == CribbagePhase.PLAY ->
            stringResource(R.string.cardsa_crib_to_play, seatLabel(state.turn, localSeat))
        else -> stringResource(R.string.cardsa_crib_the_show)
    }

    Column {
        Text(headline, fontWeight = FontWeight.Bold)
        state.log.lastOrNull()?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LayAwayControls(
    state: CribbageState,
    localSeat: Int,
    chosen: Set<Card>,
    onLayAway: () -> Unit,
) {
    if (state.turn != localSeat) return
    val wanted = state.options.layAwaySize
    Button(
        onClick = onLayAway,
        enabled = chosen.size == wanted,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            if (chosen.size == wanted) {
                stringResource(R.string.cardsa_crib_lay_away, chosen.joinToString(" ") { it.label })
            } else {
                stringResource(R.string.cardsa_crib_pick_more, wanted - chosen.size)
            }
        )
    }
}

@Composable
private fun HandRow(
    state: CribbageState,
    localSeat: Int,
    legal: List<CribbageMove>,
    cardWidth: Dp,
    chosen: Set<Card>,
    onTap: (Card) -> Unit,
) {
    val hand = when {
        localSeat !in state.hands.indices -> emptyList()
        state.phase == CribbagePhase.DISCARD -> state.hands[localSeat]
        // Cards stay in the hand once pegged so they can be counted again at
        // the show, so what is still holdable has to be asked for.
        else -> state.remaining(localSeat)
    }
    val playable = legal.filterIsInstance<PegCard>().map { it.card }.toSet()

    Column {
        Text(
            text = if (state.dealer == localSeat) {
                stringResource(R.string.cardsa_crib_hand_your_crib)
            } else {
                stringResource(R.string.cardsa_your_hand)
            },
            style = MaterialTheme.typography.labelLarge,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (hand.isEmpty()) Text("—", style = MaterialTheme.typography.bodySmall)
            hand.forEach { card ->
                val enabled = when (state.phase) {
                    CribbagePhase.DISCARD -> state.turn == localSeat
                    CribbagePhase.PLAY -> card in playable
                    else -> false
                }
                PlayingCardView(
                    card = card,
                    width = cardWidth,
                    enabled = enabled,
                    selected = card in chosen,
                    modifier = Modifier.rotate(handTilt(cardSeed(card))),
                    onClick = { onTap(card) },
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// The show
// ---------------------------------------------------------------------------

@Composable
private fun ShowDialog(
    state: CribbageState,
    localSeat: Int,
    onContinue: () -> Unit,
    onExit: () -> Unit,
) {
    var dismissed by remember(state.handNumber, state.phase) { mutableStateOf(false) }
    if (dismissed) return

    val over = state.phase == CribbagePhase.GAME_OVER

    AlertDialog(
        onDismissRequest = { },
        title = {
            Text(
                text = when {
                    over && state.winner == state.options.teamOf(localSeat) ->
                        stringResource(R.string.cardsa_crib_you_win)
                    over -> stringResource(
                        R.string.cardsa_crib_side_wins,
                        sideLabel(state, state.winner ?: 0, localSeat),
                    )
                    else -> stringResource(R.string.cardsa_crib_the_show)
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.starter?.let {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(stringResource(R.string.cardsa_crib_starter), style = MaterialTheme.typography.bodySmall)
                        PlayingCardView(card = it, width = 34.dp)
                    }
                }
                if (state.show.isEmpty()) {
                    Text(
                        text = stringResource(R.string.cardsa_crib_pegged_out),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                state.show.forEach { entry -> ShowEntry(entry, localSeat) }
                (0 until state.options.teamCount).forEach { team ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = sideLabel(state, team, localSeat),
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.Bold,
                        )
                        Text("${state.scores[team]}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                if (over) onExit() else onContinue()
            }) {
                Text(
                    stringResource(if (over) R.string.cardsa_back_to_menu else R.string.cardsa_crib_deal_next_hand),
                )
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShowEntry(entry: ShowScore, localSeat: Int) {
    val who = when {
        entry.isCrib && entry.seat == localSeat -> stringResource(R.string.cardsa_crib_crib_yours)
        entry.isCrib -> stringResource(R.string.cardsa_crib_crib_seat, entry.seat)
        else -> seatLabel(entry.seat, localSeat)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = who,
                modifier = Modifier.weight(1f),
                fontWeight = FontWeight.Bold,
            )
            Text(if (entry.counted) "${entry.total}" else "—", fontWeight = FontWeight.Bold)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            entry.cards.forEach { card ->
                PlayingCardView(card = card, width = 34.dp)
            }
        }
        if (!entry.counted) {
            Text(
                text = stringResource(R.string.cardsa_crib_never_counted, entry.total),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (entry.lines.isEmpty()) {
            Text(stringResource(R.string.cardsa_crib_nineteen), style = MaterialTheme.typography.bodySmall)
        }
        entry.lines.forEach { line ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = cribbageLineLabel(line.label),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("${line.points}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---------------------------------------------------------------------------

private fun seatLabel(seat: Int, localSeat: Int): String =
    if (seat == localSeat) AppText.get(R.string.cardsa_you) else AppText.get(R.string.cardsa_seat_n, seat)

/** Whose crib this hand is, in the second person where that is the answer. */
private fun cribLabel(state: CribbageState, localSeat: Int): String =
    if (state.dealer == localSeat) {
        AppText.get(R.string.cardsa_crib_crib_yours)
    } else {
        AppText.get(R.string.cardsa_crib_crib_seat, state.dealer)
    }

private fun sideLabel(state: CribbageState, team: Int, localSeat: Int): String = when {
    state.options.playerCount == 4 ->
        AppText.get(
            if (team == state.options.teamOf(localSeat)) R.string.cardsa_crib_your_side else R.string.cardsa_crib_other_side,
        )

    team == localSeat -> AppText.get(R.string.cardsa_you)
    else -> AppText.get(R.string.cardsa_seat_n, team)
}

private val FIFTEENS = Regex("^(\\d+) fifteens$")
private val RUN = Regex("^Run of (\\d+)$")
private val RUNS = Regex("^(\\d+) runs of (\\d+)$")
private val FLUSH = Regex("^Flush of (\\d+)$")
private val PAIR = Regex("^Pair of (.+)s$")
private val PAIR_ROYAL = Regex("^Pair royal of (.+)s$")
private val DOUBLE_PAIR_ROYAL = Regex("^Double pair royal of (.+)s$")

/**
 * The score lines are stored in the game state as English text, so the saved
 * game and the other players' devices do not depend on anyone's language. They
 * are translated here, at the point of display, by recognising the fixed
 * shapes the scorer produces. Anything unrecognised is shown as it is.
 */
internal fun cribbageLineLabel(label: String): String {
    when (label) {
        "Fifteen" -> return AppText.get(R.string.cardsa_crib_line_fifteen)
        "His nob" -> return AppText.get(R.string.cardsa_crib_line_nob)
        "Thirty-one" -> return AppText.get(R.string.cardsa_crib_line_thirty_one)
    }
    FIFTEENS.matchEntire(label)?.let { return AppText.get(R.string.cardsa_crib_line_fifteens, it.groupValues[1].toInt()) }
    RUN.matchEntire(label)?.let { return AppText.get(R.string.cardsa_crib_line_run, it.groupValues[1].toInt()) }
    RUNS.matchEntire(label)?.let {
        return AppText.get(R.string.cardsa_crib_line_runs, it.groupValues[1].toInt(), it.groupValues[2].toInt())
    }
    FLUSH.matchEntire(label)?.let { return AppText.get(R.string.cardsa_crib_line_flush, it.groupValues[1].toInt()) }
    DOUBLE_PAIR_ROYAL.matchEntire(label)?.let { return AppText.get(R.string.cardsa_crib_line_double_pair_royal, it.groupValues[1]) }
    PAIR_ROYAL.matchEntire(label)?.let { return AppText.get(R.string.cardsa_crib_line_pair_royal, it.groupValues[1]) }
    PAIR.matchEntire(label)?.let { return AppText.get(R.string.cardsa_crib_line_pair, it.groupValues[1]) }
    return label
}
