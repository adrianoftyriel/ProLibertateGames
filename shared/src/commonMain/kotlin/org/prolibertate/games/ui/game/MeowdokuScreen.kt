package org.prolibertate.games.ui.game

import org.prolibertate.games.resources.*
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.meowdoku.MeowdokuMove
import org.prolibertate.games.game.meowdoku.MeowdokuState
import org.prolibertate.games.game.meowdoku.PlaceCat
import org.prolibertate.games.game.meowdoku.Square
import org.prolibertate.games.game.meowdoku.TakeHint
import org.prolibertate.games.game.meowdoku.TogglePencil
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.LocalEndGameHandle
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.meowdokuCatIconRes
import org.prolibertate.games.ui.theme.CardRed
import kotlin.math.abs
import kotlin.math.roundToInt
import org.prolibertate.games.platform.currentTimeMillis

/**
 * How long the second tap of a double tap may take to arrive.
 *
 * 350 ms, the number the original game ships: long enough that a deliberate
 * one-two still reads as one question, short enough that nobody pairs two
 * taps they meant for two separate squares.
 */
private const val DOUBLE_TAP_WINDOW_MILLIS = 350L

/**
 * The region colours, one per cat the board can hold.
 *
 * The board never needs two regions of one colour — a side-ten board has ten
 * regions and the palette has ten — so a region's colour is just its id, and
 * nothing has to be computed to keep neighbours apart. The palette reads as
 * watercolour on purpose: cats are dark ink on top of it, and a square the
 * player has crossed over is too.
 */
private val RegionColours = listOf(
    Color(0xFFF2C6C2), // rose
    Color(0xFFF7E0A6), // butter
    Color(0xFFCDE8C5), // mint
    Color(0xFFC5E3F0), // sky
    Color(0xFFD8CDEB), // lilac
    Color(0xFFEBC9A0), // apricot
    Color(0xFFBFE3D0), // spruce
    Color(0xFFF0D7E3), // blossom
    Color(0xFFCFCFE8), // periwinkle
    Color(0xFFE3E7C1), // lime
)

/**
 * The puzzle board, tapped the way the original's is.
 *
 * One tap crosses a square over; a second tap on the same square within
 * [DOUBLE_TAP_WINDOW_MILLIS] asks the board whether a cat lives there. Drag
 * strokes paint or erase crosses along the line the finger takes, which is
 * how a row gets crossed out in one gesture rather than eight taps. Cats are
 * permanent: tapping one does nothing, and a stroke skips over it.
 */
@Composable
fun MeowdokuScreen(
    controller: MatchController<MeowdokuState, MeowdokuMove>,
    onNewPuzzle: () -> Unit,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(Str.gamesc_end_game)) }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.gamesc_title_meowdoku), onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.gamesc_setting_up)) }
            abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) EndBoardDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    val places = legal.filterIsInstance<PlaceCat>().map { it.square }.toSet()
    val pencils = legal.filterIsInstance<TogglePencil>().map { it.square }.toSet()
    val finished by controller.finished.collectAsState()

    ScreenScaffold(title = stringResource(Str.gamesc_title_meowdoku), onBack = onExit, actions = endGameAction) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    current.solved ->
                        if (current.wrongCats == 0) {
                            stringResource(Str.gamesc_md_solved_clean)
                        } else {
                            pluralStringResource(
                                Plr.gamesc_md_solved_wrong,
                                current.wrongCats,
                                current.wrongCats,
                            )
                        }
                    current.lost -> pluralStringResource(
                        Plr.gamesc_md_lost,
                        current.side - current.catsFound,
                        current.side - current.catsFound,
                    )
                    else -> stringResource(Str.gamesc_md_progress, current.catsFound, current.side)
                },
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    repeat(current.options.hearts) { index ->
                        val alive = index < current.heartsLeft
                        Icon(
                            painter = painterResource(
                                if (alive) Res.drawable.ic_game_hearts else Res.drawable.ic_meow_heart_outline,
                            ),
                            contentDescription = null,
                            tint = if (alive) CardRed else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = pluralStringResource(Plr.gamesc_md_hints, current.hintsLeft, current.hintsLeft),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Board(
                state = current,
                // Moves are refused rather than hidden: an attempt or a note
                // the board would reject (a tap on a cat, mostly) has to die
                // here, in the gesture, where the player can be doing nothing
                // else the same instant.
                onNote = { square -> if (square in pencils) controller.submit(TogglePencil(square)) },
                onAttempt = { square -> if (square in places) controller.submit(PlaceCat(square)) },
            )

            if (TakeHint in legal) {
                FilterChip(
                    selected = false,
                    onClick = { controller.submit(TakeHint) },
                    label = { Text(stringResource(Str.gamesc_md_hint)) },
                )
            }

            if (finished) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onNewPuzzle) { Text(stringResource(Str.gamesc_md_new_puzzle)) }
                    TextButton(onClick = onExit) { Text(stringResource(Str.gamesc_leave)) }
                }
            }

            current.log.takeLast(2).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }

        abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) EndBoardDialog(onExit) { confirmingEnd = false }
    }
}

