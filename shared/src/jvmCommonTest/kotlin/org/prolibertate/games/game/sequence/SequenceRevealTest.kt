package org.prolibertate.games.game.sequence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.prolibertate.games.game.cards.Card
import org.junit.Test

class SequenceRevealTest {

    private val chips = List(BOARD_SIZE * BOARD_SIZE) { if (it == 5 || it == 7) 1 else NO_TEAM }

    @Test
    fun `tapping an occupied cell reveals it`() {
        assertEquals(5, toggleReveal(null, 5, chips))
    }

    @Test
    fun `tapping the revealed cell again hides it`() {
        assertNull(toggleReveal(5, 5, chips))
    }

    @Test
    fun `tapping another chip moves the reveal`() {
        assertEquals(7, toggleReveal(5, 7, chips))
    }

    @Test
    fun `tapping an empty cell dismisses the reveal`() {
        assertNull(toggleReveal(5, 6, chips))
        assertNull(toggleReveal(null, 6, chips))
    }

    @Test
    fun `out of range tap reveals nothing`() {
        assertNull(toggleReveal(null, 999, chips))
    }

    @Test
    fun `reveal survives while the chip stays`() {
        assertEquals(5, activeReveal(5, chips))
        assertNull(activeReveal(null, chips))
    }

    @Test
    fun `reveal clears when the chip is removed`() {
        val removed = chips.toMutableList().also { it[5] = NO_TEAM }
        assertNull(activeReveal(5, removed))
    }

    @Test
    fun `one-eyed jack removal is a legal move not a reveal`() {
        // The screen resolves a RemoveChip for the tapped cell before consulting toggleReveal;
        // after the move the chip is gone, so no reveal can linger there.
        val after = chips.toMutableList().also { it[7] = NO_TEAM }
        assertNull(activeReveal(toggleReveal(null, 7, chips), after))
    }

    // --- one-eyed jack removal confirmation ---

    private val jackH = Card.parse("JH")
    private val jackS = Card.parse("JS")
    private val hand = listOf(jackH, Card.parse("2C"))
    private val remove7 = RemoveChip(jackH, 7)
    private val legal = listOf(remove7, PlaceChip(Card.parse("2C"), 3))

    @Test
    fun `selected jack tap on removable chip queues confirmation and reveals`() {
        val removal = removalForTap(legal, hand, jackH, 7)
        assertEquals(remove7, removal)
        val st = tapCell(RevealState(), 7, chips, removal)
        assertEquals(RevealState(7, remove7), st)
    }

    @Test
    fun `unselected jack in hand with legal removal still queues confirmation`() {
        assertEquals(remove7, removalForTap(legal, hand, null, 7))
        assertEquals(remove7, removalForTap(legal, hand, Card.parse("2C"), 7))
    }

    @Test
    fun `selected jack is preferred when both jacks can remove`() {
        val both = listOf(RemoveChip(jackH, 7), RemoveChip(jackS, 7))
        assertEquals(RemoveChip(jackS, 7), removalForTap(both, listOf(jackH, jackS), jackS, 7))
    }

    @Test
    fun `non-removable chip just reveals without confirmation`() {
        // chip at 5 is locked or the player's own: no RemoveChip for it
        assertNull(removalForTap(legal, hand, jackH, 5))
        assertEquals(RevealState(5, null), tapCell(RevealState(), 5, chips, null))
    }

    @Test
    fun `off-turn or no jack yields no removal`() {
        assertNull(removalForTap(emptyList(), hand, jackH, 7))
        assertNull(removalForTap(legal, listOf(Card.parse("2C")), null, 7))
        assertNull(removalForTap(legal.filterNot { it is RemoveChip }, hand, jackH, 7))
    }

    @Test
    fun `confirm returns the removal and clears everything`() {
        val (move, after) = confirmRemoval(RevealState(7, remove7))
        assertEquals(remove7, move)
        assertEquals(RevealState(), after)
    }

    @Test
    fun `cancel clears without a move`() {
        assertEquals(RevealState(), cancelRemoval())
    }

    @Test
    fun `tapping another cell replaces or clears the pending removal`() {
        val pending = RevealState(7, remove7)
        assertEquals(RevealState(5, null), tapCell(pending, 5, chips, null))
        assertEquals(RevealState(null, null), tapCell(pending, 6, chips, null))
        assertEquals(RevealState(null, null), tapCell(pending, 7, chips, remove7))
    }

    @Test
    fun `stale pending is dropped`() {
        assertNotNull(activePending(remove7, chips, legal))
        val removed = chips.toMutableList().also { it[7] = NO_TEAM }
        assertNull(activePending(remove7, removed, legal))
        assertNull(activePending(remove7, chips, emptyList()))
        assertNull(activePending(remove7, chips, listOf(RemoveChip(jackS, 7))))
        assertNull(activePending(null, chips, legal))
    }
}
