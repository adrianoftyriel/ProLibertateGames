package org.prolibertate.games.ui.game

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.pluralStringResource
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.ui.LocalEndGameHandle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.pegsolitaire.Hole
import org.prolibertate.games.game.pegsolitaire.PegBoard
import org.prolibertate.games.game.pegsolitaire.PegJump
import org.prolibertate.games.game.pegsolitaire.PegSolitaireMove
import org.prolibertate.games.game.pegsolitaire.PegSolitaireState
import org.prolibertate.games.net.MatchController
import org.prolibertate.games.ui.ScreenScaffold
import org.prolibertate.games.ui.common.drawWoodGrain
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.LocalHighlightColor

/**
 * The peg board.
 *
 * One layout serves both board shapes. Each hole is placed at a position in
 * hole-widths rather than pixels, and a triangle simply offsets its rows by half
 * a hole so they stagger — which is the same thing that gives a triangular hole
 * six neighbours instead of four. Scaling that grid to whatever width the phone
 * has is then the only sizing decision left.
 */
@Composable
fun PegSolitaireScreen(
    controller: MatchController<PegSolitaireState, PegSolitaireMove>,
    onRestart: () -> Unit,
    onExit: () -> Unit,
) {
    val state by controller.state.collectAsState()
    val legal by controller.legalMoves.collectAsState()
    val abandoned by controller.abandoned.collectAsState()

    var selected by remember { mutableStateOf<Hole?>(null) }
    var confirmingEnd by remember { mutableStateOf(false) }

    val endGameAction: @Composable () -> Unit = {
        TextButton(onClick = { confirmingEnd = true }) { Text(stringResource(Str.gamesc_end_game)) }
    }

    val current = state
    if (current == null) {
        ScreenScaffold(title = stringResource(Str.gamesc_title_pegsolitaire), onBack = onExit, actions = endGameAction) { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) { Text(stringResource(Str.gamesc_setting_up)) }
            abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
            if (confirmingEnd) EndBoardDialog(onExit) { confirmingEnd = false }
        }
        return
    }

    val jumps = legal.filterIsInstance<PegJump>()
    val movable = jumps.map { it.from }.toSet()
    val landings = selected?.let { from -> jumps.filter { it.from == from } }.orEmpty()
    val destinations = landings.map { it.to }.toSet()
    val finished = jumps.isEmpty()

    ScreenScaffold(title = stringResource(Str.gamesc_title_pegsolitaire), onBack = onExit, actions = endGameAction) { modifier ->
        Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = when {
                    current.solved ->
                        pluralStringResource(Plr.gamesc_peg_solved, current.jumps, current.jumps)
                    finished ->
                        pluralStringResource(Plr.gamesc_peg_stuck, current.remaining, current.remaining)
                    selected != null -> stringResource(Str.gamesc_peg_tap_hole)
                    else -> stringResource(Str.gamesc_peg_tap_peg)
                },
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(
                    Str.gamesc_peg_info,
                    current.board.label,
                    pluralStringResource(Plr.gamesc_peg_left, current.remaining, current.remaining),
                    pluralStringResource(Plr.gamesc_peg_jumps_made, current.jumps, current.jumps),
                ),
                style = MaterialTheme.typography.bodySmall,
            )

            Board(
                state = current,
                selected = selected,
                movable = movable,
                destinations = destinations,
                onTap = { hole ->
                    selected = when {
                        // Completing a jump takes priority: the tapped hole is
                        // one the selected peg was offered.
                        selected != null && destinations.contains(hole) -> {
                            controller.submit(PegJump(from = selected!!, to = hole))
                            null
                        }

                        movable.contains(hole) -> hole
                        else -> null
                    }
                },
            )

            if (finished) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRestart) { Text(stringResource(Str.gamesc_peg_play_again)) }
                    TextButton(onClick = onExit) { Text(stringResource(Str.gamesc_leave)) }
                }
            }

            current.log.takeLast(3).forEach {
                Text(it, style = MaterialTheme.typography.bodySmall)
            }
        }

        abandoned?.let { LeftBoardDialog(it, onExit, controller::dismissAbandoned) }
        if (confirmingEnd) EndBoardDialog(onExit) { confirmingEnd = false }
    }
}

