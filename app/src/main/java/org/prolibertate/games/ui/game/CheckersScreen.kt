package org.prolibertate.games.ui.game

import org.prolibertate.games.game.checkers.CheckersOutcome
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.R
import org.prolibertate.games.game.checkers.BLACK_SEAT
import org.prolibertate.games.game.checkers.CheckersMove
import org.prolibertate.games.game.checkers.CheckersPhase
import org.prolibertate.games.game.checkers.CheckersState
import org.prolibertate.games.game.checkers.squareAt
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.drawBeveledChecker
import org.prolibertate.games.ui.theme.WallaceGold

private val LightSquare = Color(0xFFEEDAB4)
private val DarkSquare = Color(0xFF9A7248)
private val WalnutFrame = Color(0xFF4E342E)
private val SelectedSquare = Color(0x8830C030)
private val LastMoveSquare = Color(0x44FFC107)
private val PathSquare = Color(0x66FFC107)
private val MoveDot = Color(0x66000000)

/**
 * The checkers board.
 *
 * Tap a piece, then tap where it goes. A multiple jump is one move as far as
 * the rules are concerned, so it is tapped out one hop at a time and sent when
 * the chain is complete — a player cannot stop in the middle of it, and the
 * board will not let them try.
 *
 * The board is drawn from the local player's side, so a game as White is played
 * up the screen the way it would be across a real table.
 */
@Composable
fun CheckersScreen(
    controller: MatchController<CheckersState, CheckersMove>,
    localSeat: Int,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    var selected by remember { mutableStateOf<Int?>(null) }
    // The hops tapped out so far of a jump that is not finished.
    var path by remember { mutableStateOf(emptyList<Int>()) }
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(R.string.gamesb_end_game)) }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(R.string.gamesb_title_checkers), onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.gamesb_setting_up)) }
            abandoned?.let { LeftTableDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) EndGameDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    // Every move still possible given the piece picked up and the hops tapped.
    val following = legal.filter { move ->
        move.from == selected && move.steps.take(path.size) == path
    }
    val nextHops = following.mapNotNull { it.steps.getOrNull(path.size) }.toSet()

    val onSquareTapped: (Int) -> Unit = { square ->
        when {
            square in nextHops -> {
                val extended = path + square
                val done = following.firstOrNull { it.steps == extended }
                if (done != null) {
                    controller.submit(done)
                    selected = null
                    path = emptyList()
                } else {
                    path = extended
                }
            }

            // Picking up a different piece, which is what a misplaced tap means.
            legal.any { it.from == square } -> {
                selected = square
                path = emptyList()
            }

            else -> {
                selected = null
                path = emptyList()
            }
        }
    }

    ScreenScaffold(title = stringResource(R.string.gamesb_title_checkers), onBack = onExit, actions = endGameAction) { modifier ->
        BoxWithConstraints(modifier = modifier) {
            val wide = maxWidth > maxHeight
            val side = if (wide) minOf(maxHeight, maxWidth * 0.62f) else minOf(maxWidth, maxHeight * 0.72f)

            val mandatoryJumpSources = if (selected == null) {
                legal.filter { it.isJump }.map { it.from }.toSet()
            } else {
                emptySet()
            }
            val board: @Composable () -> Unit = {
                Board(
                    state = current,
                    flipped = localSeat != BLACK_SEAT,
                    side = side,
                    selected = selected,
                    path = path,
                    destinations = nextHops,
                    mandatoryJumpSources = mandatoryJumpSources,
                    onTap = onSquareTapped,
                )
            }
            val panel: @Composable (Modifier) -> Unit = { panelModifier ->
                Column(modifier = panelModifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Status(current, localSeat, path.isNotEmpty())
                    MoveLog(current, modifier = Modifier.weight(1f, fill = false))
                }
            }

            if (wide) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    board()
                    panel(Modifier.weight(1f).fillMaxSize())
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    board()
                    panel(Modifier.fillMaxWidth().weight(1f))
                }
            }

            val over = abandoned
            when {
                over != null -> LeftTableDialog(over, onExit, controller::dismissAbandoned)
                confirmingEnd -> EndGameDialog(onExit) { confirmingEnd = false }
                current.phase == CheckersPhase.GAME_OVER -> ResultDialog(current, onExit)
            }
        }
    }
}

/** The text for how a game ended. The enum's own [CheckersOutcome.label] is English and is what gets saved. */
private fun outcomeRes(outcome: CheckersOutcome): Int = when (outcome) {
    CheckersOutcome.BLACK_WINS -> R.string.gamesb_black_wins
    CheckersOutcome.WHITE_WINS -> R.string.gamesb_white_wins
    CheckersOutcome.DRAW_NO_PROGRESS -> R.string.gamesb_ck_draw_no_progress
    CheckersOutcome.DRAW_REPETITION -> R.string.gamesb_draw_repetition
}

