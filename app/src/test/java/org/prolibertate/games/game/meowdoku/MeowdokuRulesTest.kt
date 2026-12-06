package org.prolibertate.games.game.meowdoku

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/**
 * The puzzle, the generator, and the referee.
 *
 * The generator is where a wrong board would hurt most — a second answer makes
 * the deduction unfair and the hearts a lottery — so the generation tests run
 * over seeds rather than one lucky one.
 */
class MeowdokuRulesTest {
    @get:Rule val strings = EnglishStringsRule()


    private val json = Json { encodeDefaults = true }

    private fun soloConfig(options: MeowdokuOptions, seed: Long = 7L) = TableConfig(
        gameId = "meowdoku",
        seats = listOf(PlayerSlot(seat = 0, name = "P0", kind = PlayerKind.HUMAN_LOCAL, team = 0)),
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    private fun dealt(side: Int, seed: Long = 7L) =
        MeowdokuRules.initialState(soloConfig(MeowdokuOptions(side = side), seed))

    /**
     * A puzzle that must exist, named so the assertions below read as facts
     * rather than as unwrapping.
     */
    private fun <T> required(value: T?, message: String): T {
        assertNotNull(message, value)
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    // ---- generator ---------------------------------------------------------

    @Test
    fun `every dealt board has exactly one answer`() {
        for (side in 4..8) {
            for (seed in 1L..6L) {
                val puzzle = required(
                    MeowdokuGenerator.generate(side, seed),
                    "no puzzle for side $side seed $seed",
                )
                assertEquals(
                    "the $side board dealt from seed $seed has more than one answer",
                    1,
                    MeowdokuGenerator.countSolutions(side, puzzle.regions),
                )
            }
        }
    }

    @Test
    fun `the same seed deals the same board`() {
        val a = MeowdokuGenerator.generate(6, 12345L)
        val b = MeowdokuGenerator.generate(6, 12345L)
        assertEquals(a, b)
    }

    @Test
    fun `the answer satisfies the cats' own rules`() {
        for (seed in 0L..20L) {
            val puzzle = required(MeowdokuGenerator.generate(7, seed), "no puzzle for seed $seed")
            val cats = puzzle.solutionSquares()
            assertEquals(7, cats.size)
            assertEquals(7, cats.map { it.first }.distinct().size)
            assertEquals(7, cats.map { it.second }.distinct().size)
            for (i in cats.indices) {
                for (j in i + 1 until cats.size) {
                    val (r1, c1) = cats[i]
                    val (r2, c2) = cats[j]
                    val touches = kotlin.math.abs(r1 - r2) <= 1 && kotlin.math.abs(c1 - c2) <= 1
                    assertFalse("cats $cats touch", touches)
                    assertFalse("two cats share a colour", puzzle.regionOf(r1, c1) == puzzle.regionOf(r2, c2))
                }
            }
        }
    }

    @Test
    fun `every colour owns exactly one cat and is contiguous`() {
        val puzzle = required(MeowdokuGenerator.generate(6, 99L), "no puzzle for seed 99")
        val cells = (0 until 6).flatMap { r -> (0 until 6).map { c -> r to c } }

        val owned = (0 until 6).map { region ->
            cells.filter { (r, c) -> puzzle.regionOf(r, c) == region }
        }
        owned.forEach { cellsOfRegion ->
            assertTrue("an empty colour", cellsOfRegion.isNotEmpty())
            val cats = cellsOfRegion.count { (r, c) -> puzzle.catCols[r] == c }
            assertEquals("a colour with ${cats}cats", 1, cats)

            // Contiguous: a breadth-first walk from the first cell reaches all.
            val rest = cellsOfRegion.toMutableSet()
            val queue = ArrayDeque(listOf(rest.first()))
            val reached = mutableSetOf(queue.first())
            while (queue.isNotEmpty()) {
                val (r, c) = queue.removeFirst()
                for ((dr, dc) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)) {
                    val next = (r + dr) to (c + dc)
                    if (next in rest && reached.add(next)) queue.add(next)
                }
            }
            assertEquals("a colour in two pieces", rest.size, reached.size)
        }
    }

    @Test
    fun `the cats can always be settled`() {
        // A four board is the smallest deal, and its answer is the point where
        // no-touch and one-per-line first stop contradicting each other.
        val rng = SeededRng(42)
        val cols = MeowdokuGenerator.placeCats(4, rng)
        assertEquals(4, cols.size)
        // The placement the generator returns is internally consistent.
        for (row in 0 until 4) {
            for (earlier in 0 until row) {
                assertFalse(MeowdokuGenerator.catFitsHere(row, cols[earlier], cols))
            }
        }
    }

    // ---- the referee -------------------------------------------------------

    @Test
    fun `the board opens empty and seated for one`() {
        val state = dealt(6)
        assertTrue(state.cats.isEmpty())
        assertTrue(state.marks.isEmpty())
        assertEquals(6, state.side)
        assertEquals(3, state.heartsLeft)
        assertEquals(0, state.catsFound)
        assertEquals(0, MeowdokuRules.currentSeat(state))
        assertFalse(MeowdokuRules.isFinished(state))
        assertTrue(MeowdokuRules.legalMoves(state, 1).isEmpty())
    }

    @Test
    fun `a correct tap lands a cat and a wrong tap costs a heart`() {
        val state = dealt(6)
        val square = Square(0, state.catCols[0])
        val found = MeowdokuRules.applyMove(state, 0, PlaceCat(square))
        assertTrue(square in found.cats)
        assertEquals(3, found.heartsLeft)

        val wrongRow = (0 until state.side).first { it != square.row }
        val wrong = Square(wrongRow, if (state.catCols[wrongRow] == 0) 1 else 0)
        val missed = MeowdokuRules.applyMove(found, 0, PlaceCat(wrong))
        assertTrue(wrong in missed.marks)
        assertFalse(wrong in missed.cats)
        assertEquals(2, missed.heartsLeft)
        assertEquals(1, missed.wrongCats)
    }

    @Test
    fun `a board is solved by finding every cat`() {
        var state = dealt(5)
        for (row in 0 until 5) {
            state = MeowdokuRules.applyMove(state, 0, PlaceCat(Square(row, state.catCols[row])))
        }
        assertTrue(state.solved)
        assertTrue(MeowdokuRules.isFinished(state))
        assertNull(MeowdokuRules.currentSeat(state))
        assertTrue(MeowdokuRules.legalMoves(state, 0).isEmpty())
        assertTrue(MeowdokuRules.summary(state).startsWith("Solved"))
    }

    @Test
    fun `running out of hearts loses the board`() {
        val state = dealt(8, seed = 3L)
        var lost = state
        var row = 0
        while (lost.heartsLeft > 0) {
            // A wrong square: not the answer's column, in a row with no cat.
            val wrongCol = if (state.catCols[row] == 0) 1 else 0
            val before = lost.catsFound
            lost = MeowdokuRules.applyMove(lost, 0, PlaceCat(Square(row, wrongCol)))
            assertEquals(before, lost.catsFound)
            row = (row + 1) % state.side
        }
        assertTrue(lost.lost)
        assertTrue(MeowdokuRules.isFinished(lost))
        assertEquals(0, lost.catsFound)
        assertTrue(MeowdokuRules.summary(lost).startsWith("Lost"))
    }

    @Test
    fun `a crossed square still takes a cat attempt`() {
        // The double tap is one gesture pair: the first tap crosses the square
        // and the second asks it. The cross the pair drew cannot veto the
        // question that follows it.
        val state = dealt(6)
        val truth = Square(0, state.catCols[0])
        val crossed = MeowdokuRules.applyMove(state, 0, TogglePencil(truth))
        assertTrue(truth in crossed.marks)
        assertTrue(
            "the attempt is offered over its own cross",
            PlaceCat(truth) in MeowdokuRules.legalMoves(crossed, 0),
        )

        val placed = MeowdokuRules.applyMove(crossed, 0, PlaceCat(truth))
        assertTrue(truth in placed.cats)
        assertFalse("the cat replaces the cross", truth in placed.marks)
        assertEquals(3, placed.heartsLeft)
        assertEquals(0, placed.wrongCats)
    }

    @Test
    fun `a wrong pair keeps its cross and spends a heart`() {
        val state = dealt(6)
        val wrongCol = if (state.catCols[1] == 0) 1 else 0
        val wrong = Square(1, wrongCol)
        val crossed = MeowdokuRules.applyMove(state, 0, TogglePencil(wrong))
        val judged = MeowdokuRules.applyMove(crossed, 0, PlaceCat(wrong))
        assertTrue(wrong in judged.marks)
        assertFalse(wrong in judged.cats)
        assertEquals(2, judged.heartsLeft)
        assertEquals(1, judged.wrongCats)
    }

    @Test
    fun `pencil marks are free notes`() {
        val state = dealt(6)
        val square = Square(2, if (state.catCols[2] == 5) 4 else 5)
        val marked = MeowdokuRules.applyMove(state, 0, TogglePencil(square))
        assertTrue(square in marked.marks)
        assertEquals(3, marked.heartsLeft)
        assertEquals(0, marked.wrongCats)

        val erased = MeowdokuRules.applyMove(marked, 0, TogglePencil(square))
        assertTrue(erased.marks.isEmpty())
    }

    @Test
    fun `a cat square is never a pencil square`() {
        val state = dealt(6)
        val cat = Square(0, state.catCols[0])
        val found = MeowdokuRules.applyMove(state, 0, PlaceCat(cat))
        assertFalse(
            "legal moves offer pencil on a cat",
            MeowdokuRules.legalMoves(found, 0).any {
                it is TogglePencil && it.square == cat
            },
        )
    }

    @Test
    fun `a hint shows a missing cat and costs one token`() {
        val state = dealt(6)
        val hinted = MeowdokuRules.applyMove(state, 0, TakeHint)
        assertEquals(1, hinted.catsFound)
        assertEquals(2, hinted.hintsLeft)

        // Out of hints the move stops being offered.
        var drained = MeowdokuRules.applyMove(
            MeowdokuRules.applyMove(hinted, 0, TakeHint),
            0,
            TakeHint,
        )
        assertEquals(0, drained.hintsLeft)
        // A note on a square that is not a cat, so the pencil move is legal.
        val note = Square(0, if (state.catCols[0] == 0) 1 else 0)
        drained = MeowdokuRules.applyMove(drained, 0, TogglePencil(note))
        assertFalse(TakeHint in MeowdokuRules.legalMoves(drained, 0))
    }

    @Test
    fun `a hint over a wrong pencil reveals the cat anyway`() {
        val state = dealt(6)
        val truth = Square(0, state.catCols[0])
        val pencilled = MeowdokuRules.applyMove(state, 0, TogglePencil(truth))
        val revealed = MeowdokuRules.applyMove(pencilled, 0, TakeHint)
        assertTrue(truth in revealed.cats)
        assertFalse(truth in revealed.marks)
    }

    @Test
    fun `the computer can finish any board it is handed`() {
        var state = dealt(7)
        var guard = 0
        while (!MeowdokuRules.isFinished(state) && guard++ < 100) {
            val legal = MeowdokuRules.legalMoves(state, 0)
            assertFalse("stuck with cats still missing", legal.isEmpty())
            state = MeowdokuRules.applyMove(state, 0, MeowdokuAi.chooseMove(state, 0, legal))
        }
        assertTrue("the AI did not solve the board", state.solved)
    }

    // ---- state across the wire and the save slot ---------------------------

    @Test
    fun `state and moves survive their json`() {
        val state = dealt(6)
        val decoded = MeowdokuRules.decodeState(MeowdokuRules.encodeState(state))
        assertEquals(state, decoded)

        val move: MeowdokuMove = PlaceCat(Square(1, 1))
        assertEquals(move, MeowdokuRules.decodeMove(MeowdokuRules.encodeMove(move)))
        assertEquals(TakeHint, MeowdokuRules.decodeMove(MeowdokuRules.encodeMove(TakeHint)))
    }

    @Test
    fun `nothing is hidden from the only seat`() {
        val state = dealt(6)
        assertEquals(state, MeowdokuRules.viewFor(state, 0))
    }

    @Test
    fun `a table with two seats is refused`() {
        val config = TableConfig(
            gameId = "meowdoku",
            seats = listOf(
                PlayerSlot(0, "P0", PlayerKind.HUMAN_LOCAL, 0),
                PlayerSlot(1, "P1", PlayerKind.AI, 1),
            ),
            optionsJson = json.encodeToString(MeowdokuOptions()),
            seed = 1L,
        )
        assertThrows(IllegalArgumentException::class.java) {
            MeowdokuRules.initialState(config)
        }
    }

    @Test
    fun `the options guard their own board`() {
        assertThrows(IllegalArgumentException::class.java) { MeowdokuOptions(side = 3) }
        assertThrows(IllegalArgumentException::class.java) { MeowdokuOptions(side = 11) }
        assertThrows(IllegalArgumentException::class.java) { MeowdokuOptions(hearts = 0) }
    }
}