@Composable
private fun Board(
    state: PegSolitaireState,
    selected: Hole?,
    movable: Set<Hole>,
    destinations: Set<Hole>,
    onTap: (Hole) -> Unit,
) {
    val board = state.board
    val holes = remember(board) { board.holes().toList() }
    val places = remember(board) { holes.associateWith { placeOf(board, it) } }
    val xs = places.values.map { it.first }
    val ys = places.values.map { it.second }
    val minX = xs.min()
    val minY = ys.min()
    val spanX = xs.max() - minX
    val spanY = ys.max() - minY

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val boardPadding = 16.dp
        val availableW = (maxWidth - boardPadding * 2).coerceAtLeast(120.dp)
        // One extra hole-width so the last column has somewhere to sit.
        val cell: Dp = availableW / (spanX + 1f)
        val gridW = cell * (spanX + 1f)
        val gridH = cell * (spanY + 1f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(gridH + boardPadding * 2),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val oakBase = Color(0xFFB6834D)
                val oakGrain = Color(0xFF6B421E)
                val walnutRim = Color(0xFF4E3018)
                val grooveInk = Color(0x552E1A0B)

                if (board.isTriangular) {
                    val padPx = boardPadding.toPx()
                    val cellPx = cell.toPx()
                    val cx = this.size.width / 2f
                    val topY = padPx - cellPx * 0.28f
                    val botY = this.size.height - padPx + cellPx * 0.36f
                    val leftX = cx - gridW.toPx() / 2f - cellPx * 0.42f
                    val rightX = cx + gridW.toPx() / 2f + cellPx * 0.42f
                    val triPath = Path().apply {
                        moveTo(cx, topY)
                        lineTo(rightX, botY)
                        lineTo(leftX, botY)
                        close()
                    }
                    clipPath(triPath) {
                        drawWoodGrain(oakBase, oakGrain)
                    }
                    drawPath(
                        path = triPath,
                        color = walnutRim,
                        style = Stroke(width = 6.dp.toPx(), join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = triPath,
                        color = WallaceGold.copy(alpha = 0.25f),
                        style = Stroke(width = 1.5.dp.toPx(), join = StrokeJoin.Round),
                    )
                } else {
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    val r = (minOf(this.size.width, this.size.height) * 0.495f)
                    val platter = Path().apply {
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                cx - r, cy - r, cx + r, cy + r,
                            ),
                        )
                    }
                    clipPath(platter) {
                        drawWoodGrain(oakBase, oakGrain)
                    }
                    // Carved marble-storage gutter ring near the outer rim
                    drawCircle(
                        color = grooveInk,
                        radius = r * 0.90f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 3.5.dp.toPx()),
                    )
                    drawCircle(
                        color = walnutRim,
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = 4.dp.toPx()),
                    )
                }
            }

            Box(modifier = Modifier.size(width = gridW, height = gridH)) {
                holes.forEach { hole ->
                    val (x, y) = places.getValue(hole)
                    HoleView(
                        filled = state.pegs.contains(hole),
                        selected = hole == selected,
                        canMove = movable.contains(hole),
                        showMovableHint = selected == null && movable.contains(hole),
                        isDestination = destinations.contains(hole),
                        size = cell,
                        modifier = Modifier.offset(x = cell * (x - minX), y = cell * (y - minY)),
                        onTap = { onTap(hole) },
                    )
                }
            }
        }
    }
}

/**
 * Where a hole sits, in hole-widths from the board's top left.
 *
 * The half-hole shift on a triangle is the whole difference between the two
 * geometries as far as drawing is concerned.
 */
private fun placeOf(board: PegBoard, hole: Hole): Pair<Float, Float> =
    if (board.isTriangular) {
        (hole.col - hole.row / 2f) to hole.row.toFloat()
    } else {
        hole.col.toFloat() to hole.row.toFloat()
    }

@Composable
private fun HoleView(
    filled: Boolean,
    selected: Boolean,
    canMove: Boolean,
    showMovableHint: Boolean,
    isDestination: Boolean,
    size: Dp,
    modifier: Modifier,
    onTap: () -> Unit,
) {
    val highlight = LocalHighlightColor.current
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        val diameter = size * 0.76f
        Box(
            modifier = Modifier
                .size(diameter)
                .then(
                    if (selected || isDestination) {
                        Modifier.border(2.5.dp, highlight, CircleShape)
                    } else if (filled && showMovableHint) {
                        Modifier.border(1.2.dp, Color(0x99FFF8E1), CircleShape)
                    } else {
                        Modifier
                    }
                )
                .clickable(enabled = (filled && canMove) || isDestination) { onTap() },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(3.dp)) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.minDimension / 2f
                if (filled) {
                    // 3D ruby-red glass marble
                    drawCircle(
                        color = Color(0x55000000),
                        radius = r * 0.96f,
                        center = Offset(center.x + r * 0.08f, center.y + r * 0.10f),
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFF6B6B), Color(0xFFD31922), Color(0xFF7A0A10)),
                            center = Offset(center.x - r * 0.30f, center.y - r * 0.30f),
                            radius = r * 1.35f,
                        ),
                        radius = r * 0.95f,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0xDDFDF8E8),
                        radius = r * 0.22f,
                        center = Offset(center.x - r * 0.32f, center.y - r * 0.32f),
                    )
                } else {
                    // Recessed dark-wood dimple
                    val dimpleR = r * 0.74f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF28170B), Color(0xFF472A16)),
                            center = Offset(center.x + dimpleR * 0.15f, center.y + dimpleR * 0.15f),
                            radius = dimpleR * 1.2f,
                        ),
                        radius = dimpleR,
                        center = center,
                    )
                    drawCircle(
                        color = Color(0x33FFFFFF),
                        radius = dimpleR,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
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
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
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
