package org.prolibertate.games.ui.game

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.coronation.CoronationCard
import org.prolibertate.games.game.coronation.CoronationRank
import org.prolibertate.games.game.coronation.CoronationSuit
import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.resources.Res
import org.prolibertate.games.resources.ic_card_jack_two_eye
import org.prolibertate.games.resources.ic_card_joker
import org.prolibertate.games.resources.ic_card_king
import org.prolibertate.games.resources.ic_card_queen
import org.prolibertate.games.resources.ic_suit_club
import org.prolibertate.games.resources.ic_suit_diamond
import org.prolibertate.games.resources.ic_suit_heart
import org.prolibertate.games.resources.ic_suit_spade
import org.prolibertate.games.resources.ic_suit_star
import org.prolibertate.games.ui.common.CARD_ASPECT
import org.prolibertate.games.ui.common.CARD_RESTING_ELEVATION
import org.prolibertate.games.ui.common.rankPipPositions
import org.prolibertate.games.ui.theme.LocalHighlightColor
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.tightPlatformTextStyle

/** The ink each suit is printed in on the Coronation deck. */
fun CoronationSuit.ink(): Color = when (this) {
    CoronationSuit.SPADES -> Color(0xFF1C1B1F)
    CoronationSuit.HEARTS -> Color(0xFFC62828)
    CoronationSuit.DIAMONDS -> Color(0xFF2B5EA8)
    CoronationSuit.CLUBS -> Color(0xFF3E7D44)
    CoronationSuit.STARS -> Color(0xFF966F0C)
}

fun CoronationSuit.iconRes(): DrawableResource = when (this) {
    CoronationSuit.SPADES -> Res.drawable.ic_suit_spade
    CoronationSuit.HEARTS -> Res.drawable.ic_suit_heart
    CoronationSuit.DIAMONDS -> Res.drawable.ic_suit_diamond
    CoronationSuit.CLUBS -> Res.drawable.ic_suit_club
    CoronationSuit.STARS -> Res.drawable.ic_suit_star
}

private val JokerPurple = Color(0xFF3B1A6B)
private val JokerPurpleDeep = Color(0xFF1B0C3A)

/**
 * A Coronation card: ivory with a suit-coloured flourish at each corner, or for
 * a joker a royal purple and gold face. A wild card — a joker, or the rank that
 * is wild this round — gets a gold border and a WILD caption.
 *
 * Below 36 dp wide the card collapses to rank and suit, which is what the
 * melds laid on the table use.
 */
@Composable
fun CoronationCardView(
    card: CoronationCard,
    modifier: Modifier = Modifier,
    width: Dp = 64.dp,
    isWild: Boolean = card.isJoker,
    selected: Boolean = false,
    enabled: Boolean = true,
    /** A short mark on the left edge, clear of the corner index and the WILD caption, such as the one that flags a go-out card. */
    badge: String? = null,
    elevation: Dp = CARD_RESTING_ELEVATION,
    onClick: (() -> Unit)? = null,
) {
    val cornerShape = RoundedCornerShape(width * 0.12f)
    val effectiveElevation by animateDpAsState(
        targetValue = if (selected) maxOf(elevation, 4.dp) else elevation,
        animationSpec = tween(durationMillis = 140),
        label = "coronationElevation",
    )
    val selectScale by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "coronationSelectScale",
    )
    val highlight = LocalHighlightColor.current
    val borderColor = when {
        selected -> highlight
        isWild -> WallaceGold
        else -> Color(0x38000000)
    }
    val borderWidth = when {
        selected -> 2.5.dp
        isWild -> 1.6.dp
        else -> 1.dp
    }

    Box(
        modifier = modifier
            .width(width)
            .aspectRatio(CARD_ASPECT)
            .graphicsLayer {
                scaleX = selectScale
                scaleY = selectScale
            }
            .shadow(effectiveElevation, cornerShape)
            .clip(cornerShape)
            .background(
                if (card.isJoker) {
                    Brush.verticalGradient(listOf(JokerPurple, JokerPurpleDeep))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFFFFFDF9), Color(0xFFF5EFE2)))
                },
            )
            .border(borderWidth, borderColor, cornerShape)
            .then(if (onClick != null && enabled) Modifier.clickable { onClick() } else Modifier),
    ) {
        when {
            card.isJoker -> JokerFace(width = width, wild = isWild)
            width < COMPACT_WIDTH -> CompactFace(card, width)
            else -> SuitedFace(card, width, isWild)
        }

        if (badge != null && width >= COMPACT_WIDTH) {
            Text(
                text = badge,
                color = Color(0xFF1C1B1F),
                style = TextStyle(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (width.value * 0.15f).sp,
                    lineHeight = (width.value * 0.17f).sp,
                    platformStyle = tightPlatformTextStyle(),
                ),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(WallaceGold)
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            )
        }

        if (!enabled) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0x521C1B1F)))
        }
    }
}

