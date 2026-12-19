package org.prolibertate.games.ui.game

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.game.backgammon.BackgammonOutcome
import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.ui.LocalEndGameHandle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.backgammon.BAR
import org.prolibertate.games.game.backgammon.BackgammonMove
import org.prolibertate.games.game.backgammon.BackgammonPhase
import org.prolibertate.games.game.backgammon.BackgammonState
import org.prolibertate.games.game.backgammon.CHECKERS
import org.prolibertate.games.game.backgammon.WHITE_SEAT
import org.prolibertate.games.game.backgammon.other
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.DieFaceView
import org.prolibertate.games.ui.common.DieTone
import org.prolibertate.games.ui.common.drawBeveledChecker
import org.prolibertate.games.ui.common.drawWoodGrain
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.LocalHighlightColor

private val CaseWalnut = Color(0xFF4A2E1B)
private val PointLight = Color(0xFFE8D3B0)
private val PointDark = Color(0xFF8F2D24)

/**
 * The backgammon board, drawn as two banks of twelve points with the bar down
 * the middle.
 *
 * Tap a point to pick a checker up and tap where it goes; if there is only one
 * thing that checker can do, tapping it plays it. The dice left to play are
 * shown above the board and go out as they are used.
 *
 * Points are drawn in the engine's own numbering — 1 to 24 with White running
 * down — rather than being flipped for whoever is sitting there. A backgammon
 * board is symmetrical and both players read the same numbers off it.
 */
@Composable
fun BackgammonScreen(
    controller: MatchController<BackgammonState, BackgammonMove>,
    localSeat: Int,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    var selected by remember { mutableStateOf<Int?>(null) }
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(Str.gamesb_end_game)) }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.gamesb_title_backgammon), onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.gamesb_setting_up)) }
            abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) LeaveDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    val fromSelected = legal.filter { it.from == selected }
    val targets = fromSelected.mapNotNull { move ->
        org.prolibertate.games.game.backgammon.BackgammonRules
            .destinationOf(current.turn, move.from, move.die)
    }.toSet()

    val onPointTapped: (Int) -> Unit = { point ->
        val landing = fromSelected.firstOrNull { move ->
            org.prolibertate.games.game.backgammon.BackgammonRules
                .destinationOf(current.turn, move.from, move.die) == point
        }
        when {
            landing != null -> {
                controller.submit(landing)
                selected = null
            }

            legal.any { it.from == point } -> {
                val fromHere = legal.filter { it.from == point }
                // Nothing to choose between means nothing to ask about.
                if (fromHere.size == 1) {
                    controller.submit(fromHere.single())
                    selected = null
                } else {
                    selected = point
                }
            }

            else -> selected = null
        }
    }

    ScreenScaffold(title = stringResource(Str.gamesb_title_backgammon), onBack = onExit, actions = endGameAction) { modifier ->
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Status(current, localSeat)
            DiceRow(current)

            BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val boardWidth = minOf(maxWidth, maxHeight * 1.25f)
                Board(
                    state = current,
                    localSeat = localSeat,
                    barPlayable = legal.any { it.from == BAR },
                    width = boardWidth,
                    height = minOf(maxHeight, boardWidth * 0.8f),
                    selected = selected,
                    targets = targets,
                    onTap = onPointTapped,
                )
            }

            OffAndBar(current, localSeat) { onPointTapped(BAR) }
        }

        val over = abandoned
        when {
            over != null -> LeftBoardDialog(over, onExit, controller::dismissAbandoned)
            confirmingEnd -> LeaveDialog(onExit) { confirmingEnd = false }
            current.phase == BackgammonPhase.GAME_OVER -> ResultDialog(current, onExit)
        }
    }
}

/** The text for how a game ended. The enum's own [BackgammonOutcome.label] is English and is what gets saved. */
private fun outcomeRes(outcome: BackgammonOutcome): StringKey = when (outcome) {
    BackgammonOutcome.WHITE_SINGLE -> Str.gamesb_white_wins
    BackgammonOutcome.WHITE_GAMMON -> Str.gamesb_bg_white_gammon
    BackgammonOutcome.WHITE_BACKGAMMON -> Str.gamesb_bg_white_backgammon
    BackgammonOutcome.BLACK_SINGLE -> Str.gamesb_black_wins
    BackgammonOutcome.BLACK_GAMMON -> Str.gamesb_bg_black_gammon
    BackgammonOutcome.BLACK_BACKGAMMON -> Str.gamesb_bg_black_backgammon
}

