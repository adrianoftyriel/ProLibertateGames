package org.prolibertate.games.ui.common

import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import org.jetbrains.compose.resources.painterResource
import org.prolibertate.games.ui.tightPlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.ui.theme.AppSett
import org.prolibertate.games.ui.theme.CardBlack
import org.prolibertate.games.ui.theme.CardRed
import org.prolibertate.games.ui.theme.WallaceGold
import org.prolibertate.games.ui.theme.drawTartan
import org.prolibertate.games.ui.theme.LocalHighlightColor

fun Suit.iconRes(): DrawableResource = when (this) {
    Suit.CLUBS -> Res.drawable.ic_suit_club
    Suit.DIAMONDS -> Res.drawable.ic_suit_diamond
    Suit.HEARTS -> Res.drawable.ic_suit_heart
    Suit.SPADES -> Res.drawable.ic_suit_spade
}

/** True for the one-eyed Jacks (J♠ and J♥), distinct in Sequence and court art. */
fun isOneEyedJack(card: Card): Boolean =
    card.rank == Rank.JACK && (card.suit == Suit.SPADES || card.suit == Suit.HEARTS)

data class CardPip(val x: Float, val y: Float, val inverted: Boolean = false)

/** Symmetrical classic pip coordinates in normalized `[0, 1] × [0, 1]` card-interior space. */
fun rankPipPositions(rank: Rank): List<CardPip> {
    val l = 0.24f
    val m = 0.50f
    val r = 0.76f
    val yTop = 0.14f
    val yMidTop = 0.38f
    val yMid = 0.50f
    val yMidBot = 0.62f
    val yBot = 0.86f
    return when (rank) {
        Rank.TWO -> listOf(
            CardPip(m, yTop),
            CardPip(m, yBot, inverted = true),
        )
        Rank.THREE -> listOf(
            CardPip(m, yTop),
            CardPip(m, yMid),
            CardPip(m, yBot, inverted = true),
        )
        Rank.FOUR -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        Rank.FIVE -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(m, yMid),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        Rank.SIX -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(l, yMid), CardPip(r, yMid),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        Rank.SEVEN -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(m, 0.30f),
            CardPip(l, yMid), CardPip(r, yMid),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        Rank.EIGHT -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(m, 0.30f),
            CardPip(l, yMid), CardPip(r, yMid),
            CardPip(m, 0.70f, inverted = true),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        Rank.NINE -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(l, yMidTop), CardPip(r, yMidTop),
            CardPip(m, yMid),
            CardPip(l, yMidBot, inverted = true), CardPip(r, yMidBot, inverted = true),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        Rank.TEN -> listOf(
            CardPip(l, yTop), CardPip(r, yTop),
            CardPip(m, 0.25f),
            CardPip(l, yMidTop), CardPip(r, yMidTop),
            CardPip(l, yMidBot, inverted = true), CardPip(r, yMidBot, inverted = true),
            CardPip(m, 0.75f, inverted = true),
            CardPip(l, yBot, inverted = true), CardPip(r, yBot, inverted = true),
        )
        else -> emptyList()
    }
}

/**
 * A playing card.
 *
 * Sized by width with a fixed 5:7 aspect ratio so the same composable works
 * from a phone in portrait up to a tablet in landscape — callers pass a width
 * derived from the space they actually have rather than a hard-coded dp.
 */
