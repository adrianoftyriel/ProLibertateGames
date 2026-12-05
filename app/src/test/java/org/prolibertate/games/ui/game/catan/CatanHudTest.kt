package org.prolibertate.games.ui.game.catan

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.prolibertate.games.game.catan.BuildRoad
import org.prolibertate.games.game.catan.BuildSettlement
import org.prolibertate.games.game.catan.EndTurn

/** The pure half of the landscape HUD: drag-to-build snapping and the staged ✓ / ✗ placement. */
class CatanHudTest {
    @get:Rule
    val strings = EnglishStringsRule()


    @Test
    fun `a build tap is staged, not sent, but only while a build mode is armed`() {
        val road = BuildRoad(0)

        val outcome = TapOutcome.Submit(road)
        assertEquals(road, CatanInteraction.stageable(outcome, BuildKind.ROAD))
        assertNull(CatanInteraction.stageable(outcome, null))
        // Ending the turn is never a placement.
        assertNull(CatanInteraction.stageable(TapOutcome.Submit(EndTurn), BuildKind.ROAD))
        assertNull(CatanInteraction.stageable(TapOutcome.Ignored, BuildKind.ROAD))
    }

    @Test
    fun `the ghost of a staged move sits on its crossing or its edge`() {
        assertEquals(CatanInteraction.Spot(vertex = 4), CatanInteraction.spotOf(BuildSettlement(4)))
        assertEquals(CatanInteraction.Spot(edge = 9), CatanInteraction.spotOf(BuildRoad(9)))
        assertEquals(CatanInteraction.Spot(), CatanInteraction.spotOf(null))
    }

    @Test
    fun `a dragged finger snaps to the nearest lit crossing within reach, and off the board to nothing`() {
        val layout = CatanGeometry.fit(800f, 600f)
        val lit = setOf(3, 10, 21)
        val targets = BoardTargets(vertices = lit)
        val target = layout.vertex(10)

        // A little off the crossing, well inside reach.
        val near = Pt(target.x + layout.radius * 0.3f, target.y - layout.radius * 0.2f)
        assertEquals(CatanInteraction.Spot(vertex = 10), CatanInteraction.snap(layout, targets, near, layout.radius * 1.2f))

        // Far from every lit crossing.
        assertNull(CatanInteraction.snap(layout, targets, Pt(-500f, -500f), layout.radius * 1.2f))
    }

    @Test
    fun `with edges lit and no crossings, the drop snaps to an edge`() {
        val layout = CatanGeometry.fit(800f, 600f)
        val targets = BoardTargets(edges = setOf(5, 6))
        val mid = layout.edgeMidpoint(6)
        assertNotNull(CatanInteraction.snap(layout, targets, mid, layout.radius))
        assertEquals(CatanInteraction.Spot(edge = 6), CatanInteraction.snap(layout, targets, mid, layout.radius))
    }
}