@Composable
private fun Status(state: BackgammonState, localSeat: Int) {
    val yours = state.turn == localSeat && state.phase == BackgammonPhase.PLAYING
    Column {
        Text(
            text = state.outcome?.let { stringResource(outcomeRes(it)) } ?: when {
                yours && state.bar[localSeat] > 0 -> stringResource(Str.gamesb_bg_come_in)
                yours -> stringResource(Str.gamesb_bg_your_roll)
                else -> stringResource(Str.gamesb_thinking)
            },
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(
                if (localSeat == WHITE_SEAT) Str.gamesb_bg_play_white else Str.gamesb_bg_play_black,
                state.pipCount(localSeat),
                state.pipCount(other(localSeat)),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** The dice, with the ones already played greyed out rather than removed. */
@Composable
private fun DiceRow(state: BackgammonState) {
    val left = state.dice.toMutableList()
    val shown = if (state.roll.size == 2 && state.roll[0] == state.roll[1]) {
        List(4) { state.roll[0] }
    } else {
        state.roll
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { die ->
            val unplayed = left.remove(die)
            DieFaceView(
                face = die,
                size = 34.dp,
                tone = DieTone.IVORY,
                dimmed = !unplayed,
            )
        }
    }
}

@Composable
private fun Board(
    state: BackgammonState,
    localSeat: Int,
    barPlayable: Boolean,
    width: Dp,
    height: Dp,
    selected: Int?,
    targets: Set<Int>,
    onTap: (Int) -> Unit,
) {
    val innerWidth = (width - 10.dp).coerceAtLeast(180.dp)
    val innerHeight = (height - 10.dp).coerceAtLeast(140.dp)
    val columnWidth = innerWidth / 13
    val bankHeight = innerHeight / 2
    val caseShape = RoundedCornerShape(8.dp)

    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(caseShape)
            .background(CaseWalnut)
            .border(1.dp, Color(0x66000000), caseShape)
            .padding(4.dp)
            .border(1.dp, WallaceGold.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
            .padding(1.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF6B4A2E), Color(0xFF563A22)),
                    ),
                ),
        ) {
            // The top bank runs 13 to 24 left to right, the bottom 12 down to 1 —
            // the standard layout, with White's home at the bottom right.
            Bank(
                points = (12..23).toList(),
                state = state,
                localSeat = localSeat,
                barPlayable = barPlayable,
                columnWidth = columnWidth,
                bankHeight = bankHeight,
                pointingDown = true,
                selected = selected,
                targets = targets,
                onTap = onTap,
            )
            Bank(
                points = (11 downTo 0).toList(),
                state = state,
                localSeat = localSeat,
                barPlayable = barPlayable,
                columnWidth = columnWidth,
                bankHeight = bankHeight,
                pointingDown = false,
                selected = selected,
                targets = targets,
                onTap = onTap,
            )
        }
    }
}

@Composable
private fun Bank(
    points: List<Int>,
    state: BackgammonState,
    localSeat: Int,
    barPlayable: Boolean,
    columnWidth: Dp,
    bankHeight: Dp,
    pointingDown: Boolean,
    selected: Int?,
    targets: Set<Int>,
    onTap: (Int) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().height(bankHeight)) {
        points.forEachIndexed { index, point ->
            // The bar sits between the two halves of each bank.
            if (index == 6) {
                val barSeat = if (pointingDown) WHITE_SEAT else 1 - WHITE_SEAT
                val barCount = state.bar[barSeat]
                val barSelected = selected == BAR && barSeat == localSeat
                val barHighlighted = barSeat == localSeat && barPlayable
                CenterBarHalf(
                    width = columnWidth,
                    height = bankHeight,
                    pointingDown = pointingDown,
                    lightChecker = barSeat == WHITE_SEAT,
                    count = barCount,
                    selected = barSelected,
                    playable = barHighlighted,
                    onClick = if (barHighlighted || barSelected) ({ onTap(BAR) }) else null,
                )
            }
            PointColumn(
                point = point,
                state = state,
                width = columnWidth,
                height = bankHeight,
                light = index % 2 == 0,
                pointingDown = pointingDown,
                selected = point == selected,
                target = point in targets,
                onTap = { onTap(point) },
            )
        }
    }
}

