package org.prolibertate.games.ui.game

import org.prolibertate.games.ui.LocalEndGameHandle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import org.prolibertate.games.ui.theme.Parchment
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.WallaceRed

private const val TITLE = "Yahtzee"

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
        TextButton(onClick = { confirmingEnd = true }) { Text("End game") }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = TITLE, onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text("Setting up…") }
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

    ScreenScaffold(title = TITLE, onBack = onExit, actions = endGameAction) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    current.isOver -> "Cards full."
                    !yours -> "Seat ${current.turn} is throwing…"
                    !current.hasRolled -> "Your turn — throw the dice."
                    else -> "${current.rollsLeft} throws left, or write it down."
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
                    Text(if (current.hasRolled) "Throw the rest" else "Throw")
                }
            }

            Divider()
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
                Text(it, style = MaterialTheme.typography.bodySmall)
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
        c.previousGames == 0 -> "Your first recorded game."
        c.rank == 1 -> "A new personal best!"
        else -> "${ordinal(c.rank)} best of ${c.gamesRanked} games."
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Game over: ${c.current.total} points") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(headline, fontWeight = FontWeight.Bold)
                StatLine("", "This game", "Before")
                StatLine("Score", "${c.current.total}", c.averageBefore?.let { "avg ${it.roundToInt()}, best ${c.bestBefore}" } ?: "—")
                StatLine("Upper bonus", if (c.current.gotBonus) "Yes" else "No", pct(c.bonusRateBefore))
                StatLine("Yahtzees", "${c.current.yahtzees}", "${c.yahtzeesBefore} total")
                StatLine("Zeroed boxes", "${c.current.zeros}", "")
                if (c.current.players > 1) {
                    StatLine("Result", if (c.current.won) "Won" else "Lost", "won ${pct(c.winRateBefore)}")
                }
                Text(
                    "Games before this one: ${c.previousGames}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onLeave) { Text("Leave the game") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Look at the card") } },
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

private fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return "$n$suffix"
}

@Composable
private fun ZeroScoreDialog(category: YahtzeeCategory, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Score zero?") },
        text = { Text("These dice are worth 0 in ${category.label}. Write the zero there?") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Score 0") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Choose another") } },
    )
}

@Composable
private fun DiceRow(
    dice: List<Int>,
    kept: List<Int>,
    enabled: Boolean,
    onToggle: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (dice.isEmpty()) {
            repeat(DICE_COUNT) { Die(face = null, held = false, enabled = false) {} }
        } else {
            dice.forEachIndexed { index, face ->
                Die(
                    face = face,
                    held = kept.contains(index),
                    enabled = enabled,
                    onClick = { onToggle(index) },
                )
            }
        }
    }
}

@Composable
private fun Die(face: Int?, held: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .background(if (face == null) Parchment.copy(alpha = 0.3f) else Parchment, RoundedCornerShape(8.dp))
            .border(
                width = if (held) 3.dp else 1.dp,
                color = if (held) WallaceGold else WallaceRed.copy(alpha = 0.4f),
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        if (face != null) {
            Canvas(modifier = Modifier.size(48.dp)) {
                val radius = size.minDimension * 0.08f
                pipPositions(face).forEach { (x, y) ->
                    drawCircle(WallaceRed, radius, Offset(size.width * x, size.height * y))
                }
            }
        }
    }
}

/** Pip centres as fractions of the die face, in the usual casino layout. */
private fun pipPositions(face: Int): List<Pair<Float, Float>> {
    val lo = 0.28f
    val mid = 0.5f
    val hi = 0.72f
    return when (face) {
        1 -> listOf(mid to mid)
        2 -> listOf(lo to lo, hi to hi)
        3 -> listOf(lo to lo, mid to mid, hi to hi)
        4 -> listOf(lo to lo, hi to lo, lo to hi, hi to hi)
        5 -> listOf(lo to lo, hi to lo, mid to mid, lo to hi, hi to hi)
        else -> listOf(lo to lo, hi to lo, lo to mid, hi to mid, lo to hi, hi to hi)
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
                TotalRow("Bonus at 63", state.cards.map { it.upperBonus })
            }
            Column(modifier = Modifier.width(half)) {
                CardHeader(state, localSeat)
                CardSection(YahtzeeSection.LOWER, state, localSeat, writable, onWrite)
                Divider()
                TotalRow("Total", state.cards.indices.map { state.totalFor(it) }, bold = true)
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
            Text(
                text = if (seat == localSeat) "You" else "S$seat",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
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
        title = { Text("End this game?") },
        text = { Text("The game ends here. Anyone else at the table is told you have left.") },
        confirmButton = {
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text("End the game") }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text("Keep playing") } },
    )
}

@Composable
private fun LeftCardDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("The game has ended") },
        text = { Text(notice) },
        confirmButton = { TextButton(onClick = onExit) { Text("Leave the game") } },
        dismissButton = { TextButton(onClick = onStay) { Text("Look at the card") } },
    )
}
