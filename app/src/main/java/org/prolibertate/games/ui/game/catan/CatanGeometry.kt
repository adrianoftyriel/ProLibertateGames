package org.prolibertate.games.ui.game.catan

import org.prolibertate.games.game.catan.CatanBoard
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
) {
    private val centreX = width / 2f
    private val centreY = height / 2f
    private val unitX = radius * SQRT3 / 2f
    private val unitY = radius / 2f

    fun point(latticeX: Int, latticeY: Int): Pt =
        Pt(centreX + latticeX * unitX, centreY - latticeY * unitY)

    fun hexCenter(hex: Int): Pt {
        val (lx, ly) = CatanBoard.hexCenter(hex)
        return point(lx, ly)
    }

    fun vertex(vertex: Int): Pt {
        val (lx, ly) = CatanBoard.VERTEX_POS[vertex]
        return point(lx, ly)
    }

    fun hexCorners(hex: Int): List<Pt> = CatanBoard.HEX_CORNERS[hex].map { vertex(it) }

    fun edgeEnds(edge: Int): Pair<Pt, Pt> {
        val (a, b) = CatanBoard.EDGE_VERTICES[edge]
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
        val dx = mid.x - centreX
        val dy = mid.y - centreY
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

    /** Lattice extents of the island: x spans -5..5, y spans -8..8. */
    private const val LATTICE_X_UNITS = 10
    private const val LATTICE_Y_UNITS = 16

    /** Empty space round the island, in hex radii, for the sea and the harbours. */
    const val MARGIN = 1.75f

    private val boardWidthInRadii = LATTICE_X_UNITS * SQRT3 / 2f + 2 * MARGIN
    private val boardHeightInRadii = LATTICE_Y_UNITS / 2f + 2 * MARGIN

    /** Width ÷ height of the board including its margin, for sizing its box. */
    val ASPECT: Float = boardWidthInRadii / boardHeightInRadii

    /** The largest layout that fits [width] × [height] pixels. */
    fun fit(width: Float, height: Float): BoardLayout {
        val radius = minOf(width / boardWidthInRadii, height / boardHeightInRadii)
        return BoardLayout(width, height, radius)
    }
}

private const val SQRT3 = 1.7320508f

/** How far past the coast a harbour marker sits, in hex radii. Far enough that its piers are clearly visible. */
internal const val PORT_OFFSET = 1.0f
