package org.prolibertate.games.ui.game.starfarers

import org.prolibertate.games.game.starfarers.SfBoardState
import org.prolibertate.games.game.starfarers.SfShip
import kotlin.math.hypot
import kotlin.math.min

/** Lightweight 2D point keeping geometry free of Compose/JVM dependencies. */
data class SfPt(val x: Float, val y: Float) {
    fun distanceTo(other: SfPt): Float = hypot(x - other.x, y - other.y)
}

/** Pixel-space projection of the normalized [SfBoardState] into a canvas rectangle. */
data class SfLayout(
    val width: Float,
    val height: Float,
    val left: Float,
    val top: Float,
    val drawWidth: Float,
    val drawHeight: Float,
    val unit: Float,
    val nodePoints: Map<Int, SfPt>,
) {
    /** Projects normalized coordinate ([nx], [ny]) in [0..1] to canvas pixels. */
    fun project(nx: Float, ny: Float): SfPt =
        SfPt(left + nx * drawWidth, top + ny * drawHeight)

    /** Pixel center of node [nodeId]. */
    fun nodeAt(nodeId: Int): SfPt = nodePoints[nodeId] ?: SfPt(left + drawWidth / 2f, top + drawHeight / 2f)

    /** Finds the nearest node within [maxDist] pixels among [candidates] (or all nodes if null). */
    fun nearestNode(
        tap: SfPt,
        maxDist: Float,
        candidates: Iterable<Int>? = null,
    ): Int? {
        val ids = candidates ?: nodePoints.keys
        var bestId: Int? = null
        var bestDist = maxDist
        for (id in ids) {
            val pt = nodePoints[id] ?: continue
            val d = tap.distanceTo(pt)
            if (d <= bestDist) {
                bestDist = d
                bestId = id
            }
        }
        return bestId
    }

    /** Finds the nearest ship within [maxDist] pixels among [ships]. */
    fun nearestShip(
        tap: SfPt,
        ships: List<SfShip>,
        maxDist: Float,
    ): SfShip? {
        var best: SfShip? = null
        var bestDist = maxDist
        for (ship in ships) {
            val pt = nodePoints[ship.nodeId] ?: continue
            val d = tap.distanceTo(pt)
            if (d <= bestDist) {
                bestDist = d
                best = ship
            }
        }
        return best
    }
}

/** Pure projection & hit-testing helpers for the Starfarers galaxy map. */
object StarfarersGeometry {

    /** Natural aspect ratio (width / height) that keeps clusters and lanes evenly spaced. */
    const val BOARD_ASPECT: Float = 1.08f

    /** Margin fraction reserved around normalized [0..1] coordinates for planet halos and labels. */
    private const val PADDING_X: Float = 0.045f
    private const val PADDING_Y: Float = 0.055f

    /**
     * Fits [board] into a rectangle of [width] x [height] pixels, preserving [BOARD_ASPECT]
     * and centering cleanly with breathing room around outer rim nodes and outpost badges.
     */
    fun fit(width: Float, height: Float, board: SfBoardState): SfLayout {
        val safeW = width.coerceAtLeast(1f)
        val safeH = height.coerceAtLeast(1f)
        val boxAspect = safeW / safeH
        val targetW: Float
        val targetH: Float
        if (boxAspect > BOARD_ASPECT) {
            targetH = safeH
            targetW = targetH * BOARD_ASPECT
        } else {
            targetW = safeW
            targetH = targetW / BOARD_ASPECT
        }
        val padX = targetW * PADDING_X
        val padY = targetH * PADDING_Y
        val drawW = (targetW - 2f * padX).coerceAtLeast(1f)
        val drawH = (targetH - 2f * padY).coerceAtLeast(1f)
        val left = (safeW - drawW) / 2f
        val top = (safeH - drawH) / 2f
        val unit = min(drawW, drawH)

        val points = HashMap<Int, SfPt>(board.nodes.size)
        for (node in board.nodes) {
            points[node.id] = SfPt(
                x = left + node.x * drawW,
                y = top + node.y * drawH,
            )
        }
        return SfLayout(
            width = safeW,
            height = safeH,
            left = left,
            top = top,
            drawWidth = drawW,
            drawHeight = drawH,
            unit = unit,
            nodePoints = points,
        )
    }

    /** Pixel offset for a ship badge at [nodeId] so it sits visibly above any planet disc underneath. */
    fun shipVisualCenter(layout: SfLayout, nodeId: Int, hasBuildingOrPlanet: Boolean): SfPt {
        val base = layout.nodeAt(nodeId)
        return if (hasBuildingOrPlanet) SfPt(base.x, base.y - layout.unit * 0.020f) else base
    }
}
