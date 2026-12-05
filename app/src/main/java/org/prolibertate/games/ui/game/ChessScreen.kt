package org.prolibertate.games.ui.game

import org.prolibertate.games.game.chess.ChessOutcome
import org.prolibertate.games.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.prolibertate.games.ui.LocalEndGameHandle
import androidx.compose.foundation.Image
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.chess.ChessMove
import org.prolibertate.games.game.chess.ChessPhase
import org.prolibertate.games.game.chess.ChessRules
import org.prolibertate.games.game.chess.ChessState
import org.prolibertate.games.game.chess.Piece
import org.prolibertate.games.game.chess.PieceKind
import org.prolibertate.games.game.chess.fileOf
import org.prolibertate.games.game.chess.isLightSquare
import org.prolibertate.games.game.chess.rankOf
import org.prolibertate.games.game.chess.seatIsWhite
import org.prolibertate.games.game.chess.squareName
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.chessPieceIconRes
import org.prolibertate.games.ui.theme.WallaceGold

/** Board colours, kept off the theme so the board reads the same in either mode. */
private val LightSquare = Color(0xFFEEDAB4)
private val DarkSquare = Color(0xFF9A7248)
private val WalnutFrame = Color(0xFF4E342E)
private val SelectedSquare = Color(0x8830C030)
private val LastMoveSquare = Color(0x55FFC107)
private val MoveDot = Color(0x66000000)

/**
 * The chess board.
 *
 * Tap a piece, then tap where it goes. The board is always drawn from the local
 * player's side, so a game against the computer as Black is played the way it
 * would be over a real board rather than upside down.
 */
@Composable
fun ChessScreen(
    controller: MatchController<ChessState, ChessMove>,
    localSeat: Int,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    var selected by remember { mutableStateOf<Int?>(null) }
    // A pawn reaching the last rank is one tap that stands for four moves, so
    // the destination is held while the piece is chosen.
    var promotionTo by remember { mutableStateOf<Int?>(null) }
    // A game with nobody left to play it, or one being walked away from, both end
    // through a dialog rather than by silently dropping off the screen.
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(R.string.gamesb_end_game)) }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(R.string.gamesb_title_chess), onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(R.string.gamesb_setting_up)) }
            // A table that never arrives — a host that went away mid-handshake —
            // still has to be leavable.
            abandoned?.let {
                LeftTheTableDialog(it, onExit = onExit, onStay = controller::dismissAbandoned)
            }
            if (confirmingEnd) {
                ConfirmEndDialog(onEnd = onExit, onKeepPlaying = { confirmingEnd = false })
            }
        }
        return
    }

    val flipped = !seatIsWhite(localSeat)
    val fromSelected = selected?.let { from -> legal.filter { it.from == from } }.orEmpty()

    val onSquareTapped: (Int) -> Unit = { square ->
        val destinations = fromSelected.filter { it.to == square }
        when {
            destinations.any { it.promotion != null } -> promotionTo = square
            destinations.isNotEmpty() -> {
                controller.submit(destinations.first())
                selected = null
            }
            // Tapping another of your own pieces switches the selection rather
            // than clearing it, which is what a player expects after a misclick.
            legal.any { it.from == square } -> selected = square
            else -> selected = null
        }
    }

    ScreenScaffold(title = stringResource(R.string.gamesb_title_chess), onBack = onExit, actions = endGameAction) { modifier ->
        BoxWithConstraints(modifier = modifier) {
            val wide = maxWidth > maxHeight
            val boardSide = if (wide) {
                minOf(maxHeight, maxWidth * 0.62f)
            } else {
                minOf(maxWidth, maxHeight * 0.72f)
            }

            val board: @Composable () -> Unit = {
                Board(
                    state = current,
                    legalFromSelected = fromSelected,
                    selected = selected,
                    flipped = flipped,
                    side = boardSide,
                    onTap = onSquareTapped,
                )
            }
            val panel: @Composable (Modifier) -> Unit = { panelModifier ->
                Column(
                    modifier = panelModifier,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusLine(current, localSeat)
                    MoveList(current, modifier = Modifier.weight(1f, fill = false))
                }
            }

            if (wide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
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

            // One dialog at a time, most pressing first. A game nobody can finish
            // comes before the result of one that finished, and before a
            // half-made promotion: there is no point choosing a piece for a move
            // that has nowhere left to go.
            val over = abandoned
            when {
                over != null ->
                    LeftTheTableDialog(over, onExit = onExit, onStay = controller::dismissAbandoned)

                confirmingEnd ->
                    ConfirmEndDialog(onEnd = onExit, onKeepPlaying = { confirmingEnd = false })

                promotionTo != null -> PromotionDialog(
                    white = current.whiteToMove,
                    choices = fromSelected.filter { it.to == promotionTo },
                    onPick = {
                        controller.submit(it)
                        promotionTo = null
                        selected = null
                    },
                    onDismiss = { promotionTo = null },
                )

                current.phase == ChessPhase.GAME_OVER -> ResultDialog(current, onExit)
            }
        }
    }
}

