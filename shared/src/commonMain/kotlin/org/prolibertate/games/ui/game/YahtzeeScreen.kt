package org.prolibertate.games.ui.game

import org.prolibertate.games.ui.common.ColourChip
import org.prolibertate.games.ui.common.nameText
import org.prolibertate.games.game.engine.seatColour
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.colourLogLine
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.ui.LocalEndGameHandle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.yahtzee.DICE_COUNT
import org.prolibertate.games.game.yahtzee.RollDice
import org.prolibertate.games.game.yahtzee.ScoreIn
import org.prolibertate.games.game.yahtzee.YahtzeeCategory
import org.prolibertate.games.game.yahtzee.YahtzeeComparison
import org.prolibertate.games.game.yahtzee.recordOf
import org.prolibertate.games.settings.YahtzeeStatsRepository
import kotlin.math.roundToInt
import org.prolibertate.games.game.yahtzee.YahtzeeMove
import org.prolibertate.games.game.yahtzee.YahtzeeSection
import org.prolibertate.games.game.yahtzee.YahtzeeState
import org.prolibertate.games.game.yahtzee.scoreOf
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.DieFaceView
import org.prolibertate.games.ui.common.DieTone
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.WallaceRed
import org.prolibertate.games.ui.theme.LocalHighlightColor

/**
 * The Yahtzee card.
 *
 * A turn is two decisions and the screen shows them together: which dice to keep
 * before throwing again, and which box to write in when the throwing stops. Each
 * open box shows what the dice on the table would score in it, because that
 * comparison is the whole of the choice — and doing the arithmetic by eye is not
 * what anyone wants from a phone.
 */
@Composable
fun YahtzeeScreen(
    controller: MatchController<YahtzeeState, YahtzeeMove>,
    localSeat: Int,
    stats: YahtzeeStatsRepository,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    val kept = remember { mutableStateListOf<Int>() }
    var confirmingEnd by remember { mutableStateOf(false) }
    var confirmingZero by remember { mutableStateOf<YahtzeeCategory?>(null) }
    var comparison by remember { mutableStateOf<YahtzeeComparison?>(null) }
    // Only a game seen to finish is recorded: reopening a saved game that was
    // already over must not count it a second time.
    var sawInProgress by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(Str.gamesc_end_game)) }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.gamesc_title_yahtzee), onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.gamesc_setting_up)) }
            abandoned?.let { LeftCardDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) EndCardDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    // A turn starts with the dice back in the cup, and its first throw must
    // keep nothing — a selection carried over from the last turn would be
    // refused, and the Throw button would look broken again.
    LaunchedEffect(current.turn, current.round) { kept.clear() }

    LaunchedEffect(current.isOver) {
        if (!current.isOver) {
            sawInProgress = true
        } else if (sawInProgress) {
            sawInProgress = false
            comparison = stats.finish(recordOf(current, localSeat))
        }
    }

    val yours = current.turn == localSeat && !current.isOver
    val canRoll = legal.any { it is RollDice }
    val writable = legal.filterIsInstance<ScoreIn>().map { it.category }.toSet()

    ScreenScaffold(title = stringResource(Str.gamesc_title_yahtzee), onBack = onExit, actions = endGameAction) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    current.isOver -> stringResource(Str.gamesc_yz_cards_full)
                    !yours -> stringResource(Str.gamesc_yz_seat_throwing, seatColour(current.turn).nameText())
                    !current.hasRolled -> stringResource(Str.gamesc_yz_your_turn_throw)
                    else -> pluralStringResource(
                        Plr.gamesc_yz_throws_left,
                        current.rollsLeft,
                        current.rollsLeft,
                    )
                },
                fontWeight = FontWeight.Bold,
            )

            DiceRow(
                dice = current.dice,
                kept = kept,
                enabled = yours && current.hasRolled && canRoll,
                onToggle = { index ->
                    if (kept.contains(index)) kept.remove(index) else kept.add(index)
                },
            )

            if (yours && canRoll) {
                Button(
                    onClick = {
                        controller.submit(RollDice(kept.toSet()))
                        // The selection stays. A kept die does not move or
                        // change, so the hold a player just made is still the
                        // hold they want — asking them to pick the same three
                        // again between every throw is work the screen can do
                        // for them.
                    },
                ) {
                    Text(
                        if (current.hasRolled) {
                            stringResource(Str.gamesc_yz_throw_rest)
                        } else {
                            stringResource(Str.gamesc_yz_throw)
                        },
                    )
                }
            }

            HorizontalDivider()
            ScoreCard(
                state = current,
                localSeat = localSeat,
                writable = if (yours) writable else emptySet(),
                onWrite = {
                    // A zero is a box spent for nothing, and one mis-tap on a
                    // dense card is all it takes, so ask first.
                    if (scoreOf(it, current.dice) == 0) {
                        confirmingZero = it
                    } else {
                        controller.submit(ScoreIn(it))
                        kept.clear()
                    }
                },
            )

            current.log.takeLast(3).forEach {
                Text(colourLogLine(it, GameCatalog.YAHTZEE), style = MaterialTheme.typography.bodySmall)
            }
        }

        abandoned?.let { LeftCardDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) EndCardDialog(onExit) { confirmingEnd = false }
        comparison?.let { StatsDialog(it, onExit) { comparison = null } }
        confirmingZero?.let { category ->
            ZeroScoreDialog(
                category = category,
                onConfirm = {
                    confirmingZero = null
                    controller.submit(ScoreIn(category))
                    kept.clear()
                },
                onCancel = { confirmingZero = null },
            )
        }
    }
}

