package org.prolibertate.games.ui.common

import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.cos
import kotlin.math.sin
import org.prolibertate.games.game.chess.Piece
import org.prolibertate.games.game.chess.PieceKind
import org.prolibertate.games.ui.theme.WallaceGold
import kotlin.math.PI

fun chessPieceIconRes(piece: Piece): DrawableResource = when (piece.kind) {
    PieceKind.KING -> if (piece.white) Res.drawable.ic_chess_w_king else Res.drawable.ic_chess_b_king
    PieceKind.QUEEN -> if (piece.white) Res.drawable.ic_chess_w_queen else Res.drawable.ic_chess_b_queen
    PieceKind.ROOK -> if (piece.white) Res.drawable.ic_chess_w_rook else Res.drawable.ic_chess_b_rook
    PieceKind.BISHOP -> if (piece.white) Res.drawable.ic_chess_w_bishop else Res.drawable.ic_chess_b_bishop
    PieceKind.KNIGHT -> if (piece.white) Res.drawable.ic_chess_w_knight else Res.drawable.ic_chess_b_knight
    PieceKind.PAWN -> if (piece.white) Res.drawable.ic_chess_w_pawn else Res.drawable.ic_chess_b_pawn
}

fun meowdokuCatIconRes(region: Int): DrawableResource = when (region.mod(10)) {
    0 -> Res.drawable.ic_cat_0
    1 -> Res.drawable.ic_cat_1
    2 -> Res.drawable.ic_cat_2
    3 -> Res.drawable.ic_cat_3
    4 -> Res.drawable.ic_cat_4
    5 -> Res.drawable.ic_cat_5
    6 -> Res.drawable.ic_cat_6
    7 -> Res.drawable.ic_cat_7
    8 -> Res.drawable.ic_cat_8
    else -> Res.drawable.ic_cat_9
}

/**
 * Draws a warm wood-grain surface inside [clipRect] with subtle grain bands and sheen.
 */
fun DrawScope.drawWoodGrain(
    baseColor: Color,
    grainColor: Color,
    horizontal: Boolean = true,
) {
    clipRect {
        drawRect(color = baseColor)
        val span = if (horizontal) size.height else size.width
        val length = if (horizontal) size.width else size.height
        val step = (span / 14f).coerceAtLeast(6f)
        var pos = step * 0.5f
        var index = 0
        while (pos < span) {
            val alpha = if (index % 3 == 0) 0.16f else if (index % 2 == 0) 0.08f else 0.11f
            val thickness = (step * if (index % 3 == 0) 0.30f else 0.18f).coerceAtLeast(1.2f)
            if (horizontal) {
                drawLine(
                    color = grainColor.copy(alpha = alpha),
                    start = Offset(0f, pos),
                    end = Offset(length, pos),
                    strokeWidth = thickness,
                )
            } else {
                drawLine(
                    color = grainColor.copy(alpha = alpha),
                    start = Offset(pos, 0f),
                    end = Offset(pos, length),
                    strokeWidth = thickness,
                )
            }
            pos += step
            index++
        }
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.10f),
                ),
            ),
        )
    }
}

/**
 * Draws a 3D-shaded turned checker/backgammon disc with cast shadow, dome gradient,
 * concentric lathe ridges, and an optional crowned double-rim accent.
 */
