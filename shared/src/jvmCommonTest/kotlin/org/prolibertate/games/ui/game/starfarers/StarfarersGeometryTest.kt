package org.prolibertate.games.ui.game.starfarers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.starfarers.StarfarersBoard

class StarfarersGeometryTest {

    @Test
    fun fitKeepsAllNodesInsideCanvasAcrossAspectRatios() {
        val board = StarfarersBoard.generate(seed = 42L, variableBoard = true).board
        val sizes = listOf(
            360f to 640f,   // narrow phone portrait
            1280f to 720f,  // wide landscape
            800f to 800f,   // square
            100f to 200f,   // tiny viewport
        )
        for ((w, h) in sizes) {
            val layout = StarfarersGeometry.fit(w, h, board)
            assertEquals(board.nodes.size, layout.nodePoints.size)
            for (node in board.nodes) {
                val pt = layout.nodeAt(node.id)
                assertTrue("Node ${node.id} x=${pt.x} outside [0,$w] for ${w}x$h", pt.x in 0f..w)
                assertTrue("Node ${node.id} y=${pt.y} outside [0,$h] for ${w}x$h", pt.y in 0f..h)
            }
        }
    }

    @Test
    fun nearestNodeHonorsCandidateFilterAndReach() {
        val board = StarfarersBoard.generate(seed = 7L, variableBoard = false).board
        val layout = StarfarersGeometry.fit(1000f, 900f, board)
        val firstNode = board.nodes.first()
        val firstPt = layout.nodeAt(firstNode.id)

        // Exact hit returns that node
        assertEquals(firstNode.id, layout.nearestNode(firstPt, maxDist = 20f))

        // Slight offset within reach still hits
        assertEquals(firstNode.id, layout.nearestNode(SfPt(firstPt.x + 8f, firstPt.y - 6f), maxDist = 20f))

        // Candidate filter excluding that node returns null within tight radius
        val others = board.nodes.map { it.id }.filter { it != firstNode.id }
        assertNull(layout.nearestNode(firstPt, maxDist = 10f, candidates = others))

        // Far away returns null
        assertNull(layout.nearestNode(SfPt(-500f, -500f), maxDist = 40f))
    }

    @Test
    fun shipVisualCenterOffsetsOverPlanets() {
        val board = StarfarersBoard.generate(seed = 99L, variableBoard = false).board
        val layout = StarfarersGeometry.fit(1000f, 900f, board)
        val nodeId = board.planets.first().siteNodeId
        val plain = StarfarersGeometry.shipVisualCenter(layout, nodeId, hasBuildingOrPlanet = false)
        val overPlanet = StarfarersGeometry.shipVisualCenter(layout, nodeId, hasBuildingOrPlanet = true)
        assertEquals(layout.nodeAt(nodeId), plain)
        assertTrue("Ship over planet should sit visually above planet center", overPlanet.y < plain.y)
        assertNotNull(layout.nearestNode(plain, 1f))
    }
}