@Composable
private fun CenterBarHalf(
    width: Dp,
    height: Dp,
    pointingDown: Boolean,
    lightChecker: Boolean,
    count: Int,
    selected: Boolean,
    playable: Boolean,
    onClick: (() -> Unit)?,
) {
    val highlight = LocalHighlightColor.current
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .border(1.dp, Color(0x44000000))
            .then(
                when {
                    selected -> Modifier.border(2.5.dp, highlight)
                    playable -> Modifier.border(1.dp, highlight.copy(alpha = 0.8f))
                    else -> Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = if (pointingDown) Alignment.BottomCenter else Alignment.TopCenter,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawWoodGrain(
                baseColor = CaseWalnut,
                grainColor = Color(0xFF28170C),
                horizontal = false,
            )
            // Brass hinge pin near the middle divider
            val hingeY = if (pointingDown) this.size.height - 5.dp.toPx() else 5.dp.toPx()
            drawLine(
                color = WallaceGold.copy(alpha = 0.7f),
                start = Offset(this.size.width * 0.2f, hingeY),
                end = Offset(this.size.width * 0.8f, hingeY),
                strokeWidth = 2.dp.toPx(),
            )
        }
        if (count > 0) {
            val drawn = minOf(count, 3)
            Column(
                verticalArrangement = if (pointingDown) Arrangement.Bottom else Arrangement.Top,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                repeat(drawn) { index ->
                    val showCount = count > 3 && index == drawn - 1
                    CheckerToken(
                        size = width * 0.78f,
                        light = lightChecker,
                        badge = if (showCount) count else null,
                    )
                }
            }
        }
    }
}

@Composable
private fun PointColumn(
    point: Int,
    state: BackgammonState,
    width: Dp,
    height: Dp,
    light: Boolean,
    pointingDown: Boolean,
    selected: Boolean,
    target: Boolean,
    onTap: () -> Unit,
) {
    val white = state.countOn(point, WHITE_SEAT)
    val black = state.countOn(point, 1 - WHITE_SEAT)
    val count = white + black
    val highlight = LocalHighlightColor.current

    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clickable { onTap() },
        contentAlignment = if (pointingDown) Alignment.TopCenter else Alignment.BottomCenter,
    ) {
        // Tapered inlaid triangular spike
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val tipY = if (pointingDown) h * 0.82f else h * 0.18f
            val baseY = if (pointingDown) 0f else h
            val spike = Path().apply {
                moveTo(w * 0.05f, baseY)
                lineTo(w * 0.95f, baseY)
                lineTo(w * 0.50f, tipY)
                close()
            }
            val fillColor = if (light) PointLight else PointDark
            drawPath(spike, fillColor)
            if (selected) {
                drawPath(spike, highlight.copy(alpha = 0.55f))
                drawPath(spike, highlight, style = Stroke(width = 3.dp.toPx()))
            } else if (target) {
                drawPath(spike, highlight.copy(alpha = 0.22f))
                drawPath(spike, highlight, style = Stroke(width = 1.5.dp.toPx()))
            } else {
                drawPath(spike, Color(0x44000000), style = Stroke(width = 1.dp.toPx()))
            }
        }

        Column(
            verticalArrangement = if (pointingDown) Arrangement.Top else Arrangement.Bottom,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Five checkers is as many as fit; anything beyond that is written
            // on the last one, which is what a crowded board does anyway.
            val drawn = minOf(count, 5)
            repeat(drawn) { index ->
                val isLast = index == drawn - 1
                CheckerToken(
                    size = width * 0.82f,
                    light = white > 0,
                    badge = if (isLast && count > 5) count else null,
                )
            }
        }

        Text(
            text = "${point + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xCCF7F2E7),
            modifier = Modifier
                .align(if (pointingDown) Alignment.BottomCenter else Alignment.TopCenter)
                .padding(1.dp),
        )
    }
}

