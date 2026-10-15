package org.prolibertate.games.ui.game.catan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.catan.CatanBoard
import kotlin.math.abs
import kotlin.math.sqrt

class CatanGeometryTest {

    private val sizes = listOf(360f to 800f, 800f to 360f, 500f to 500f, 1000f to 1000f / CatanGeometry.ASPECT)

    private fun dist(a: Pt, b: Pt): Float = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))

    @Test
    fun `the whole island fits inside the box at every shape`() {
        for ((w, h) in sizes) {
            val layout = CatanGeometry.fit(w, h)
            for (v in 0 until CatanBoard.VERTEX_COUNT) {
                val p = layout.vertex(v)
                assertTrue("vertex $v x=${p.x} outside 0..$w", p.x in 0f..w)
                assertTrue("vertex $v y=${p.y} outside 0..$h", p.y in 0f..h)
            }
            for (e in CatanBoard.PORT_POSITIONS) {
                val p = layout.portAnchor(e)
                assertTrue("harbour marker x=${p.x} outside 0..$w at ${w}x$h", p.x in 0f..w)
                assertTrue("harbour marker y=${p.y} outside 0..$h at ${w}x$h", p.y in 0f..h)
            }
        }
    }

    @Test
    fun `the layout is as large as the box allows`() {
        // Tall and narrow is limited by width, short and wide by height; either
        // way the island should use most of the limiting side.
        val tall = CatanGeometry.fit(360f, 800f)
        val wide = CatanGeometry.fit(800f, 360f)
        assertTrue(tall.radius > 20f)
        assertTrue(wide.radius > 20f)
        val xs = (0 until CatanBoard.VERTEX_COUNT).map { tall.vertex(it).x }
        assertTrue("island should span most of the width", xs.max() - xs.min() > 360f * 0.7f)
    }

    @Test
    fun `every edge is one hex radius long and every hex corner is one radius from its centre`() {
        val layout = CatanGeometry.fit(500f, 500f)
        for (e in 0 until CatanBoard.EDGE_COUNT) {
            val (a, b) = layout.edgeEnds(e)
            assertEquals("edge $e length", layout.radius, dist(a, b), layout.radius * 0.01f)
        }
        for (h in 0 until CatanBoard.HEX_COUNT) {
            val centre = layout.hexCenter(h)
            for (corner in layout.hexCorners(h)) {
                assertEquals("hex $h corner", layout.radius, dist(centre, corner), layout.radius * 0.01f)
            }
        }
    }

    @Test
    fun `all fifty-four vertices sit at distinct places`() {
        val layout = CatanGeometry.fit(500f, 500f)
        val places = (0 until CatanBoard.VERTEX_COUNT).map {
            val p = layout.vertex(it)
            Math.round(p.x) to Math.round(p.y)
        }.toSet()
        assertEquals(CatanBoard.VERTEX_COUNT, places.size)
    }

    @Test
    fun `a tap on a vertex finds that vertex, and a tap far away finds nothing`() {
        val layout = CatanGeometry.fit(500f, 500f)
        val all = (0 until CatanBoard.VERTEX_COUNT).toList()
        for (v in all) {
            val p = layout.vertex(v)
            assertEquals(v, layout.nearestVertex(p, layout.radius * 0.5f, all))
            // A slightly clumsy tap still lands on it.
            assertEquals(v, layout.nearestVertex(Pt(p.x + layout.radius * 0.2f, p.y - layout.radius * 0.15f), layout.radius * 0.55f, all))
        }
        assertNull(layout.nearestVertex(Pt(-100f, -100f), layout.radius * 0.5f, all))
    }

    @Test
    fun `hit testing only considers the candidates it is given`() {
        val layout = CatanGeometry.fit(500f, 500f)
        val at = layout.vertex(5)
        assertNull(layout.nearestVertex(at, layout.radius * 0.3f, listOf(6)))
        assertEquals(6, layout.nearestVertex(layout.vertex(6), layout.radius * 0.3f, listOf(6)))
        assertEquals(3, layout.nearestEdge(layout.edgeMidpoint(3), 5f, listOf(3, 4)))
        assertEquals(7, layout.nearestHex(layout.hexCenter(7), 5f, listOf(7, 8)))
    }

    @Test
    fun `the nearest candidate wins when several are in reach`() {
        val layout = CatanGeometry.fit(500f, 500f)
        val a = 10
        val b = CatanBoard.VERTEX_NEIGHBORS[a].first()
        val pa = layout.vertex(a)
        val pb = layout.vertex(b)
        // A point two-thirds of the way toward b is nearer b, though both are in reach.
        val at = Pt(pa.x + (pb.x - pa.x) * 0.66f, pa.y + (pb.y - pa.y) * 0.66f)
        assertEquals(b, layout.nearestVertex(at, layout.radius * 2f, listOf(a, b)))
    }

    @Test
    fun `harbour markers sit outside the coast`() {
        val layout = CatanGeometry.fit(500f, 500f)
        val centre = Pt(500f / 2f, 500f / 2f)
        for (e in CatanBoard.PORT_POSITIONS) {
            val anchor = layout.portAnchor(e)
            val mid = layout.edgeMidpoint(e)
            assertTrue("harbour on edge $e should be past the coast", dist(anchor, centre) > dist(mid, centre))
            assertTrue("and not floating far from it", abs(dist(anchor, mid) - layout.radius * PORT_OFFSET) < 1f)
        }
    }
}