@Composable
private fun StatsDialog(c: YahtzeeComparison, onLeave: () -> Unit, onClose: () -> Unit) {
    fun pct(v: Double?) = v?.let { "${(it * 100).roundToInt()}%" } ?: "—"
    val headline = when {
        c.previousGames == 0 -> stringResource(Str.gamesc_yz_first_game)
        c.rank == 1 -> stringResource(Str.gamesc_yz_personal_best)
        else -> stringResource(Str.gamesc_yz_rank, c.rank, c.gamesRanked)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                pluralStringResource(
                    Plr.gamesc_yz_stats_title,
                    c.current.total,
                    c.current.total,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(headline, fontWeight = FontWeight.Bold)
                StatLine(
                    "",
                    stringResource(Str.gamesc_yz_col_this_game),
                    stringResource(Str.gamesc_yz_col_before),
                )
                StatLine(
                    stringResource(Str.gamesc_yz_stat_score),
                    "${c.current.total}",
                    c.averageBefore?.let {
                        stringResource(Str.gamesc_yz_avg_best, it.roundToInt(), c.bestBefore ?: 0)
                    } ?: "—",
                )
                StatLine(
                    stringResource(Str.gamesc_yz_stat_upper_bonus),
                    if (c.current.gotBonus) stringResource(Str.gamesc_yz_yes) else stringResource(Str.gamesc_yz_no),
                    pct(c.bonusRateBefore),
                )
                StatLine(
                    stringResource(Str.gamesc_yz_stat_yahtzees),
                    "${c.current.yahtzees}",
                    stringResource(Str.gamesc_yz_total_n, c.yahtzeesBefore),
                )
                StatLine(stringResource(Str.gamesc_yz_stat_zeroed), "${c.current.zeros}", "")
                if (c.current.players > 1) {
                    StatLine(
                        stringResource(Str.gamesc_yz_stat_result),
                        if (c.current.won) stringResource(Str.gamesc_yz_won) else stringResource(Str.gamesc_yz_lost),
                        stringResource(Str.gamesc_yz_won_rate, pct(c.winRateBefore)),
                    )
                }
                Text(
                    stringResource(Str.gamesc_yz_games_before, c.previousGames),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onLeave) { Text(stringResource(Str.gamesc_leave_game)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(Str.gamesc_look_card)) } },
    )
}

@Composable
private fun StatLine(label: String, now: String, before: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1.2f), fontWeight = FontWeight.Bold)
        Text(now, modifier = Modifier.weight(1f))
        Text(before, modifier = Modifier.weight(1.6f))
    }
}

@Composable
private fun ZeroScoreDialog(category: YahtzeeCategory, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(Str.gamesc_yz_zero_title)) },
        text = { Text(stringResource(Str.gamesc_yz_zero_body, category.label)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Str.gamesc_yz_zero_confirm)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Str.gamesc_yz_choose_another)) } },
    )
}