fun DrawScope.drawBeveledChecker(
    center: Offset,
    radius: Float,
    lightPiece: Boolean,
    showRidges: Boolean = true,
    crownedRim: Boolean = false,
) {
    if (radius <= 0f) return
    val shadowOffset = Offset(radius * 0.07f, radius * 0.10f)
    drawCircle(
        color = Color(0x55000000),
        radius = radius * 0.99f,
        center = center + shadowOffset,
    )

    val (topColor, bottomColor, edgeColor, ridgeColor) = if (lightPiece) {
        listOf(
            Color(0xFFFFFCF5),
            Color(0xFFD9CDB8),
            Color(0xFF8D7B65),
            Color(0x406D5C49),
        )
    } else {
        listOf(
            Color(0xFF423E3A),
            Color(0xFF151311),
            Color(0xFF0A0908),
            Color(0x38FFFFFF),
        )
    }

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(topColor, bottomColor),
            center = Offset(center.x - radius * 0.28f, center.y - radius * 0.28f),
            radius = radius * 1.45f,
        ),
        radius = radius,
        center = center,
    )

    if (showRidges && radius >= 6f) {
        val stroke = (radius * 0.065f).coerceAtLeast(1f)
        drawCircle(
            color = ridgeColor,
            radius = radius * 0.72f,
            center = center,
            style = Stroke(width = stroke),
        )
        drawCircle(
            color = ridgeColor,
            radius = radius * 0.44f,
            center = center,
            style = Stroke(width = stroke),
        )
    }

    drawCircle(
        color = if (crownedRim) WallaceGold else edgeColor,
        radius = radius,
        center = center,
        style = Stroke(width = (radius * if (crownedRim) 0.14f else 0.09f).coerceAtLeast(1.2f)),
    )
}

/**
 * Draws a 3D casino poker chip with cast shadow, 6 radial edge stripes, recessed
 * inner medallion, and an ornate gold ring when [locked] in a completed Sequence.
 */
fun DrawScope.drawPokerChip(
    center: Offset,
    radius: Float,
    teamColor: Color,
    locked: Boolean,
) {
    if (radius <= 0f) return
    drawCircle(
        color = Color(0x5A000000),
        radius = radius,
        center = Offset(center.x + radius * 0.08f, center.y + radius * 0.10f),
    )

    // Base chip body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(teamColor, teamColor.copy(alpha = 0.85f)),
            center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
            radius = radius * 1.3f,
        ),
        radius = radius,
        center = center,
    )

    // 6 radial white edge stripes around the rim
    val stripeWidth = (radius * 0.22f).coerceAtLeast(1.2f)
    val innerR = radius * 0.66f
    val outerR = radius * 0.96f
    for (i in 0 until 6) {
        val angle = (i * 60.0) * PI / 180.0
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()
        drawLine(
            color = Color(0xE6FFFFFF),
            start = Offset(center.x + cosA * innerR, center.y + sinA * innerR),
            end = Offset(center.x + cosA * outerR, center.y + sinA * outerR),
            strokeWidth = stripeWidth,
        )
    }

    // Recessed inner disc
    drawCircle(
        color = teamColor,
        radius = radius * 0.65f,
        center = center,
    )
    drawCircle(
        color = if (locked) WallaceGold else Color(0xAAFFFFFF),
        radius = radius * 0.65f,
        center = center,
        style = Stroke(width = (radius * if (locked) 0.14f else 0.08f).coerceAtLeast(1f)),
    )

    // Outer rim stroke
    drawCircle(
        color = if (locked) WallaceGold else Color(0x66000000),
        radius = radius,
        center = center,
        style = Stroke(width = (radius * if (locked) 0.14f else 0.08f).coerceAtLeast(1f)),
    )

    // Locked sequence star emblem in center
    if (locked && radius >= 6f) {
        val sr = radius * 0.34f
        val star = Path().apply {
            moveTo(center.x, center.y - sr)
            lineTo(center.x + sr * 0.32f, center.y - sr * 0.32f)
            lineTo(center.x + sr, center.y)
            lineTo(center.x + sr * 0.32f, center.y + sr * 0.32f)
            lineTo(center.x, center.y + sr)
            lineTo(center.x - sr * 0.32f, center.y + sr * 0.32f)
            lineTo(center.x - sr, center.y)
            lineTo(center.x - sr * 0.32f, center.y - sr * 0.32f)
            close()
        }
        drawPath(star, Color(0xFFFDF8E8))
    }
}
