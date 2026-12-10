package org.prolibertate.games.game.sequence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.cards.Card

class SequenceHighlightsTest {

    private val normal = Card.parse("KD")
    private val otherNormal = Card.parse("5H")
    private val wild = Card.parse("JD")
    private val remover = Card.parse("JH")

    private fun squares(card: Card) = SequenceBoard.squaresByCard.getValue(card)

    private fun placements(card: Card, cells: List<Int>) = cells.map { PlaceChip(card, it) }

    @Test
    fun `opponent turn has no legal moves and so no marks`() {
        assertTrue(sequenceCellMarks(emptyList(), null).isEmpty())
        assertTrue(sequenceCellMarks(emptyList(), normal).isEmpty())
    }

    @Test
    fun `on turn every normal card square is available when nothing is selected`() {
        val legal = placements(normal, squares(normal)) + placements(otherNormal, squares(otherNormal))
        val marks = sequenceCellMarks(legal, null)

        assertEquals((squares(normal) + squares(otherNormal)).toSet(), marks.keys)
        assertTrue(marks.values.all { it == CellMark.PLAY })
    }

    @Test
    fun `selecting a card strengthens only its own squares`() {
        val legal = placements(normal, squares(normal)) + placements(otherNormal, squares(otherNormal))
        val marks = sequenceCellMarks(legal, normal)

        squares(normal).forEach { assertEquals(CellMark.SELECTED_PLACE, marks[it]) }
        squares(otherNormal).forEach { assertEquals(CellMark.PLAY, marks[it]) }
    }

    @Test
    fun `a taken square is not marked`() {
        val open = squares(normal).last()
        val marks = sequenceCellMarks(placements(normal, listOf(open)), null)
        assertEquals(setOf(open), marks.keys)
    }

    @Test
    fun `dead card adds nothing, selected or not`() {
        val legal = listOf(ExchangeDeadCard(normal))
        assertTrue(sequenceCellMarks(legal, null).isEmpty())
        assertTrue(sequenceCellMarks(legal, normal).isEmpty())
    }

    @Test
    fun `a dead selection leaves other cards available`() {
        val legal = listOf(ExchangeDeadCard(normal)) + placements(otherNormal, squares(otherNormal))
        val marks = sequenceCellMarks(legal, normal)
        assertEquals(squares(otherNormal).toSet(), marks.keys)
        assertTrue(marks.values.all { it == CellMark.PLAY })
    }

    @Test
    fun `two eyed jack is faint until selected, then a strong place mark`() {
        val legal = placements(wild, listOf(11, 12, 13))
        assertTrue(sequenceCellMarks(legal, null).values.all { it == CellMark.JACK_PLACE })
        assertTrue(sequenceCellMarks(legal, wild).values.all { it == CellMark.SELECTED_PLACE })
    }

    @Test
    fun `one eyed jack marks removals distinctly from placements`() {
        val legal = listOf(RemoveChip(remover, 21), RemoveChip(remover, 22)) + placements(normal, listOf(11))

        val idle = sequenceCellMarks(legal, null)
        assertEquals(CellMark.JACK_REMOVE, idle[21])
        assertEquals(CellMark.JACK_REMOVE, idle[22])
        assertEquals(CellMark.PLAY, idle[11])

        val picked = sequenceCellMarks(legal, remover)
        assertEquals(CellMark.SELECTED_REMOVE, picked[21])
        assertEquals(CellMark.PLAY, picked[11])
    }

    @Test
    fun `a normal card outranks a jack on a shared square`() {
        val cell = squares(normal).first()
        val legal = placements(wild, listOf(cell)) + placements(normal, listOf(cell))
        assertEquals(CellMark.PLAY, sequenceCellMarks(legal, null)[cell])
        assertEquals(CellMark.SELECTED_PLACE, sequenceCellMarks(legal, wild)[cell])
    }

    @Test
    fun `a stale selection not in the legal moves marks nothing extra`() {
        val marks = sequenceCellMarks(placements(normal, squares(normal)), otherNormal)
        assertTrue(marks.values.all { it == CellMark.PLAY })
        assertNull(marks[0])
    }

    @Test
    fun `rules legal moves for the seat to move produce marks and off seat produce none`() {
        val state = SequenceRules.initialState(
            org.prolibertate.games.game.engine.TableConfig(
                gameId = "sequence",
                seats = (0 until 2).map {
                    org.prolibertate.games.game.engine.PlayerSlot(
                        seat = it,
                        name = "P$it",
                        kind = org.prolibertate.games.game.engine.PlayerKind.AI,
                        team = it,
                    )
                },
                optionsJson = kotlinx.serialization.json.Json { encodeDefaults = true }
                    .encodeToString(SequenceOptions.serializer(), SequenceOptions()),
                seed = 3L,
            ),
        )
        val mine = sequenceCellMarks(SequenceRules.legalMoves(state, state.turn), null)
        val theirs = sequenceCellMarks(SequenceRules.legalMoves(state, 1 - state.turn), null)
        assertTrue(mine.isNotEmpty())
        assertTrue(theirs.isEmpty())
    }
}
