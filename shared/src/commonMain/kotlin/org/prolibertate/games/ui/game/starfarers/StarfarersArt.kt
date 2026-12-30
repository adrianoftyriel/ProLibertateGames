package org.prolibertate.games.ui.game.starfarers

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
import org.jetbrains.compose.resources.DrawableResource
import org.prolibertate.games.game.starfarers.AlienCiv
import org.prolibertate.games.game.starfarers.PlanetTokenKind
import org.prolibertate.games.game.starfarers.SfResource
import org.prolibertate.games.game.starfarers.ShipKind
import org.prolibertate.games.game.starfarers.UpgradeKind
import org.prolibertate.games.resources.Res
import org.prolibertate.games.resources.ic_game_starfarers
import org.prolibertate.games.resources.ic_sf_colony
import org.prolibertate.games.resources.ic_sf_encounter
import org.prolibertate.games.resources.ic_sf_ice
import org.prolibertate.games.resources.ic_sf_medal
import org.prolibertate.games.resources.ic_sf_mod_booster
import org.prolibertate.games.resources.ic_sf_mod_cannon
import org.prolibertate.games.resources.ic_sf_mod_freight
import org.prolibertate.games.resources.ic_sf_pirate
import org.prolibertate.games.resources.ic_sf_res_carbon
import org.prolibertate.games.resources.ic_sf_res_food
import org.prolibertate.games.resources.ic_sf_res_fuel
import org.prolibertate.games.resources.ic_sf_res_goods
import org.prolibertate.games.resources.ic_sf_res_ore
import org.prolibertate.games.resources.ic_sf_ship_colony
import org.prolibertate.games.resources.ic_sf_ship_trade
import org.prolibertate.games.resources.ic_sf_spaceport
import org.prolibertate.games.resources.ic_sf_station

/** Maps each Starfarers resource to its monochrome Compose vector drawable. */
fun SfResource.iconRes(): DrawableResource = when (this) {
    SfResource.FUEL -> Res.drawable.ic_sf_res_fuel
    SfResource.FOOD -> Res.drawable.ic_sf_res_food
    SfResource.ORE -> Res.drawable.ic_sf_res_ore
    SfResource.CARBON -> Res.drawable.ic_sf_res_carbon
    SfResource.GOODS -> Res.drawable.ic_sf_res_goods
}

fun ShipKind.iconRes(): DrawableResource = when (this) {
    ShipKind.COLONY -> Res.drawable.ic_sf_ship_colony
    ShipKind.TRADE -> Res.drawable.ic_sf_ship_trade
}

fun UpgradeKind.iconRes(): DrawableResource = when (this) {
    UpgradeKind.BOOSTER -> Res.drawable.ic_sf_mod_booster
    UpgradeKind.CANNON -> Res.drawable.ic_sf_mod_cannon
    UpgradeKind.FREIGHT_POD -> Res.drawable.ic_sf_mod_freight
}

fun PlanetTokenKind.iconRes(): DrawableResource? = when (this) {
    PlanetTokenKind.PIRATE_BASE -> Res.drawable.ic_sf_pirate
    PlanetTokenKind.ICE_PLANET -> Res.drawable.ic_sf_ice
    else -> null
}

fun AlienCiv.iconRes(): DrawableResource = Res.drawable.ic_sf_station

object StarfarersIcons {
    val game: DrawableResource = Res.drawable.ic_game_starfarers
    val colony: DrawableResource = Res.drawable.ic_sf_colony
    val spaceport: DrawableResource = Res.drawable.ic_sf_spaceport
    val station: DrawableResource = Res.drawable.ic_sf_station
    val medal: DrawableResource = Res.drawable.ic_sf_medal
    val encounter: DrawableResource = Res.drawable.ic_sf_encounter
    val pirate: DrawableResource = Res.drawable.ic_sf_pirate
    val ice: DrawableResource = Res.drawable.ic_sf_ice
    val booster: DrawableResource = Res.drawable.ic_sf_mod_booster
    val cannon: DrawableResource = Res.drawable.ic_sf_mod_cannon
    val freight: DrawableResource = Res.drawable.ic_sf_mod_freight
}

/** Distinctive geometric emblem per seat so color is never the sole identifier. */
enum class SfSeatCrest { DIAMOND, CIRCLE, TRIANGLE, CROSS }

fun sfSeatCrest(seat: Int): SfSeatCrest =
    SfSeatCrest.entries[((seat % SfSeatCrest.entries.size) + SfSeatCrest.entries.size) % SfSeatCrest.entries.size]

fun sfSeatInk(color: Color): Color =
    if (color.luminance() > 0.55f) Color(0xFF151922) else Color.White

fun DrawScope.drawSfSeatCrest(
    seat: Int,
    center: Offset,
    radius: Float,
    color: Color,
) {
    if (radius <= 0.5f) return
    val stroke = Stroke(width = (radius * 0.36f).coerceAtLeast(1.1f), cap = StrokeCap.Round)
    when (sfSeatCrest(seat)) {
        SfSeatCrest.DIAMOND -> {
            val p = Path().apply {
                moveTo(center.x, center.y - radius)
                lineTo(center.x + radius * 0.85f, center.y)
                lineTo(center.x, center.y + radius)
                lineTo(center.x - radius * 0.85f, center.y)
                close()
            }
            drawPath(p, color = color)
        }
        SfSeatCrest.CIRCLE -> {
            drawCircle(color = color, radius = radius * 0.78f, center = center, style = stroke)
        }
        SfSeatCrest.TRIANGLE -> {
            val p = Path().apply {
                moveTo(center.x, center.y - radius)
                lineTo(center.x + radius * 0.9f, center.y + radius * 0.75f)
                lineTo(center.x - radius * 0.9f, center.y + radius * 0.75f)
                close()
            }
            drawPath(p, color = color)
        }
        SfSeatCrest.CROSS -> {
            val arm = radius * 0.82f
            val w = (radius * 0.40f).coerceAtLeast(1.3f)
            drawLine(color, Offset(center.x - arm, center.y), Offset(center.x + arm, center.y), w, StrokeCap.Round)
            drawLine(color, Offset(center.x, center.y - arm), Offset(center.x, center.y + arm), w, StrokeCap.Round)
        }
    }
}

@Composable
fun SfSeatBadge(
    seat: Int,
    seatColor: Color,
    outline: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
) {
    val ink = sfSeatInk(seatColor)
    Canvas(modifier = modifier.size(size)) {
        val r = this.size.minDimension * 0.46f
        drawCircle(color = seatColor, radius = r, center = center)
        drawCircle(color = outline, radius = r, center = center, style = Stroke((this.size.minDimension * 0.09f).coerceAtLeast(1f)))
        drawSfSeatCrest(seat = seat, center = center, radius = r * 0.54f, color = ink)
    }
}