@Composable
private fun Board(
    state: CheckersState,
    flipped: Boolean,
    side: Dp,
    selected: Int?,
    path: List<Int>,
    destinations: Set<Int>,
    mandatoryJumpSources: Set<Int>,
    onTap: (Int) -> Unit,
) {
    val innerSide = (side - 10.dp).coerceAtLeast(160.dp)
    val cell = innerSide / 8
    val frameShape = RoundedCornerShape(6.dp)
    val lastFrom = state.lastMove?.from
    val lastTo = state.lastMove?.to

    Box(
        modifier = Modifier
            .size(side)
            .clip(frameShape)
            .background(WalnutFrame)
            .border(1.dp, Color(0x66000000), frameShape)
            .padding(4.dp)
            .border(1.dp, WallaceGold.copy(alpha = 0.40f))
            .padding(1.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            for (displayRow in 0 until 8) {
                Row(modifier = Modifier.weight(1f)) {
                    for (displayColumn in 0 until 8) {
                        // Turning the board round is one subtraction, so nothing
                        // below this has to know which way up it is drawn.
                        val row = if (flipped) 7 - displayRow else displayRow
                        val column = if (flipped) 7 - displayColumn else displayColumn
                        val square = squareAt(row, column)
                        val isLast = square != null && (square == lastFrom || square == lastTo)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(if (square == null) LightSquare else DarkSquare)
                                .then(if (isLast) Modifier.background(LastMoveSquare) else Modifier)
                                .then(
                                    if (square != null && square in path) {
                                        Modifier.background(PathSquare)
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(
                                    if (square != null && square == selected) {
                                        Modifier.background(SelectedSquare)
                                    } else {
                                        Modifier
                                    }
                                )
                                .then(
                                    if (square != null) Modifier.clickable { onTap(square) } else Modifier
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            val piece = square?.let { state.board[it] }
                            if (piece != null) {
                                if (square in mandatoryJumpSources) {
                                    Box(
                                        modifier = Modifier
                                            .size(cell * 0.84f)
                                            .border(2.dp, WallaceGold, CircleShape),
                                    )
                                }
                                Canvas(modifier = Modifier.size(cell * 0.78f)) {
                                    drawBeveledChecker(
                                        center = Offset(this.size.width / 2f, this.size.height / 2f),
                                        radius = this.size.minDimension * 0.46f,
                                        lightPiece = piece.seat != BLACK_SEAT,
                                        showRidges = true,
                                        crownedRim = piece.king,
                                    )
                                }
                                // A crisp vector crown on kings.
                                if (piece.king) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ui_crown),
                                        contentDescription = stringResource(R.string.gamesb_ck_king),
                                        tint = WallaceGold,
                                        modifier = Modifier.size(cell * 0.36f),
                                    )
                                }
                            }
                            if (square != null && square in destinations) {
                                Box(
                                    modifier = Modifier
                                        .size(cell * 0.28f)
                                        .clip(CircleShape)
                                        .background(MoveDot)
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
private fun Status(state: CheckersState, localSeat: Int, midJump: Boolean) {
    val yours = state.turn == localSeat && state.phase == CheckersPhase.PLAYING
    Column {
        Text(
            text = state.outcome?.let { stringResource(outcomeRes(it)) } ?: when {
                midJump -> stringResource(R.string.gamesb_ck_keep_jumping)
                yours -> stringResource(R.string.gamesb_your_move)
                else -> stringResource(R.string.gamesb_thinking)
            },
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(
                if (localSeat == BLACK_SEAT) R.string.gamesb_ck_play_black else R.string.gamesb_ck_play_white,
                state.count(localSeat),
                state.kings(localSeat),
                state.count(1 - localSeat),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        if (state.phase == CheckersPhase.PLAYING) {
            Text(
                text = stringResource(R.string.gamesb_ck_must_capture),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun MoveLog(state: CheckersState, modifier: Modifier = Modifier) {
    if (state.moveLog.isEmpty()) {
        Text(stringResource(R.string.gamesb_no_moves_yet), style = MaterialTheme.typography.bodySmall, modifier = modifier)
        return
    }
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        state.moveLog.chunked(2).forEachIndexed { index, pair ->
            Text(
                text = "${index + 1}. ${pair.joinToString("   ")}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun EndGameDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text(stringResource(R.string.gamesb_leave_title)) },
        text = {
            Text(stringResource(R.string.gamesb_leave_body))
        },
        confirmButton = {
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text(stringResource(R.string.gamesb_end_confirm)) }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text(stringResource(R.string.gamesb_keep_playing)) } },
    )
}

@Composable
private fun LeftTableDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(R.string.gamesb_ended_title)) },
        text = { Text(stringResource(R.string.gamesb_ended_body, notice)) },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.gamesb_leave_game)) } },
        dismissButton = { TextButton(onClick = onStay) { Text(stringResource(R.string.gamesb_look_board)) } },
    )
}

@Composable
private fun ResultDialog(state: CheckersState, onExit: () -> Unit) {
    var dismissed by remember(state.outcome) { mutableStateOf(false) }
    if (dismissed) return

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text(stringResource(R.string.gamesb_game_over)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.outcome?.let { stringResource(outcomeRes(it)) }.orEmpty(), fontWeight = FontWeight.Bold)
                Text(
                    text = pluralStringResource(R.plurals.gamesb_moves_played, state.moveLog.size, state.moveLog.size),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.gamesb_leave_game)) } },
        dismissButton = { TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.gamesb_look_board)) } },
    )
}