@Composable
private fun DiceRow(
    dice: List<Int>,
    kept: List<Int>,
    enabled: Boolean,
    onToggle: (Int) -> Unit,
) {
    FeltTableSurface(cornerRadius = 10.dp) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (dice.isEmpty()) {
                repeat(DICE_COUNT) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        DieFaceView(face = null, size = 48.dp, tone = DieTone.IVORY)
                        Box(modifier = Modifier.height(14.dp))
                    }
                }
            } else {
                dice.forEachIndexed { index, face ->
                    val held = kept.contains(index)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        DieFaceView(
                            face = face,
                            size = 48.dp,
                            tone = DieTone.IVORY,
                            selected = held,
                            modifier = Modifier.offset(y = if (held) (-3).dp else 0.dp),
                            onClick = if (enabled) ({ onToggle(index) }) else null,
                        )
                        Box(
                            modifier = Modifier.height(14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (held) {
                                Text(
                                    text = stringResource(Str.gamesc_yz_hold),
                                    color = LocalHighlightColor.current,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreCard(
    state: YahtzeeState,
    localSeat: Int,
    writable: Set<YahtzeeCategory>,
    onWrite: (YahtzeeCategory) -> Unit,
) {
    // Upper boxes and bonus on the left, lower boxes and total on the right, so
    // each half is wide enough for text that can actually be read. Each half
    // has a floor on its width; if two of them do not fit (many players, large
    // text) the pair scrolls sideways instead of squeezing.
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val needed = (CARD_LABEL_WIDTH + CARD_SEAT_WIDTH * state.cards.size).dp
        val half = maxOf((maxWidth - CARD_GAP.dp) / 2, needed)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP.dp),
        ) {
            Column(modifier = Modifier.width(half)) {
                CardHeader(state, localSeat)
                CardSection(YahtzeeSection.UPPER, state, localSeat, writable, onWrite)
                TotalRow(stringResource(Str.gamesc_yz_bonus_at_63), state.cards.map { it.upperBonus })
            }
            Column(modifier = Modifier.width(half)) {
                CardHeader(state, localSeat)
                CardSection(YahtzeeSection.LOWER, state, localSeat, writable, onWrite)
                HorizontalDivider()
                TotalRow(stringResource(Str.gamesc_yz_total), state.cards.indices.map { state.totalFor(it) }, bold = true)
            }
        }
    }
}

private const val CARD_LABEL_WIDTH = 120
private const val CARD_SEAT_WIDTH = 56
private const val CARD_GAP = 12

@Composable
private fun CardHeader(state: YahtzeeState, localSeat: Int) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text("", modifier = Modifier.weight(2f))
        state.cards.indices.forEach { seat ->
            ColourChip(
                colour = seatColour(seat),
                text = if (seat == localSeat) {
                    stringResource(Str.gamesc_yz_you)
                } else {
                    seatColour(seat).nameText()
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                dotSize = 8.dp,
            )
        }
    }
}

@Composable
private fun CardSection(
    section: YahtzeeSection,
    state: YahtzeeState,
    localSeat: Int,
    writable: Set<YahtzeeCategory>,
    onWrite: (YahtzeeCategory) -> Unit,
) {
    YahtzeeCategory.entries.filter { it.section == section }.forEach { category ->
        CardRow(state, localSeat, category, writable, onWrite)
    }
}

@Composable
private fun CardRow(
    state: YahtzeeState,
    localSeat: Int,
    category: YahtzeeCategory,
    writable: Set<YahtzeeCategory>,
    onWrite: (YahtzeeCategory) -> Unit,
) {
    val open = writable.contains(category)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = open) { onWrite(category) }
            .padding(vertical = 5.dp),
    ) {
        Text(
            text = category.label,
            modifier = Modifier.weight(2f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (open) FontWeight.Bold else FontWeight.Normal,
        )
        state.cards.forEachIndexed { seat, card ->
            val written = card[category]
            Text(
                text = when {
                    written != null -> "$written"
                    // What this throw would be worth here, which is the only
                    // number the decision actually turns on.
                    seat == localSeat && open -> "(${scoreOf(category, state.dice)})"
                    else -> "—"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = if (written == null && open) WallaceRed else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun TotalRow(label: String, values: List<Int>, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(
            text = label,
            modifier = Modifier.weight(2f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        )
        values.forEach {
            Text(
                text = "$it",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun EndCardDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text(stringResource(Str.gamesc_end_title)) },
        text = { Text(stringResource(Str.gamesc_end_body_table)) },
        confirmButton = {
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text(stringResource(Str.gamesc_end_confirm)) }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text(stringResource(Str.gamesc_keep_playing)) } },
    )
}

@Composable
private fun LeftCardDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(Str.gamesc_left_title)) },
        text = { Text(notice) },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(Str.gamesc_leave_game)) } },
        dismissButton = { TextButton(onClick = onStay) { Text(stringResource(Str.gamesc_look_card)) } },
    )
}