@Composable
fun PlayingCardView(
    card: Card,
    modifier: Modifier = Modifier,
    width: Dp = 64.dp,
    selected: Boolean = false,
    enabled: Boolean = true,
    /**
     * How far off the surface the card is sitting. The default is the thickness
     * of a card lying on a table, which is what separates a card *on* the felt
     * from a card painted onto it; a card in flight is raised further by
     * whatever is animating it.
     */
    elevation: Dp = CARD_RESTING_ELEVATION,
    /**
     * Short note printed on the face, for when the rank and suit alone do not
     * say what the card does — a Sequence jack being the obvious case, since
     * one-eyed and two-eyed jacks are only distinguishable by their artwork.
     */
    caption: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val cornerShape = RoundedCornerShape(width * 0.12f)
    val effectiveElevation by animateDpAsState(
        targetValue = if (selected) maxOf(elevation, 4.dp) else elevation,
        animationSpec = tween(durationMillis = 140),
        label = "cardElevation",
    )
    val selectScale by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "cardSelectScale",
    )
    val isSpecial = card.rank == Rank.WIZARD || card.rank == Rank.JESTER
    val borderWidth = if (selected) 2.5.dp else if (isSpecial) 1.2.dp else 1.dp
    val highlight = LocalHighlightColor.current
    val borderColor = when {
        selected -> highlight
        isSpecial -> WallaceGold.copy(alpha = 0.85f)
        else -> Color(0x38000000)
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
            .then(
                when (card.rank) {
                    Rank.WIZARD -> Modifier.background(
                        Brush.verticalGradient(listOf(Color(0xFF1A237E), Color(0xFF283593)))
                    )
                    Rank.JESTER -> Modifier.background(
                        Brush.verticalGradient(listOf(Color(0xFF512DA8), Color(0xFF00695C)))
                    )
                    else -> Modifier.background(
                        Brush.verticalGradient(listOf(Color(0xFFFFFDF9), Color(0xFFF5EFE2)))
                    )
                }
            )
            .border(borderWidth, borderColor, cornerShape)
            .then(if (onClick != null && enabled) Modifier.clickable { onClick() } else Modifier),
    ) {
        when {
            isSpecial -> SpecialCardFace(card = card, width = width, caption = caption)
            width < 34.dp -> CompactCardFace(card = card, width = width)
            else -> StandardCardFace(card = card, width = width, caption = caption)
        }

        if (!enabled) {
            // Opaque-backed dim veil avoids translucent bleed-through in overlapping pyramids.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x521C1B1F)),
            )
        }
    }
}

@Composable
private fun CompactCardFace(card: Card, width: Dp) {
    val ink = if (card.suit.isRed) CardRed else CardBlack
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
            painter = painterResource(card.suit.iconRes()),
            contentDescription = null,
            tint = ink,
            modifier = Modifier.size(width * 0.34f),
        )
    }
}

