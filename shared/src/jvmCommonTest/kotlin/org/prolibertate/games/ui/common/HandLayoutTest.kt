package org.prolibertate.games.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandLayoutTest {

    private data class Screen(val name: String, val w: Float, val h: Float)

    private val screens = listOf(
        Screen("narrow portrait", 320f, 640f),
        Screen("tall phone", 360f, 800f),
        Screen("landscape phone", 800f, 360f),
        Screen("square", 600f, 600f),
        Screen("tablet", 1024f, 768f),
        Screen("desktop", 1920f, 1080f),
        Screen("tiny", 200f, 150f),
    )

    private val eps = 0.01f

    /** The hand region is a slice of the screen: less than all of it, with the app bar and table above. */
    private fun layout(screen: Screen, count: Int, preferred: Float = 64f, lift: Float = 0.08f, tilt: Float = 1.6f) =
        computeHandLayout(
            availableWidth = screen.w - 24f,
            availableHeight = (screen.h - 72f) * 0.4f,
            count = count,
            preferredCardWidth = preferred,
            liftFraction = lift,
            tiltDegrees = tilt,
        )

    @Test
    fun `every screen and hand size stays inside the available box`() {
        for (screen in screens) for (n in 1..20) {
            val availW = screen.w - 24f
            val availH = (screen.h - 72f) * 0.4f
            val l = layout(screen, n)
            val tag = "${screen.name} n=$n"
            assertTrue("$tag step>0", l.step > 0f)
            assertTrue("$tag height ${l.contentHeight} <= $availH", l.contentHeight <= availH + eps)
            if (!l.scrolls) assertTrue("$tag width ${l.contentWidth} <= $availW", l.contentWidth <= availW + eps)
            else assertTrue("$tag scrolls only when cards are at minimum", l.cardWidth <= HAND_MIN_CARD_WIDTH + eps || l.cardWidth <= 1f)
            if (l.cardWidth < HAND_MIN_CARD_WIDTH - eps) {
                // Only allowed when the window itself is too small for a minimum card.
                assertTrue("$tag small card only in tiny window", screen.name == "tiny")
            }
            // First, last and lifted cards, with their scale and tilt overhang, are inside the content.
            assertTrue("$tag first left", l.visualLeft(0) >= -eps)
            assertTrue("$tag last right", l.visualRight(n - 1) <= l.contentWidth + eps)
            assertTrue("$tag lifted top", l.visualTop(true) >= -eps)
            assertTrue("$tag resting bottom", l.visualBottom(false) <= l.contentHeight + eps)
            assertTrue("$tag lifted bottom", l.visualBottom(true) <= l.contentHeight + eps)
            // Cards never leave a gap bigger than a card.
            assertTrue("$tag overlap sane", l.step <= l.cardWidth + 4f + eps)
        }
    }

    @Test
    fun `scrolling is the last resort and reported with minimum step`() {
        val l = layout(Screen("narrow", 320f, 640f), 20)
        assertTrue(l.scrolls)
        assertEquals(HAND_MIN_STEP, l.step, eps)
        assertTrue(l.contentWidth > 296f)
        assertTrue(l.visualRight(19) <= l.contentWidth + eps)
        // A few cards on a wide screen never scroll.
        assertTrue(!layout(Screen("desktop", 1920f, 1080f), 20).scrolls)
        assertTrue(!layout(Screen("tablet", 1024f, 768f), 20).scrolls)
    }

    @Test
    fun `cards shrink monotonically as the hand grows`() {
        for (screen in screens) {
            var w = Float.MAX_VALUE
            var step = Float.MAX_VALUE
            for (n in 1..20) {
                val l = layout(screen, n)
                assertTrue("${screen.name} n=$n width", l.cardWidth <= w + eps)
                assertTrue("${screen.name} n=$n step", l.step <= step + eps)
                w = l.cardWidth
                step = l.step
            }
        }
    }

    @Test
    fun `cards shrink smoothly as width shrinks`() {
        for (n in listOf(1, 5, 9, 13, 20)) {
            var prev: HandLayout? = null
            var width = 1200f
            while (width >= 120f) {
                val l = computeHandLayout(width, 300f, n, 72f, liftFraction = 0.08f, tiltDegrees = 1.6f)
                prev?.let {
                    assertTrue("n=$n w=$width card", l.cardWidth <= it.cardWidth + eps)
                    assertTrue("n=$n w=$width step", l.step <= it.step + eps)
                    // Smooth: no sudden jump when a width threshold is crossed.
                    assertTrue("n=$n w=$width card jump", it.cardWidth - l.cardWidth <= 12f)
                    assertTrue("n=$n w=$width step jump", it.step - l.step <= 12f + 4f)
                }
                if (!l.scrolls) assertTrue(l.contentWidth <= width + eps)
                prev = l
                width -= 8f
            }
        }
    }

    @Test
    fun `cards shrink smoothly as height shrinks`() {
        for (n in listOf(1, 7, 13)) {
            var prev: HandLayout? = null
            var height = 400f
            while (height >= 40f) {
                val l = computeHandLayout(700f, height, n, 80f, liftFraction = 0.1f, tiltDegrees = 1.6f)
                assertTrue("n=$n h=$height fits", l.contentHeight <= height + eps)
                prev?.let {
                    assertTrue("n=$n h=$height card", l.cardWidth <= it.cardWidth + eps)
                    assertTrue("n=$n h=$height card jump", it.cardWidth - l.cardWidth <= 8f)
                    // The step may grow as cards shrink (a smaller card leaves more room to spread), so only require it stays usable.
                    assertTrue("n=$n h=$height step", l.step > 0f)
                }
                prev = l
                height -= 5f
            }
        }
    }

    @Test
    fun `short landscape reduces card height instead of clipping`() {
        val roomy = computeHandLayout(776f, 400f, 7, 80f, liftFraction = 0.08f)
        val short = computeHandLayout(776f, 110f, 7, 80f, liftFraction = 0.08f)
        assertTrue(short.cardWidth < roomy.cardWidth)
        assertTrue(short.contentHeight <= 110f + eps)
    }

    @Test
    fun `lift clearance and overhang are reserved`() {
        val l = computeHandLayout(1000f, 1000f, 5, 60f, liftFraction = 0.1f, tiltDegrees = 2f)
        assertEquals(60f / CARD_ASPECT * 0.1f, l.liftClearance, 0.5f)
        assertTrue(l.topPad >= l.liftClearance)
        assertTrue(l.startPad > 0f)
        assertEquals(l.startPad, l.endPad, 0f)
        assertEquals(l.contentHeight, l.topPad + l.cardHeight + l.bottomPad, eps)
    }

    @Test
    fun `unbounded and degenerate inputs do not blow up`() {
        val inf = computeHandLayout(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, 20, 60f)
        assertTrue(!inf.scrolls)
        assertEquals(60f, inf.cardWidth, eps)
        val empty = computeHandLayout(300f, 200f, 0, 60f)
        assertEquals(0, empty.count)
        assertTrue(empty.cardWidth > 0f)
        val zero = computeHandLayout(0f, 0f, 5, 60f)
        assertTrue(zero.cardWidth > 0f && zero.step > 0f)
    }

    @Test
    fun `side padding is kept clear at both ends`() {
        val l = computeHandLayout(400f, 300f, 6, 60f, sidePadding = 24f)
        assertTrue(l.visualLeft(0) >= 24f - eps)
        assertTrue(l.visualRight(5) <= l.contentWidth - 24f + eps)
        assertTrue(l.contentWidth <= 400f + eps)
    }

    @Test
    fun `fan angle spans the range symmetrically`() {
        assertEquals(0f, fanAngle(0, 1, 10f), 0f)
        assertEquals(-10f, fanAngle(0, 5, 10f), eps)
        assertEquals(10f, fanAngle(4, 5, 10f), eps)
        assertEquals(0f, fanAngle(2, 5, 10f), eps)
    }

    @Test
    fun `a bigger fan reserves more room`() {
        val flat = computeHandLayout(800f, 300f, 7, 60f, tiltDegrees = 0f)
        val fanned = computeHandLayout(800f, 300f, 7, 60f, tiltDegrees = 15f)
        assertTrue(fanned.overhangX > flat.overhangX)
        assertTrue(fanned.overhangY > flat.overhangY)
        assertTrue(fanned.contentHeight <= 300f + eps)
    }
}
