package org.prolibertate.games.game.sequence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // ---- Off-turn highlighting -------------------------------------------------

    private fun table(seats: Int = 2, teamCount: Int = 2, seed: Long = 3L): SequenceState =
        SequenceRules.initialState(
            org.prolibertate.games.game.engine.TableConfig(
                gameId = "sequence",
                seats = (0 until seats).map {
                    org.prolibertate.games.game.engine.PlayerSlot(
                        seat = it,
                        name = "P$it",
                        kind = org.prolibertate.games.game.engine.PlayerKind.AI,
                        team = it % teamCount,
                    )
                },
                optionsJson = kotlinx.serialization.json.Json { encodeDefaults = true }
                    .encodeToString(
                        SequenceOptions.serializer(),
                        SequenceOptions(teamCount = teamCount, playersPerTeam = seats / teamCount),
                    ),
                seed = seed,
            ),
        )

    /** [state] with seat 1's hand replaced, and the turn held by seat 0. */
    private fun offTurn(hand: List<Card>, chips: Map<Int, Int> = emptyMap(), locked: Set<Int> = emptySet()): SequenceState {
        val base = table()
        val chipList = base.chips.toMutableList().also { list -> chips.forEach { (cell, team) -> list[cell] = team } }
        val lockedList = base.locked.toMutableList().also { list -> locked.forEach { list[it] = true } }
        return base.copy(
            turn = 0,
            hands = base.hands.toMutableList().also { it[1] = hand },
            chips = chipList,
            locked = lockedList,
        )
    }

    private fun previewMarks(state: SequenceState, selected: Card? = null, seat: Int = 1) =
        sequenceCellMarks(sequenceViewMoves(state, seat, legal = emptyList()), selected)

    @Test
    fun `off turn the hand's squares are still marked`() {
        val state = offTurn(listOf(normal, otherNormal))
        val marks = previewMarks(state)

        assertEquals((squares(normal) + squares(otherNormal)).toSet(), marks.keys)
        assertTrue(marks.values.all { it == CellMark.PLAY })
    }

    @Test
    fun `off turn a selected card is emphasised`() {
        val state = offTurn(listOf(normal, otherNormal))
        val marks = previewMarks(state, selected = normal)

        squares(normal).forEach { assertEquals(CellMark.SELECTED_PLACE, marks[it]) }
        squares(otherNormal).forEach { assertEquals(CellMark.PLAY, marks[it]) }
    }

    @Test
    fun `off turn only open squares are marked`() {
        val taken = squares(normal).first()
        val open = squares(normal).last()
        val marks = previewMarks(offTurn(listOf(normal), chips = mapOf(taken to 0)))
        assertEquals(setOf(open), marks.keys)
    }

    @Test
    fun `off turn a dead card marks nothing`() {
        val dead = offTurn(listOf(normal), chips = squares(normal).associateWith { 0 })
        assertTrue(previewMarks(dead).isEmpty())
        assertTrue(previewMarks(dead, selected = normal).isEmpty())
    }

    @Test
    fun `off turn a two eyed jack faintly marks every open square`() {
        val state = offTurn(listOf(wild), chips = mapOf(11 to 0))
        val marks = previewMarks(state)

        assertTrue(marks.values.all { it == CellMark.JACK_PLACE })
        assertNull(marks[11])
        assertNull("corners are never open", marks[0])
        assertEquals(BOARD_CELLS - 4 - 1, marks.size)
        assertTrue(previewMarks(state, selected = wild).values.all { it == CellMark.SELECTED_PLACE })
    }

    @Test
    fun `off turn a one eyed jack marks removable opposing chips only`() {
        // Seat 1 is on team 1: team 0's chips are opposing, its own are not, and a locked one is safe.
        val state = offTurn(
            listOf(remover),
            chips = mapOf(21 to 0, 22 to 0, 23 to 0, 24 to 1),
            locked = setOf(23),
        )
        val marks = previewMarks(state)

        assertEquals(setOf(21, 22), marks.keys)
        assertTrue(marks.values.all { it == CellMark.JACK_REMOVE })
        assertEquals(CellMark.SELECTED_REMOVE, previewMarks(state, selected = remover)[21])
    }

    @Test
    fun `off turn removals stay distinct from placements`() {
        val state = offTurn(listOf(remover, normal), chips = mapOf(21 to 0))
        val marks = previewMarks(state)
        assertEquals(CellMark.JACK_REMOVE, marks[21])
        assertEquals(CellMark.PLAY, marks[squares(normal).first()])
    }

    @Test
    fun `off turn a selection that is not in hand marks nothing extra`() {
        val marks = previewMarks(offTurn(listOf(normal)), selected = otherNormal)
        assertEquals(squares(normal).toSet(), marks.keys)
        assertTrue(marks.values.all { it == CellMark.PLAY })
    }

    @Test
    fun `an empty hand marks nothing`() {
        assertTrue(previewMarks(offTurn(emptyList())).isEmpty())
    }

    @Test
    fun `on turn the legal moves are used unchanged`() {
        val state = table()
        val legal = SequenceRules.legalMoves(state, state.turn)
        assertEquals(legal, sequenceViewMoves(state, state.turn, legal))
        assertTrue(isSeatsTurn(state, state.turn))
        assertFalse(isSeatsTurn(state, 1 - state.turn))
    }

    @Test
    fun `off turn marks equal what the same hand could play on turn`() {
        val state = table()
        val seat = 1 - state.turn
        val onTurn = state.copy(turn = seat)
        assertEquals(
            sequenceCellMarks(SequenceRules.legalMoves(onTurn, seat), null),
            sequenceCellMarks(sequenceViewMoves(state, seat, emptyList()), null),
        )
    }

    @Test
    fun `nothing is marked once the game is over`() {
        val over = offTurn(listOf(normal)).copy(phase = SequencePhase.GAME_OVER, winner = 0)
        assertTrue(previewMarks(over).isEmpty())
        assertTrue(sequenceViewMoves(over, 0, listOf(PlaceChip(normal, 1))).isEmpty())
    }

    @Test
    fun `previewing never produces a submittable move`() {
        val state = offTurn(listOf(normal, remover), chips = mapOf(21 to 0))
        // The screen submits only from the controller's legal list, which is empty off-turn.
        assertTrue(SequenceRules.legalMoves(state, 1).isEmpty())
        // A removal tap resolves against that empty list, so no confirmation is ever queued.
        assertNull(removalForTap(emptyList(), state.hands[1], remover, 21))
        assertFalse(SequenceRules.movesForHand(state, 1).isEmpty())
    }

    @Test
    fun `three team table previews against each seat's own team`() {
        val state = table(seats = 3, teamCount = 3)
        val chips = state.chips.toMutableList().also { it[21] = 0; it[22] = 2 }
        val three = state.copy(turn = 0, chips = chips, hands = state.hands.toMutableList().also { it[1] = listOf(remover) })
        assertEquals(setOf(21, 22), previewMarks(three, seat = 1).keys)
    }
}