@Composable
private fun SpecialCardFace(card: Card, width: Dp, caption: String?) {
    val isWizard = card.rank == Rank.WIZARD
    val indexChar = if (isWizard) "W" else "J"
    val artRes = if (isWizard) Res.drawable.ic_card_wizard else Res.drawable.ic_card_jester
    val cornerPad = maxOf(2.dp, width * 0.06f)
    val indexFontSize = (width.value * 0.24f).sp

    Box(modifier = Modifier.fillMaxSize()) {
        Text(
            text = indexChar,
            color = WallaceGold,
            style = TextStyle(
                fontWeight = FontWeight.ExtraBold,
                fontSize = indexFontSize,
                lineHeight = indexFontSize,
                platformStyle = tightPlatformTextStyle(),
            ),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = cornerPad, top = cornerPad),
        )

        if (width >= 44.dp && caption == null) {
            Text(
                text = indexChar,
                color = WallaceGold,
                style = TextStyle(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = indexFontSize,
                    lineHeight = indexFontSize,
                    platformStyle = tightPlatformTextStyle(),
                ),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = cornerPad, bottom = cornerPad)
                    .rotate(180f),
            )
        }

        Image(
            painter = painterResource(artRes),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.Center)
                .size(width * 0.56f),
        )

        if (caption != null) {
            CaptionPill(
                text = caption,
                ink = Color(0xFFFFF8E1),
                bg = Color(0x55000000),
                width = width,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun StandardCardFace(card: Card, width: Dp, caption: String?) {
    val ink = if (card.suit.isRed) CardRed else CardBlack
    val cornerPad = maxOf(2.dp, width * 0.055f)
    val indexFont = (width.value * 0.23f).sp
    val cornerSuitSize = width * 0.18f

    Box(modifier = Modifier.fillMaxSize()) {
        // Top-left corner index: compact enough to stay legible in 1/3 overlapped stacks & fans.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = cornerPad, top = cornerPad),
        ) {
            Text(
                text = card.rank.short,
                color = ink,
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = indexFont,
                    lineHeight = indexFont,
                    platformStyle = tightPlatformTextStyle(),
                ),
                maxLines = 1,
            )
            Icon(
                painter = painterResource(card.suit.iconRes()),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(cornerSuitSize),
            )
        }

        // Inverted bottom-right index.
        if (width >= 44.dp && caption == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = cornerPad, bottom = cornerPad)
                    .rotate(180f),
            ) {
                Text(
                    text = card.rank.short,
                    color = ink,
                    style = TextStyle(
                        fontWeight = FontWeight.Bold,
                        fontSize = indexFont,
                        lineHeight = indexFont,
                        platformStyle = tightPlatformTextStyle(),
                    ),
                    maxLines = 1,
                )
                Icon(
                    painter = painterResource(card.suit.iconRes()),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(cornerSuitSize),
                )
            }
        }

        // Center art / pip field.
        when (card.rank) {
            Rank.ACE -> {
                if (card.suit == Suit.SPADES) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(width * 0.58f)
                            .border(
                                width = 0.8.dp,
                                color = WallaceGold.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(width * 0.14f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_card_ace_spades),
                            contentDescription = null,
                            tint = ink,
                            modifier = Modifier.size(width * 0.50f),
                        )
                    }
                } else {
                    Icon(
                        painter = painterResource(card.suit.iconRes()),
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(width * 0.42f),
                    )
                }
            }

            Rank.JACK, Rank.QUEEN, Rank.KING -> {
                val courtRes = when (card.rank) {
                    Rank.JACK -> if (isOneEyedJack(card)) {
                        Res.drawable.ic_card_jack_one_eye
                    } else {
                        Res.drawable.ic_card_jack_two_eye
                    }
                    Rank.QUEEN -> Res.drawable.ic_card_queen
                    Rank.KING -> Res.drawable.ic_card_king
                    else -> Res.drawable.ic_card_king
                }
                val isBlackMaria = card.rank == Rank.QUEEN && card.suit == Suit.SPADES
                val frameColor = if (isBlackMaria) Color(0xFFB8860B) else WallaceGold.copy(alpha = 0.65f)
                val frameShape = RoundedCornerShape(width * 0.06f)
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(width = width * 0.58f, height = width * 0.72f)
                        .clip(frameShape)
                        .background(ink.copy(alpha = if (isBlackMaria) 0.10f else 0.06f))
                        .border(if (isBlackMaria) 1.2.dp else 0.8.dp, frameColor, frameShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(courtRes),
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(width * 0.50f),
                    )
                }
            }

            else -> {
                val pips = rankPipPositions(card.rank)
                if (width >= 54.dp && caption == null && pips.isNotEmpty()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = width * 0.21f, vertical = width * 0.16f),
                    ) {
                        val pipRadius = (size.minDimension * 0.135f).coerceAtLeast(2.2f)
                        pips.forEach { pip ->
                            drawSuitPip(
                                suit = card.suit,
                                center = Offset(size.width * pip.x, size.height * pip.y),
                                radius = pipRadius,
                                color = ink,
                                inverted = pip.inverted,
                            )
                        }
                    }
                } else {
                    Icon(
                        painter = painterResource(card.suit.iconRes()),
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(width * 0.34f),
                    )
                }
            }
        }

        if (caption != null) {
            CaptionPill(
                text = caption,
                ink = ink,
                bg = ink.copy(alpha = 0.12f),
                width = width,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun CaptionPill(
    text: String,
    ink: Color,
    bg: Color,
    width: Dp,
    modifier: Modifier = Modifier,
) {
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
                fontSize = (width.value * 0.145f).sp,
                lineHeight = (width.value * 0.16f).sp,
                platformStyle = tightPlatformTextStyle(),
            ),
            maxLines = 1,
        )
    }
}