@Composable
private fun CheckerToken(
    size: Dp,
    light: Boolean,
    badge: Int? = null,
) {
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawBeveledChecker(
                center = Offset(this.size.width / 2f, this.size.height / 2f),
                radius = this.size.minDimension * 0.47f,
                lightPiece = light,
                showRidges = true,
            )
        }
        if (badge != null) {
            Text(
                text = "$badge",
                color = if (light) Color(0xFF23201C) else Color(0xFFF7F2E7),
                fontSize = (size.value * 0.40f).sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** What is on the bar and what is safely off, with the bar tappable to come in. */
@Composable
private fun OffAndBar(state: BackgammonState, localSeat: Int, onBarTapped: () -> Unit) {
    val youOff = state.off[localSeat]
    val themOff = state.off[other(localSeat)]
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBarTapped, enabled = state.bar[localSeat] > 0) {
            Text(stringResource(Str.gamesb_bg_bar, state.bar[localSeat]))
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BearOffTray(count = youOff, light = localSeat == WHITE_SEAT)
            Text(
                text = stringResource(Str.gamesb_bg_off, youOff, CHECKERS, themOff),
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(modifier = Modifier.weight(1f))
            BearOffTray(count = themOff, light = other(localSeat) == WHITE_SEAT)
        }
    }
}

@Composable
private fun BearOffTray(count: Int, light: Boolean) {
    Canvas(
        modifier = Modifier
            .width(48.dp)
            .height(14.dp),
    ) {
        drawRect(color = CaseWalnut)
        drawRect(color = Color(0x55000000), style = Stroke(width = 1.dp.toPx()))
        val shown = count.coerceIn(0, CHECKERS)
        val slotW = (this.size.width - 4.dp.toPx()) / CHECKERS
        val fill = if (light) PointLight else Color(0xFF1F1C19)
        val edge = if (light) Color(0xFF8D7B65) else Color(0x66FFFFFF)
        for (i in 0 until shown) {
            val x = 2.dp.toPx() + i * slotW
            drawRect(
                color = fill,
                topLeft = Offset(x, 2.dp.toPx()),
                size = androidx.compose.ui.geometry.Size((slotW * 0.72f).coerceAtLeast(1.5f), this.size.height - 4.dp.toPx()),
            )
            drawRect(
                color = edge,
                topLeft = Offset(x, 2.dp.toPx()),
                size = androidx.compose.ui.geometry.Size((slotW * 0.72f).coerceAtLeast(1.5f), this.size.height - 4.dp.toPx()),
                style = Stroke(width = 0.5f),
            )
        }
    }
}

@Composable
private fun LeaveDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text(stringResource(Str.gamesb_leave_title)) },
        text = {
            Text(stringResource(Str.gamesb_leave_body))
        },
        confirmButton = {
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text(stringResource(Str.gamesb_end_confirm)) }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text(stringResource(Str.gamesb_keep_playing)) } },
    )
}

@Composable
private fun LeftBoardDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(Str.gamesb_ended_title)) },
        text = { Text(stringResource(Str.gamesb_ended_body, notice)) },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(Str.gamesb_leave_game)) } },
        dismissButton = { TextButton(onClick = onStay) { Text(stringResource(Str.gamesb_look_board)) } },
    )
}

@Composable
private fun ResultDialog(state: BackgammonState, onExit: () -> Unit) {
    var dismissed by remember(state.outcome) { mutableStateOf(false) }
    if (dismissed) return

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text(stringResource(Str.gamesb_game_over)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.outcome?.let { stringResource(outcomeRes(it)) }.orEmpty(), fontWeight = FontWeight.Bold)
                state.outcome?.let {
                    Text(
                        text = pluralStringResource(Plr.gamesb_bg_worth, it.points, it.points),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(Str.gamesb_leave_game)) } },
        dismissButton = { TextButton(onClick = { dismissed = true }) { Text(stringResource(Str.gamesb_look_board)) } },
    )
}
