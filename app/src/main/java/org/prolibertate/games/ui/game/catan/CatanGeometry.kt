package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.catan.CatanBoard
import org.prolibertate.games.game.catan.Topology
import kotlin.math.sqrt

/** A point in board pixels. Plain floats, so this file needs no Compose types. */
data class Pt(val x: Float, val y: Float)

/**
 * Where the island sits on screen: the one place the engine's integer lattice
 * (see [CatanBoard]) becomes pixels, and pixels become "which vertex / edge /
 * hex did the player tap".
 *
 * Pure and Android-free, so it is unit-tested (`CatanGeometryTest`). The drawing
 * code ([CatanBoardView]) and the tap handling both go through this, which is
 * what keeps what is drawn and what is tappable from ever disagreeing.
 *
 * Lattice to pixel: a hex of circumradius `R` is pointy-top, so one lattice x-unit
 * is `R·√3/2` and one lattice y-unit is `R/2`, and lattice +Y points up the board
 * while pixel +y points down.
 */
class BoardLayout(
    val width: Float,
    val height: Float,
    /** Circumradius of one hex, in pixels. */
    val radius: Float,
    /** The board this layout draws: the standard island unless the game is Seafarers. */
    val topo: Topology = CatanBoard.base,
) {
    private val centreX = width / 2f
    private val centreY = height / 2f
    private val unitX = radius * SQRT3 / 2f
    private val unitY = radius / 2f

    /** The lattice point drawn at the middle of the box: the middle of the frame. */
    private val midX = (topo.lattice[0] + topo.lattice[1]) / 2f
    private val midY = (topo.lattice[2] + topo.lattice[3]) / 2f

    fun point(latticeX: Int, latticeY: Int): Pt =
        Pt(centreX + (latticeX - midX) * unitX, centreY - (latticeY - midY) * unitY)

    fun hexCenter(hex: Int): Pt {
        val (lx, ly) = topo.hexCenter(hex)
        return point(lx, ly)
    }

    fun vertex(vertex: Int): Pt {
        val (lx, ly) = topo.VERTEX_POS[vertex]
        return point(lx, ly)
    }

    fun hexCorners(hex: Int): List<Pt> = topo.HEX_CORNERS[hex].map { vertex(it) }

    fun edgeEnds(edge: Int): Pair<Pt, Pt> {
        val (a, b) = topo.EDGE_VERTICES[edge]
        return vertex(a) to vertex(b)
    }

    fun edgeMidpoint(edge: Int): Pt {
        val (a, b) = edgeEnds(edge)
        return Pt((a.x + b.x) / 2f, (a.y + b.y) / 2f)
    }

    /**
     * Where a harbour's marker is drawn: just off the coast, straight out from
     * the middle of its edge. The marker is joined to the edge's two vertices by
     * the board view, which is what shows which settlements can use it.
     */
    fun portAnchor(edge: Int): Pt {
        val mid = edgeMidpoint(edge)
        // Straight out from the middle of the island on the standard board; on a map of
        // islands, straight out from the land hex the harbour sits on.
        val from = if (topo.EDGE_HEXES[edge].size == 1) {
            Pt(centreX, centreY)
        } else {
            topo.EDGE_HEXES[edge].firstOrNull { topo.land[it] }?.let { hexCenter(it) } ?: Pt(centreX, centreY)
        }
        val dx = mid.x - from.x
        val dy = mid.y - from.y
        val length = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        return Pt(mid.x + dx / length * radius * PORT_OFFSET, mid.y + dy / length * radius * PORT_OFFSET)
    }

    /** The nearest of [among] within [reach] pixels of [at], or null. */
    fun nearestVertex(at: Pt, reach: Float, among: Collection<Int>): Int? =
        nearest(at, reach, among) { vertex(it) }

    fun nearestEdge(at: Pt, reach: Float, among: Collection<Int>): Int? =
        nearest(at, reach, among) { edgeMidpoint(it) }

    fun nearestHex(at: Pt, reach: Float, among: Collection<Int>): Int? =
        nearest(at, reach, among) { hexCenter(it) }

    private fun nearest(at: Pt, reach: Float, among: Collection<Int>, position: (Int) -> Pt): Int? {
        var best: Int? = null
        var bestDistance = reach * reach
        for (candidate in among) {
            val p = position(candidate)
            val dx = p.x - at.x
            val dy = p.y - at.y
            val d = dx * dx + dy * dy
            if (d <= bestDistance) {
                best = candidate
                bestDistance = d
            }
        }
        return best
    }
}

object CatanGeometry {

    /** Empty space round the island, in hex radii, for the sea and the harbours. */
    const val MARGIN = 1.75f

    /** A Seafarers frame already ends in a ring of sea, so it needs almost none. */
    private const val FRAME_MARGIN = 0.3f

    private fun margin(topo: Topology) = if (topo.land.all { it }) MARGIN else FRAME_MARGIN

    private fun widthInRadii(topo: Topology) =
        (topo.lattice[1] - topo.lattice[0]) * SQRT3 / 2f + 2 * margin(topo)

    private fun heightInRadii(topo: Topology) =
        (topo.lattice[3] - topo.lattice[2]) / 2f + 2 * margin(topo)

    /** Width ÷ height of the board including its margin, for sizing its box. */
    val ASPECT: Float = widthInRadii(CatanBoard.base) / heightInRadii(CatanBoard.base)

    fun aspect(topo: Topology): Float = widthInRadii(topo) / heightInRadii(topo)

    /** The largest layout that fits [width] × [height] pixels. */
    fun fit(width: Float, height: Float, topo: Topology = CatanBoard.base): BoardLayout {
        val radius = minOf(width / widthInRadii(topo), height / heightInRadii(topo))
        return BoardLayout(width, height, radius, topo)
    }
}

private const val SQRT3 = 1.7320508f

/** How far past the coast a harbour marker sits, in hex radii. Far enough that its piers are clearly visible. */
internal const val PORT_OFFSET = 1.0f