private val COMPACT_WIDTH = 36.dp

@Composable
private fun CompactFace(card: CoronationCard, width: Dp) {
    val suit = card.suit ?: return
    val ink = suit.ink()
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = card.rank.short,
            color = ink,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = (width.value * 0.34f).sp,
                lineHeight = (width.value * 0.34f).sp,
                platformStyle = tightPlatformTextStyle(),
            ),
            maxLines = 1,
        )
        Icon(
            painter = painterResource(suit.iconRes()),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(width * 0.34f),
        )
    }
}

@Composable
private fun SuitedFace(card: CoronationCard, width: Dp, isWild: Boolean) {
    val suit = card.suit ?: return
    val ink = suit.ink()
    val cornerPad = maxOf(2.dp, width * 0.055f)
    val indexFont = (width.value * 0.23f).sp
    val cornerSuitSize = width * 0.18f
    val suitPainter = painterResource(suit.iconRes())
    val showCaption = isWild && width >= 40.dp
    val wildLabel = stringResource(Str.cardsa_crazy_wild)

    Box(modifier = Modifier.fillMaxSize()) {
        Flourishes(ink = ink, width = width)

        CornerIndex(
            card = card,
            ink = ink,
            font = indexFont,
            suitSize = cornerSuitSize,
            modifier = Modifier.align(Alignment.TopStart).padding(start = cornerPad, top = cornerPad),
        )
        if (width >= 44.dp && !showCaption) {
            CornerIndex(
                card = card,
                ink = ink,
                font = indexFont,
                suitSize = cornerSuitSize,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = cornerPad, bottom = cornerPad)
                    .rotate(180f),
            )
        }

        when (card.rank) {
            CoronationRank.JACK, CoronationRank.QUEEN, CoronationRank.KING -> {
                val art = when (card.rank) {
                    CoronationRank.JACK -> Res.drawable.ic_card_jack_two_eye
                    CoronationRank.QUEEN -> Res.drawable.ic_card_queen
                    else -> Res.drawable.ic_card_king
                }
                val frameShape = RoundedCornerShape(width * 0.06f)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = width * 0.58f, height = width * 0.72f)
                        .clip(frameShape)
                        .background(ink.copy(alpha = 0.07f))
                        .border(0.8.dp, WallaceGold.copy(alpha = 0.65f), frameShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(art),
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(width * 0.50f),
                    )
                }
            }

            else -> {
                val pips = rankPipPositions(Rank.entries.first { it.order == card.rank.value })
                if (width >= 54.dp && !showCaption && pips.isNotEmpty()) {
                    PipField(painter = suitPainter, ink = ink, pips = pips, width = width)
                } else {
                    Icon(
                        painter = suitPainter,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.align(Alignment.Center).size(width * 0.34f),
                    )
                }
            }
        }

        if (showCaption) WildPill(
            text = wildLabel,
            ink = ink,
            bg = ink.copy(alpha = 0.14f),
            width = width,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun CornerIndex(
    card: CoronationCard,
    ink: Color,
    font: androidx.compose.ui.unit.TextUnit,
    suitSize: Dp,
    modifier: Modifier,
) {
    val suit = card.suit ?: return
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Text(
            text = card.rank.short,
            color = ink,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = font,
                lineHeight = font,
                platformStyle = tightPlatformTextStyle(),
            ),
            maxLines = 1,
        )
        Icon(
            painter = painterResource(suit.iconRes()),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(suitSize),
        )
    }
}

