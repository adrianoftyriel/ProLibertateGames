package org.prolibertate.games.ui.game

import org.jetbrains.compose.resources.DrawableResource
import org.prolibertate.games.i18n.Str

import org.prolibertate.games.i18n.stringResource
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.ui.LocalEndGameHandle
import org.prolibertate.games.ui.common.CARD_ASPECT
import org.prolibertate.games.ui.common.iconRes
import org.prolibertate.games.ui.theme.Parchment
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.LocalHighlightColor

/**
 * The furniture every patience table needs.
 *
 * FreeCell, Spider and Pyramid lay their cards out quite differently but they
 * are all made of the same three things: a place a card sits, an empty place
 * that can still be tapped into, and the two dialogs for leaving.
 */
val TABLE_CARD_WIDTH: Dp = 44.dp
val TABLE_CARD_HEIGHT: Dp = TABLE_CARD_WIDTH / CARD_ASPECT

/** Overlapped by a third, which hides as little as a stack can afford to. */
val TABLE_STACK_STEP: Dp = TABLE_CARD_HEIGHT * 2f / 3f

/**
 * Shared emerald baize table surface with radial lighting, subtle fabric weave,
 * and an optional inset antique-gold table rail.
 */
@Composable
fun FeltTableSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    showRail: Boolean = true,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Color(0x55000000), shape),
        contentAlignment = contentAlignment,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val radius = (size.maxDimension * 0.65f).coerceAtLeast(1f)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1F6B28), Color(0xFF0A3511)),
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = radius,
                ),
            )
            clipRect {
                val step = maxOf(6.dp.toPx(), 10f)
                val stroke = (step * 0.14f).coerceAtLeast(1f)
                var x = 0f
                while (x < size.width) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.025f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = stroke,
                    )
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color.Black.copy(alpha = 0.04f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = stroke,
                    )
                    y += step
                }
            }
            if (showRail) {
                val inset = 4.dp.toPx()
                val railCorner = (cornerRadius.toPx() - inset).coerceAtLeast(2f)
                if (size.width > inset * 2 && size.height > inset * 2) {
                    drawRoundRect(
                        color = WallaceGold.copy(alpha = 0.22f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2, size.height - inset * 2),
                        cornerRadius = CornerRadius(railCorner, railCorner),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
        }
        content()
    }
}

@Composable
fun TableSlot(
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = TABLE_CARD_WIDTH,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(width * 0.12f)
    val highlight = LocalHighlightColor.current
    Box(
        modifier = modifier
            .width(width)
            .border(
                border = BorderStroke(if (highlighted) 3.dp else 0.dp, highlight),
                shape = shape,
            )
            .clickable { onClick() },
    ) {
        content()
    }
}

/** A recessed place with no card on it, drawn so it is still somewhere to aim at. */
@Composable
fun EmptySpace(
    label: String = "",
    width: Dp = TABLE_CARD_WIDTH,
    suit: Suit? = null,
    iconRes: DrawableResource? = null,
) {
    val shape = RoundedCornerShape(width * 0.12f)
    Box(
        modifier = Modifier
            .width(width)
            .height(width / CARD_ASPECT)
            .background(Color(0x4D041C08), shape)
            .border(1.dp, Parchment.copy(alpha = 0.28f), shape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            suit != null -> Icon(
                painter = painterResource(suit.iconRes()),
                contentDescription = null,
                tint = Parchment.copy(alpha = 0.42f),
                modifier = Modifier.size(width * 0.42f),
            )
            iconRes != null -> Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = Parchment.copy(alpha = 0.55f),
                modifier = Modifier.size(width * 0.44f),
            )
            label.isNotEmpty() -> Text(label, color = Parchment.copy(alpha = 0.5f))
        }
    }
}

@Composable
fun PatienceEndDialog(what: String, onEnd: () -> Unit, onKeepPlaying: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepPlaying,
        title = { Text(stringResource(Str.shell_end_game_title)) },
        text = { Text(what) },
        confirmButton = {
            // Ending a game on purpose also forgets the saved position: only
            // leaving the table keeps it to be picked up again.
            val handle = LocalEndGameHandle.current
            TextButton(onClick = { handle.end(); onEnd() }) { Text(stringResource(Str.shell_end_game_confirm)) }
        },
        dismissButton = { TextButton(onClick = onKeepPlaying) { Text(stringResource(Str.shell_keep_playing)) } },
    )
}

@Composable
fun PatienceLeftDialog(notice: String, onExit: () -> Unit, onStay: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text(stringResource(Str.shell_game_ended_title)) },
        text = { Text(notice) },
        confirmButton = { TextButton(onClick = onExit) { Text(stringResource(Str.shell_leave_game)) } },
        dismissButton = { TextButton(onClick = onStay) { Text(stringResource(Str.shell_look_at_table)) } },
    )
}
