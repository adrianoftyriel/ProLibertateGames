package org.prolibertate.games.ui.game.catan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.R
import org.prolibertate.games.game.catan.Commodity
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.EventFace
import org.prolibertate.games.game.catan.Good
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.Track

@DrawableRes
fun Resource.iconRes(): Int = when (this) {
    Resource.LUMBER -> R.drawable.ic_catan_res_lumber
    Resource.BRICK -> R.drawable.ic_catan_res_brick
    Resource.WOOL -> R.drawable.ic_catan_res_wool
    Resource.GRAIN -> R.drawable.ic_catan_res_grain
    Resource.ORE -> R.drawable.ic_catan_res_ore
}

@DrawableRes
fun Commodity.iconRes(): Int = when (this) {
    Commodity.CLOTH -> R.drawable.ic_catan_com_cloth
    Commodity.COIN -> R.drawable.ic_catan_com_coin
    Commodity.PAPER -> R.drawable.ic_catan_com_paper
}

@DrawableRes
fun Good.iconRes(): Int = resource?.iconRes() ?: commodity!!.iconRes()

@DrawableRes
fun BuildKind.iconRes(): Int = when (this) {
    BuildKind.ROAD -> R.drawable.ic_catan_build_road
    BuildKind.SETTLEMENT -> R.drawable.ic_catan_build_settlement
    BuildKind.CITY -> R.drawable.ic_catan_build_city
    BuildKind.WALL -> R.drawable.ic_catan_build_wall
    BuildKind.KNIGHT -> R.drawable.ic_catan_build_knight
    BuildKind.SHIP -> R.drawable.ic_catan_build_ship
    BuildKind.RAID -> R.drawable.ic_catan_build_raid
    BuildKind.DIG -> R.drawable.ic_catan_build_dig
    BuildKind.WONDER -> R.drawable.ic_catan_build_wonder
    BuildKind.BRIDGE -> R.drawable.ic_catan_build_bridge
}

@DrawableRes
fun DevCardType.iconRes(): Int = when (this) {
    DevCardType.KNIGHT -> R.drawable.ic_catan_build_knight
    DevCardType.ROAD_BUILDING -> R.drawable.ic_catan_build_road
    DevCardType.MONOPOLY -> R.drawable.ic_catan_dev_monopoly
    DevCardType.YEAR_OF_PLENTY -> R.drawable.ic_catan_dev_plenty
    DevCardType.VICTORY_POINT -> R.drawable.ic_catan_dev_vp
}

@DrawableRes
fun Track.iconRes(): Int = when (this) {
    Track.TRADE -> R.drawable.ic_catan_track_trade
    Track.POLITICS -> R.drawable.ic_ui_crown
    Track.SCIENCE -> R.drawable.ic_catan_track_science
}

@DrawableRes
fun EventFace.iconRes(): Int = when (this) {
    EventFace.SHIP -> R.drawable.ic_catan_barbarian_ship
    EventFace.TRADE,
    EventFace.POLITICS,
    EventFace.SCIENCE,
    -> R.drawable.ic_catan_city_gate
}

/** Distinctive geometric heraldic emblem per seat so colour is never the sole cue. */
enum class SeatCrest { DIAMOND, CIRCLE, TRIANGLE, CROSS }

fun seatCrest(seat: Int): SeatCrest =
    SeatCrest.entries[Math.floorMod(seat, SeatCrest.entries.size)]

/** High-contrast ink (dark charcoal on bright seat swatches like white, white otherwise). */
fun seatInkColor(seatColor: Color): Color =
    if (seatColor.luminance() > 0.55f) Color(0xFF1B1B1B) else Color.White

/** Draws a crisp heraldic crest for [seat] centred at [center] inside [radius]. */
fun DrawScope.drawSeatCrest(
    seat: Int,
    center: Offset,
    radius: Float,
    color: Color,
) {
    if (radius <= 0.5f) return
    val stroke = Stroke(width = (radius * 0.38f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
    when (seatCrest(seat)) {
        SeatCrest.DIAMOND -> {
            val p = Path().apply {
                moveTo(center.x, center.y - radius)
                lineTo(center.x + radius * 0.85f, center.y)
                lineTo(center.x, center.y + radius)
                lineTo(center.x - radius * 0.85f, center.y)
                close()
            }
            drawPath(p, color = color)
        }

        SeatCrest.CIRCLE -> {
            drawCircle(
                color = color,
                radius = radius * 0.78f,
                center = center,
                style = stroke,
            )
        }

        SeatCrest.TRIANGLE -> {
            val p = Path().apply {
                moveTo(center.x, center.y - radius)
                lineTo(center.x + radius * 0.9f, center.y + radius * 0.75f)
                lineTo(center.x - radius * 0.9f, center.y + radius * 0.75f)
                close()
            }
            drawPath(p, color = color)
        }

        SeatCrest.CROSS -> {
            val arm = radius * 0.85f
            val w = (radius * 0.42f).coerceAtLeast(1.4f)
            drawLine(
                color = color,
                start = Offset(center.x - arm, center.y),
                end = Offset(center.x + arm, center.y),
                strokeWidth = w,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = color,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = w,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Circular seat swatch displaying both the player's colour and heraldic [SeatCrest]. */
@Composable
fun SeatCrestBadge(
    seat: Int,
    seatColor: Color,
    outline: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
) {
    val ink = seatInkColor(seatColor)
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension * 0.48f
        drawCircle(color = seatColor, radius = r, center = center)
        drawCircle(
            color = outline,
            radius = r,
            center = center,
            style = Stroke(width = (this.size.minDimension * 0.09f).coerceAtLeast(1f)),
        )
        drawSeatCrest(seat = seat, center = center, radius = r * 0.56f, color = ink)
    }
}