/** The suit icon repeated in the classic pip layout, with the lower half upside down. */
@Composable
private fun PipField(
    painter: Painter,
    ink: Color,
    pips: List<org.prolibertate.games.ui.common.CardPip>,
    width: Dp,
) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = width * 0.21f, vertical = width * 0.16f),
    ) {
        val pipSize = (size.minDimension * 0.30f).coerceAtLeast(5f)
        pips.forEach { pip ->
            val centre = Offset(size.width * pip.x, size.height * pip.y)
            translate(left = centre.x - pipSize / 2f, top = centre.y - pipSize / 2f) {
                rotate(degrees = if (pip.inverted) 180f else 0f, pivot = Offset(pipSize / 2f, pipSize / 2f)) {
                    with(painter) {
                        draw(size = Size(pipSize, pipSize), colorFilter = ColorFilter.tint(ink))
                    }
                }
            }
        }
    }
}

/** A thin inner frame with a curl in each corner, in the suit's own ink. */
@Composable
private fun Flourishes(ink: Color, width: Dp) {
    if (width < 40.dp) return
    Canvas(modifier = Modifier.fillMaxSize()) {
        val inset = size.width * 0.045f
        val radius = size.width * 0.09f
        val stroke = Stroke(width = (size.width * 0.012f).coerceAtLeast(0.8f))
        val colour = ink.copy(alpha = 0.28f)
        drawRoundRect(
            color = colour,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            cornerRadius = CornerRadius(radius, radius),
            style = stroke,
        )
        // A small curl just inside each corner of the frame.
        val curl = radius * 0.9f
        val left = inset * 2.2f
        val top = inset * 2.2f
        val right = size.width - left - curl * 2
        val bottom = size.height - top - curl * 2
        drawArc(colour, 180f, 90f, false, Offset(left, top), Size(curl * 2, curl * 2), style = stroke)
        drawArc(colour, 270f, 90f, false, Offset(right, top), Size(curl * 2, curl * 2), style = stroke)
        drawArc(colour, 90f, 90f, false, Offset(left, bottom), Size(curl * 2, curl * 2), style = stroke)
        drawArc(colour, 0f, 90f, false, Offset(right, bottom), Size(curl * 2, curl * 2), style = stroke)
    }
}

@Composable
private fun JokerFace(width: Dp, wild: Boolean) {
    val cornerPad = maxOf(2.dp, width * 0.06f)
    val font = (width.value * 0.22f).sp
    val wildLabel = stringResource(Str.cardsa_crazy_wild)
    Box(modifier = Modifier.fillMaxSize()) {
        if (width >= 30.dp) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val inset = size.width * 0.06f
                drawRoundRect(
                    color = WallaceGold.copy(alpha = 0.55f),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(size.width * 0.08f, size.width * 0.08f),
                    style = Stroke(width = (size.width * 0.014f).coerceAtLeast(0.8f)),
                )
            }
        }
        Text(
            text = CoronationRank.JOKER.short,
            color = WallaceGold,
            style = TextStyle(
                fontWeight = FontWeight.ExtraBold,
                fontSize = font,
                lineHeight = font,
                platformStyle = tightPlatformTextStyle(),
            ),
            modifier = Modifier.align(Alignment.TopStart).padding(start = cornerPad, top = cornerPad),
        )
        Image(
            painter = painterResource(Res.drawable.ic_card_joker),
            contentDescription = null,
            modifier = Modifier.align(Alignment.Center).size(width * 0.70f),
        )
        if (wild && width >= 40.dp) {
            WildPill(
                text = wildLabel,
                ink = Color(0xFFFFF8E1),
                bg = Color(0x66000000),
                width = width,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun WildPill(text: String, ink: Color, bg: Color, width: Dp, modifier: Modifier = Modifier) {
    // Long words (COMODÍN, CORINGA) are set a little smaller so they never clip.
    val scale = if (text.length > 5) 0.12f else 0.145f
    Box(
        modifier = modifier
            .padding(horizontal = 2.dp, vertical = maxOf(2.dp, width * 0.045f))
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 3.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = ink,
            style = TextStyle(
                fontWeight = FontWeight.Bold,
                fontSize = (width.value * scale).sp,
                lineHeight = (width.value * (scale + 0.015f)).sp,
                platformStyle = tightPlatformTextStyle(),
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}