/**
 * The board as one gesture surface.
 *
 * Cells are drawn by weight inside a square frame, but input is not per-cell:
 * a stroke is one continuous gesture, so the pointer works in board
 * coordinates and maps positions to squares itself. The cell list renders
 * underneath, and the live state is read through [rememberUpdatedState]
 * because a gesture outlives the recompositions it lands in.
 */
@Composable
private fun Board(
    state: MeowdokuState,
    onNote: (Square) -> Unit,
    onAttempt: (Square) -> Unit,
) {
    val side = state.side
    val current by rememberUpdatedState(state)
    val note by rememberUpdatedState(onNote)
    val attempt by rememberUpdatedState(onAttempt)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .aspectRatio(1f)
                .pointerInput(side) {
                    val cellPx = size.width.toFloat() / side
                    var lastTap: Square? = null
                    var lastTapAt = 0L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val board = current
                        val start = squareAt(down.position, cellPx, side)
                            ?: return@awaitEachGesture
                        if (start in board.cats) return@awaitEachGesture

                        val now = currentTimeMillis()
                        if (start == lastTap && now - lastTapAt < DOUBLE_TAP_WINDOW_MILLIS) {
                            // The second tap of a pair: the cat attempt, and
                            // no note — the cross it lands on was drawn by
                            // this pair's first tap, and the board replaces it.
                            lastTap = null
                            attempt(start)
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                change?.consume()
                            } while (change != null && change.pressed)
                            return@awaitEachGesture
                        }

                        // The first tap: a note, and the stroke that may follow
                        // paints the same note everywhere it goes.
                        lastTap = start
                        lastTapAt = now
                        val erasing = start in board.marks
                        note(start)
                        val marks = board.marks.toMutableSet()
                        marks.flip(start)
                        var previous = start

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) break
                            change.consume()
                            val here = squareAt(change.position, cellPx, side) ?: continue
                            if (here == previous) continue
                            for (square in path(previous, here)) {
                                if (square in board.cats) continue
                                // `marks` is the stroke's own mirror: the base
                                // board plus every note this stroke has
                                // already submitted. The state flow lags a
                                // frame behind submissions, and a stroke that
                                // crosses a square twice must leave it at the
                                // stroke's target, not flip it back.
                                //
                                // Erasing means "flip everything still
                                // crossed"; painting means "flip everything
                                // still blank" — which is the same test read
                                // two ways: flip while marked == erasing.
                                if ((square in marks) == erasing) {
                                    note(square)
                                    marks.flip(square)
                                }
                            }
                            previous = here
                        }
                    }
                }
        ) {
            Column(modifier = Modifier.aspectRatio(1f)) {
                for (row in 0 until side) {
                    Row(modifier = Modifier.weight(1f)) {
                        for (col in 0 until side) {
                            CellView(
                                square = Square(row, col),
                                state = current,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Bold dark-ink boundaries separating coloured regions + outer frame.
            Canvas(modifier = Modifier.matchParentSize()) {
                val cellPx = this.size.width / side
                val ink = Color(0xFF1C1B1F)
                val borderW = 2.6.dp.toPx()

                for (r in 0 until side) {
                    for (c in 0 until side) {
                        val region = current.regionOf(Square(r, c))
                        if (c + 1 < side && current.regionOf(Square(r, c + 1)) != region) {
                            val x = (c + 1) * cellPx
                            drawLine(
                                color = ink,
                                start = Offset(x, r * cellPx),
                                end = Offset(x, (r + 1) * cellPx),
                                strokeWidth = borderW,
                                cap = StrokeCap.Square,
                            )
                        }
                        if (r + 1 < side && current.regionOf(Square(r + 1, c)) != region) {
                            val y = (r + 1) * cellPx
                            drawLine(
                                color = ink,
                                start = Offset(c * cellPx, y),
                                end = Offset((c + 1) * cellPx, y),
                                strokeWidth = borderW,
                                cap = StrokeCap.Square,
                            )
                        }
                    }
                }

                drawRect(
                    color = ink,
                    topLeft = Offset(borderW / 2f, borderW / 2f),
                    size = Size(this.size.width - borderW, this.size.height - borderW),
                    style = Stroke(width = borderW),
                )
            }
        }
    }
}

/** Which square a pointer position is over, or null if it has left the board. */
private fun squareAt(position: Offset, cellPx: Float, side: Int): Square? {
    val col = (position.x / cellPx).toInt()
    val row = (position.y / cellPx).toInt()
    if (row !in 0 until side || col !in 0 until side) return null
    return Square(row, col)
}

/** Add the square, or drop it if it was already there — the stroke's own toggle. */
private fun MutableSet<Square>.flip(square: Square) {
    if (!add(square)) remove(square)
}

/**
 * The squares between two consecutive pointer reads, endpoints not repeated.
 *
 * A fast stroke publishes fewer positions than it crosses cells, so the line
 * between two reads is walked in whole-cell steps. [path] returns at most one
 * square per cell crossed, in order, which is what lets a stroke cross a row
 * in one drag without missing the squares between two events.
 */
private fun path(from: Square, to: Square): List<Square> {
    val dr = to.row - from.row
    val dc = to.col - from.col
    val steps = maxOf(abs(dr), abs(dc))
    if (steps <= 1) return listOf(to)
    return (1..steps).map { i ->
        Square(
            from.row + (dr * i.toFloat() / steps).roundToInt(),
            from.col + (dc * i.toFloat() / steps).roundToInt(),
        )
    }
}

@Composable
private fun CellView(
    square: Square,
    state: MeowdokuState,
    modifier: Modifier,
) {
    val isCat = square in state.cats
    val isMark = square in state.marks
    val revealMissedCat = state.lost && !isCat && state.isCatSquare(square)
    val justWrong = state.lastWrong && state.lastSquare == square
    val region = state.regionOf(square)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(RegionColours[region % RegionColours.size])
            .border(0.75.dp, Color(0x22000000))
            .then(
                if (justWrong) Modifier.border(3.dp, CardRed) else Modifier
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isCat -> Image(
                painter = painterResource(meowdokuCatIconRes(region)),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.84f),
            )
            revealMissedCat -> Image(
                painter = painterResource(meowdokuCatIconRes(region)),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.76f).alpha(0.35f),
            )
            isMark -> Icon(
                painter = painterResource(Res.drawable.ic_meow_paw_mark),
                contentDescription = null,
                tint = Color(0x991C1B1F),
                modifier = Modifier.fillMaxSize(0.46f),
            )
        }
    }
}

@Composable
private fun EndBoardDialog(onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text(stringResource(Str.gamesc_end_title)) },
        text = { Text(stringResource(Str.gamesc_end_body_board)) },
        confirmButton = {
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text(stringResource(Str.gamesc_end_confirm)) }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text(stringResource(Str.gamesc_keep_playing)) } },
    )
}

@Composable
private fun LeftBoardDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(Str.gamesc_left_title)) },
        text = { Text(notice) },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(Str.gamesc_leave_game)) } },
        dismissButton = { TextButton(onClick = onStay) { Text(stringResource(Str.gamesc_look_board)) } },
    )
}