private fun DrawScope.drawSuitPip(
    suit: Suit,
    center: Offset,
    radius: Float,
    color: Color,
    inverted: Boolean,
) {
    val angle = if (inverted) 180f else 0f
    rotate(degrees = angle, pivot = center) {
        val cx = center.x
        val cy = center.y
        val path = Path()
        when (suit) {
            Suit.DIAMONDS -> {
                path.moveTo(cx, cy - radius * 1.1f)
                path.lineTo(cx + radius * 0.85f, cy)
                path.lineTo(cx, cy + radius * 1.1f)
                path.lineTo(cx - radius * 0.85f, cy)
                path.close()
                drawPath(path, color)
            }
            Suit.HEARTS -> {
                path.moveTo(cx, cy + radius * 1.0f)
                path.cubicTo(
                    cx - radius * 1.2f, cy + radius * 0.25f,
                    cx - radius * 1.1f, cy - radius * 0.9f,
                    cx, cy - radius * 0.35f,
                )
                path.cubicTo(
                    cx + radius * 1.1f, cy - radius * 0.9f,
                    cx + radius * 1.2f, cy + radius * 0.25f,
                    cx, cy + radius * 1.0f,
                )
                path.close()
                drawPath(path, color)
            }
            Suit.SPADES -> {
                path.moveTo(cx, cy - radius * 1.05f)
                path.cubicTo(
                    cx - radius * 1.15f, cy - radius * 0.2f,
                    cx - radius * 1.05f, cy + radius * 0.7f,
                    cx - radius * 0.15f, cy + radius * 0.45f,
                )
                path.lineTo(cx - radius * 0.32f, cy + radius * 1.0f)
                path.lineTo(cx + radius * 0.32f, cy + radius * 1.0f)
                path.lineTo(cx + radius * 0.15f, cy + radius * 0.45f)
                path.cubicTo(
                    cx + radius * 1.05f, cy + radius * 0.7f,
                    cx + radius * 1.15f, cy - radius * 0.2f,
                    cx, cy - radius * 1.05f,
                )
                path.close()
                drawPath(path, color)
            }
            Suit.CLUBS -> {
                val lobeR = radius * 0.48f
                drawCircle(color, lobeR, Offset(cx, cy - radius * 0.45f))
                drawCircle(color, lobeR, Offset(cx - radius * 0.50f, cy + radius * 0.18f))
                drawCircle(color, lobeR, Offset(cx + radius * 0.50f, cy + radius * 0.18f))
                path.moveTo(cx - radius * 0.16f, cy + radius * 0.20f)
                path.lineTo(cx + radius * 0.16f, cy + radius * 0.20f)
                path.lineTo(cx + radius * 0.32f, cy + radius * 0.95f)
                path.lineTo(cx - radius * 0.32f, cy + radius * 0.95f)
                path.close()
                drawPath(path, color)
            }
        }
    }
}

/** The back of a card, woven in the house Wallace tartan with ivory and gold framing. */
@Composable
fun CardBackView(
    modifier: Modifier = Modifier,
    width: Dp = 64.dp,
    elevation: Dp = CARD_RESTING_ELEVATION,
) {
    val outerShape = RoundedCornerShape(width * 0.12f)
    val innerShape = RoundedCornerShape(width * 0.07f)
    val borderPad = maxOf(1.5.dp, width * 0.06f)

    Box(
        modifier = modifier
            .width(width)
            .aspectRatio(CARD_ASPECT)
            .shadow(elevation, outerShape)
            .clip(outerShape)
            .background(Color(0xFFFBF8F1))
            .border(1.dp, Color(0x38000000), outerShape)
            .padding(borderPad),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(innerShape)
                .then(
                    if (width >= 24.dp) {
                        Modifier.border(0.8.dp, WallaceGold.copy(alpha = 0.85f), innerShape)
                    } else {
                        Modifier
                    }
                ),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val settThreads = AppSett.sumOf { it.threads }.coerceAtLeast(1)
                val threadPx = (size.minDimension / (settThreads * 1.2f)).coerceAtLeast(0.5f)
                drawTartan(
                    sett = AppSett,
                    threadSize = threadPx,
                    rotationDegrees = 45f,
                    twillGrain = width >= 28.dp,
                )

                if (width >= 36.dp) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.minDimension * 0.20f
                    val diamond = Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r * 0.78f, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r * 0.78f, cy)
                        close()
                    }
                    drawPath(diamond, Color(0xCC121212))
                    drawPath(
                        path = diamond,
                        color = WallaceGold,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = (size.minDimension * 0.03f).coerceAtLeast(1.2f)),
                    )
                }
            }
        }
    }
}

const val CARD_ASPECT = 5f / 7f

/**
 * A card lying on a surface. Small enough to read as the thickness of a piece
 * of card rather than as a floating tile — the miniature card backs used as
 * hand counters are twelve dp wide, and anything heavier turns those into
 * smudges.
 */
val CARD_RESTING_ELEVATION: Dp = 1.5.dp
