package org.prolibertate.games.ui.common

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pure layout maths for a row of cards held in a hand.
 *
 * Everything is in density-independent units as plain [Float]s so it can be
 * unit-tested without Compose. The aim is that no card is ever cut off by the
 * screen, whatever the screen shape:
 *
 *  - cards shrink with the available width *and* height (a short landscape
 *    window gets smaller cards, not clipped ones);
 *  - once cards no longer fit side by side they overlap, keeping at least
 *    [minStep] of each card visible (the corner index) so each stays tappable;
 *  - once the cards are down to [minCardWidth] and still do not fit, the row
 *    reports [HandLayout.scrolls] and the caller scrolls it. The padding at
 *    either end still keeps the first and last card, and the lifted card,
 *    fully inside the content;
 *  - room is reserved above the cards for a lifted (selected) card, and on all
 *    four sides for the select scale-up and the tilt of a fanned or squared-up
 *    hand, which overhang the layout box without taking part in layout.
 */
const val HAND_MIN_CARD_WIDTH = 32f
const val HAND_MIN_STEP = 24f
const val HAND_DEFAULT_GAP = 4f

/** Scale a selected card is drawn at (see PlayingCardView). */
const val HAND_SELECT_SCALE = 1.04f

data class HandLayout(
    val count: Int,
    val cardWidth: Float,
    val cardHeight: Float,
    /** Distance between the left edges of neighbouring cards (the visible slice per card). */
    val step: Float,
    /** Headroom above the cards reserved for a lifted card (the lift itself, not the overhang). */
    val liftClearance: Float,
    /** Visual overhang of a scaled or tilted card beyond its layout box, horizontally. */
    val overhangX: Float,
    /** Visual overhang of a scaled or tilted card beyond its layout box, vertically. */
    val overhangY: Float,
    val startPad: Float,
    val endPad: Float,
    val topPad: Float,
    val bottomPad: Float,
    /** Total width including start and end padding. Exceeds the available width only when [scrolls]. */
    val contentWidth: Float,
    /** Total height including lift clearance and overhang. */
    val contentHeight: Float,
    /** True if even the minimum step cannot fit every card: the caller must scroll horizontally. */
    val scrolls: Boolean,
) {
    /** Left edge of card [index]'s layout box, in content coordinates. */
    fun cardLeft(index: Int): Float = startPad + index * step

    /** Top edge of a card's layout box, in content coordinates. */
    fun cardTop(lifted: Boolean): Float = if (lifted) topPad - liftClearance else topPad

    /** Leftmost visual pixel of card [index], including scale and tilt overhang. */
    fun visualLeft(index: Int): Float = cardLeft(index) - overhangX

    /** Rightmost visual pixel of card [index], including scale and tilt overhang. */
    fun visualRight(index: Int): Float = cardLeft(index) + cardWidth + overhangX

    /** Topmost visual pixel of a card, including overhang. */
    fun visualTop(lifted: Boolean): Float = cardTop(lifted) - overhangY

    /** Bottom-most visual pixel of a card, including overhang. */
    fun visualBottom(lifted: Boolean): Float = cardTop(lifted) + cardHeight + overhangY
}

/** Tilt in degrees of card [index] of [count] when fanned out to at most +/- [maxDegrees]. */
fun fanAngle(index: Int, count: Int, maxDegrees: Float): Float {
    if (count <= 1) return 0f
    val t = index / (count - 1).toFloat() * 2f - 1f
    return t * maxDegrees
}

/**
 * Lay out [count] cards.
 *
 * @param availableWidth width the hand may occupy; use [Float.POSITIVE_INFINITY] if unbounded.
 * @param availableHeight height the hand may occupy, including lift headroom.
 * @param preferredCardWidth the width the card would like to be on a roomy screen.
 * @param aspect card width / height.
 * @param minCardWidth smallest card width width-pressure will shrink to before scrolling.
 *   (Height pressure may shrink below this: a card that fits is better than one that is clipped.)
 * @param minStep least visible slice of a card when overlapped.
 * @param liftFraction how far a selected card rises, as a fraction of card height.
 * @param tiltDegrees largest absolute rotation of any card (random tilt or fan edge).
 * @param sidePadding extra safe padding at each end (e.g. for rounded corners).
 * @param gap spacing between cards while they do not overlap.
 */
fun computeHandLayout(
    availableWidth: Float,
    availableHeight: Float,
    count: Int,
    preferredCardWidth: Float,
    aspect: Float = CARD_ASPECT,
    minCardWidth: Float = HAND_MIN_CARD_WIDTH,
    minStep: Float = HAND_MIN_STEP,
    liftFraction: Float = 0f,
    tiltDegrees: Float = 0f,
    selectScale: Float = HAND_SELECT_SCALE,
    sidePadding: Float = 0f,
    gap: Float = HAND_DEFAULT_GAP,
): HandLayout {
    val n = max(count, 1)
    val asp = if (aspect > 0f) aspect else CARD_ASPECT
    val lift = max(liftFraction, 0f)
    val side = max(sidePadding, 0f)

    // Overhang of a scaled, tilted card beyond its layout box, as a fraction of its own
    // width (x) or height (y).
    val rad = (kotlin.math.abs(tiltDegrees) * PI / 180.0).toFloat()
    val s = sin(rad)
    val c = cos(rad)
    val kx = max(((selectScale * (c + s / asp)) - 1f) / 2f, 0f)
    val ky = max(((selectScale * (c + s * asp)) - 1f) / 2f, 0f)

    // Height pressure: card height * (1 + lift + 2 ky) must fit.
    val heightCap = if (availableHeight.isFinite()) {
        max(availableHeight, 0f) / (1f + lift + 2f * ky) * asp
    } else {
        Float.POSITIVE_INFINITY
    }
    val w0 = max(min(preferredCardWidth, heightCap), 1f)
    val minW = min(minCardWidth, w0)
    val stepMin = min(minStep, minW + gap)

    val boundedWidth = availableWidth.isFinite()
    val room = if (boundedWidth) availableWidth - 2f * side else Float.POSITIVE_INFINITY
    val widthFactor = 1f + 2f * kx

    val w: Float
    val step: Float
    if (n == 1) {
        val cap = if (boundedWidth) max(room, 1f) / widthFactor else Float.POSITIVE_INFINITY
        w = max(min(w0, cap), 1f)
        step = w + gap
    } else if (!boundedWidth) {
        w = w0
        step = w0 + gap
    } else {
        val needStep = (room - w0 * widthFactor) / (n - 1)
        if (needStep >= stepMin) {
            w = w0
            step = min(w0 + gap, needStep)
        } else {
            val w1 = (room - (n - 1) * stepMin) / widthFactor
            w = max(w1, minW)
            step = stepMin
        }
    }

    val h = w / asp
    val overX = kx * w
    val overY = ky * h
    val liftClear = lift * h
    val startPad = side + overX
    val topPad = liftClear + overY
    val contentWidth = startPad * 2f + w + (n - 1) * step
    val contentHeight = topPad + h + overY
    val scrolls = boundedWidth && contentWidth > availableWidth + 0.01f

    return HandLayout(
        count = count,
        cardWidth = w,
        cardHeight = h,
        step = step,
        liftClearance = liftClear,
        overhangX = overX,
        overhangY = overY,
        startPad = startPad,
        endPad = startPad,
        topPad = topPad,
        bottomPad = overY,
        contentWidth = contentWidth,
        contentHeight = contentHeight,
        scrolls = scrolls,
    )
}
