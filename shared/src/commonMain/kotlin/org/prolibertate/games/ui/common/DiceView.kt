package org.prolibertate.games.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.prolibertate.games.settings.Settings
import org.prolibertate.games.ui.game.LocalCardSpeed
import org.prolibertate.games.ui.theme.CardBlack
import org.prolibertate.games.ui.theme.CardRed
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.LocalHighlightColor

enum class DieTone {
    IVORY,
    YELLOW,
    RED,
}

/** Pip centres as fractions of the die face in `(0, 1) × (0, 1)`, in casino layout. */
fun diePipPositions(face: Int): List<Pair<Float, Float>> {
    if (face !in 1..6) return emptyList()
    val lo = 0.27f
    val mid = 0.50f
    val hi = 0.73f
    return when (face) {
        1 -> listOf(mid to mid)
        2 -> listOf(lo to lo, hi to hi)
        3 -> listOf(lo to lo, mid to mid, hi to hi)
        4 -> listOf(lo to lo, hi to lo, lo to hi, hi to hi)
        5 -> listOf(lo to lo, hi to lo, mid to mid, lo to hi, hi to hi)
        else -> listOf(lo to lo, hi to lo, lo to mid, hi to mid, lo to hi, hi to hi)
    }
}

/**
 * Shared 3D-shaded pipped die face used by Yahtzee, Backgammon, and Katan.
 */
@Composable
fun DieFaceView(
    face: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    tone: DieTone = DieTone.IVORY,
    selected: Boolean = false,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(size * 0.20f)

    if (face == null) {
        val emptyBg = when (tone) {
            DieTone.IVORY -> Color(0x4DFBF8F1)
            DieTone.YELLOW -> Color(0x4DFFF176)
            DieTone.RED -> Color(0x4DEF9A9A)
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(emptyBg)
                .border(1.dp, Color(0x44000000), shape),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val y = this.size.height / 2f
                drawLine(
                    color = Color(0x551C1B1F),
                    start = Offset(this.size.width * 0.34f, y),
                    end = Offset(this.size.width * 0.66f, y),
                    strokeWidth = (this.size.minDimension * 0.08f).coerceAtLeast(1.5f),
                )
            }
        }
        return
    }

    val elevation = when {
        dimmed -> 0.dp
        selected -> 4.dp
        else -> 2.dp
    }
    val (topColor, bottomColor) = when (tone) {
        DieTone.IVORY -> Color(0xFFFFFCF5) to Color(0xFFE7DEC8)
        DieTone.YELLOW -> Color(0xFFFFF59D) to Color(0xFFFBC02D)
        DieTone.RED -> Color(0xFFE53935) to Color(0xFFB71C1C)
    }
    val borderColor = if (selected) LocalHighlightColor.current else Color(0x55000000)
    val borderWidth = if (selected) 2.5.dp else 1.dp
    val speed = LocalCardSpeed.current.coerceIn(Settings.MIN_SPEED, Settings.MAX_SPEED)
    val popScale = remember { Animatable(1f) }
    LaunchedEffect(face) {
        popScale.snapTo(1.09f)
        popScale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = (180f / speed).roundToInt().coerceAtLeast(45)),
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = popScale.value
                scaleY = popScale.value
            }
            .shadow(elevation, shape)
            .clip(shape)
            .background(Brush.linearGradient(listOf(topColor, bottomColor)))
            .border(borderWidth, borderColor, shape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val inset = w * 0.09f
            val innerCorner = w * 0.14f

            // Subtle top-left bevel highlight & concave face sheen
            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = Offset(inset * 0.5f, inset * 0.5f),
                size = Size(w - inset, h - inset),
                cornerRadius = CornerRadius(innerCorner, innerCorner),
                style = Stroke(width = (w * 0.03f).coerceAtLeast(1f)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset(w * 0.38f, h * 0.35f),
                    radius = w * 0.55f,
                ),
            )

            val pipRadius = w * if (face == 1 && tone == DieTone.IVORY) 0.11f else 0.088f
            val pipColor = when (tone) {
                DieTone.IVORY -> if (face == 1) CardRed else CardBlack
                DieTone.YELLOW -> CardBlack
                DieTone.RED -> Color(0xFFFFFBF2)
            }
            val pipHighlight = when (tone) {
                DieTone.RED -> Color.Black.copy(alpha = 0.35f)
                else -> Color.White.copy(alpha = 0.55f)
            }

            diePipPositions(face).forEach { (fx, fy) ->
                val center = Offset(w * fx, h * fy)
                // Recessed socket rim offset slightly down-right
                drawCircle(
                    color = pipHighlight,
                    radius = pipRadius,
                    center = Offset(center.x + pipRadius * 0.14f, center.y + pipRadius * 0.16f),
                )
                drawCircle(
                    color = pipColor,
                    radius = pipRadius,
                    center = center,
                )
            }

            if (dimmed) {
                drawRect(color = Color(0x701C1B1F))
            }
        }
    }
}