/**
 * Leaving a game on purpose.
 *
 * Chess is the one game here that a player wants out of before the position is
 * settled: a card hand is over in minutes, whereas a game of chess between two
 * people who are no longer enjoying it has no natural end at all.
 */
@Composable
private fun ConfirmEndDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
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

/** The other end has gone, so no further move is ever going to arrive. */
@Composable
private fun LeftTheTableDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(R.string.gamesb_ended_title)) },
        text = { Text(stringResource(R.string.gamesb_ended_body, notice)) },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.gamesb_leave_game)) } },
        dismissButton = { TextButton(onClick = onStay) { Text(stringResource(R.string.gamesb_look_board)) } },
    )
}

@Composable
private fun Board(
    state: ChessState,
    legalFromSelected: List<ChessMove>,
    selected: Int?,
    flipped: Boolean,
    side: Dp,
    onTap: (Int) -> Unit,
) {
    val innerSide = (side - 10.dp).coerceAtLeast(160.dp)
    val squareSide = innerSide / 8
    val destinations = legalFromSelected.map { it.to }.toSet()
    val checkedKing = if (ChessRules.inCheck(state)) state.kingSquare(state.whiteToMove) else null
    val frameShape = RoundedCornerShape(6.dp)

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
            for (row in 0 until 8) {
                Row(modifier = Modifier.weight(1f)) {
                    for (column in 0 until 8) {
                        val display = row * 8 + column
                        // Turning the board round is one subtraction, so the rest of
                        // the screen never has to think about which side is which.
                        val square = if (flipped) 63 - display else display
                        Square(
                            state = state,
                            square = square,
                            squareSide = squareSide,
                            selected = square == selected,
                            isDestination = square in destinations,
                            inCheck = square == checkedKing,
                            showRankLabel = column == 0,
                            showFileLabel = row == 7,
                            modifier = Modifier.weight(1f).fillMaxSize(),
                            onTap = { onTap(square) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Square(
    state: ChessState,
    square: Int,
    squareSide: Dp,
    selected: Boolean,
    isDestination: Boolean,
    inCheck: Boolean,
    showRankLabel: Boolean,
    showFileLabel: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    val piece = state.board[square]
    val touchedByLastMove =
        state.lastMove?.let { square == it.from || square == it.to } == true

    Box(
        modifier = modifier
            .background(if (isLightSquare(square)) LightSquare else DarkSquare)
            .then(if (touchedByLastMove) Modifier.background(LastMoveSquare) else Modifier)
            .then(
                if (inCheck) {
                    Modifier.background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xD9D32F2F),
                                Color(0x44D32F2F),
                                Color.Transparent,
                            ),
                        ),
                    )
                } else {
                    Modifier
                }
            )
            .then(if (selected) Modifier.background(SelectedSquare) else Modifier)
            .clickable { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        if (piece != null) {
            Image(
                painter = painterResource(chessPieceIconRes(piece)),
                contentDescription = null,
                modifier = Modifier.size(squareSide * 0.86f),
            )
        }
        if (isDestination) {
            // A dot for an empty square, a ring for something to take.
            if (piece == null) {
                Box(
                    modifier = Modifier
                        .size(squareSide * 0.28f)
                        .clip(CircleShape)
                        .background(MoveDot)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(squareSide * 0.04f)
                        .border(squareSide * 0.08f, MoveDot, CircleShape)
                )
            }
        }
        // Coordinates on the visual left and bottom outer edges, even when flipped.
        if (showRankLabel) {
            Text(
                text = "${rankOf(square) + 1}",
                fontSize = (squareSide.value * 0.2f).sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isLightSquare(square)) DarkSquare else LightSquare,
                modifier = Modifier.align(Alignment.TopStart).padding(1.dp),
            )
        }
        if (showFileLabel) {
            Text(
                text = "${'a' + fileOf(square)}",
                fontSize = (squareSide.value * 0.2f).sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isLightSquare(square)) DarkSquare else LightSquare,
                modifier = Modifier.align(Alignment.BottomEnd).padding(1.dp),
            )
        }
    }
}

/** The text for how a game ended. The enum's own [ChessOutcome.label] is English and is what gets saved. */
private fun outcomeRes(outcome: ChessOutcome): Int = when (outcome) {
    ChessOutcome.WHITE_WINS -> R.string.gamesb_chess_white_mate
    ChessOutcome.BLACK_WINS -> R.string.gamesb_chess_black_mate
    ChessOutcome.STALEMATE -> R.string.gamesb_chess_stalemate
    ChessOutcome.FIFTY_MOVE -> R.string.gamesb_chess_fifty
    ChessOutcome.REPETITION -> R.string.gamesb_draw_repetition
    ChessOutcome.INSUFFICIENT_MATERIAL -> R.string.gamesb_chess_insufficient
}

private fun pieceNameRes(kind: PieceKind): Int = when (kind) {
    PieceKind.PAWN -> R.string.gamesb_piece_pawn
    PieceKind.KNIGHT -> R.string.gamesb_piece_knight
    PieceKind.BISHOP -> R.string.gamesb_piece_bishop
    PieceKind.ROOK -> R.string.gamesb_piece_rook
    PieceKind.QUEEN -> R.string.gamesb_piece_queen
    PieceKind.KING -> R.string.gamesb_piece_king
}

@Composable
private fun StatusLine(state: ChessState, localSeat: Int) {
    val yourMove = state.turnSeat == localSeat && state.phase == ChessPhase.PLAYING
    Column {
        Text(
            text = state.outcome?.let { stringResource(outcomeRes(it)) } ?: when {
                yourMove && ChessRules.inCheck(state) -> stringResource(R.string.gamesb_chess_in_check)
                yourMove -> stringResource(R.string.gamesb_your_move)
                ChessRules.inCheck(state) -> stringResource(R.string.gamesb_chess_check)
                else -> stringResource(R.string.gamesb_thinking)
            },
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(
                if (seatIsWhite(localSeat)) R.string.gamesb_chess_play_white else R.string.gamesb_chess_play_black,
                state.fullmoveNumber,
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** The game score, two half-moves to a line, most recent at the bottom. */
@Composable
private fun MoveList(state: ChessState, modifier: Modifier = Modifier) {
    if (state.moveLog.isEmpty()) {
        Text(stringResource(R.string.gamesb_no_moves_yet), style = MaterialTheme.typography.bodySmall, modifier = modifier)
        return
    }
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        state.moveLog.chunked(2).forEachIndexed { index, pair ->
            Text(
                text = "${index + 1}. ${pair.joinToString("  ")}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PromotionDialog(
    white: Boolean,
    choices: List<ChessMove>,
    onPick: (ChessMove) -> Unit,
    onDismiss: () -> Unit,
) {
    val order = listOf(PieceKind.QUEEN, PieceKind.ROOK, PieceKind.BISHOP, PieceKind.KNIGHT)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gamesb_chess_promote_to)) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                order.forEach { kind ->
                    val move = choices.firstOrNull { it.promotion == kind } ?: return@forEach
                    FilledTonalButton(
                        onClick = { onPick(move) },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp),
                        modifier = Modifier.size(58.dp),
                    ) {
                        Image(
                            painter = painterResource(chessPieceIconRes(Piece(kind, white))),
                            contentDescription = stringResource(pieceNameRes(kind)),
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.gamesb_cancel)) }
        },
    )
}

@Composable
private fun ResultDialog(state: ChessState, onExit: () -> Unit) {
    var dismissed by remember(state.outcome) { mutableStateOf(false) }
    if (dismissed) return

    AlertDialog(
        onDismissRequest = { dismissed = true },
        title = { Text(stringResource(R.string.gamesb_game_over)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(state.outcome?.let { stringResource(outcomeRes(it)) }.orEmpty(), fontWeight = FontWeight.Bold)
                state.lastMove?.let {
                    Text(
                        text = stringResource(R.string.gamesb_last_move, state.moveLog.lastOrNull() ?: squareName(it.to)),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    text = pluralStringResource(R.plurals.gamesb_half_moves_played, state.moveLog.size, state.moveLog.size),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(R.string.gamesb_leave_game)) } },
        dismissButton = { TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.gamesb_look_board)) } },
    )
}
