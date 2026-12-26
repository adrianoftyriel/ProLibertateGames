package org.prolibertate.games.game.coronation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.coronation.CoronationRank.*
import kotlin.random.Random
import kotlin.system.measureNanoTime

class CoronationMeldSolverTest {

    private val solver = CoronationMeldSolver

    // -----------------------------------------------------------------------
    // Books
    // -----------------------------------------------------------------------

    @Test
    fun `a book is three or more of a rank and suits may repeat`() {
        val d = Dealer()
        assertTrue(solver.isValidBook(d.cards("8H 8H 8S"), SIX))
        assertTrue(solver.isValidBook(d.cards("8H 8S 8C 8D 8T"), SIX))
        assertFalse("two cards are not a book", solver.isValidBook(d.cards("8H 8S"), SIX))
        assertFalse(solver.isValidBook(d.cards("8H 8S 9S"), SIX))
    }

    @Test
    fun `books take any number of wilds including all wilds`() {
        val d = Dealer()
        assertTrue(solver.isValidBook(d.cards("8H 8S JK"), SIX))
        assertTrue(solver.isValidBook(d.cards("8H JK JK JK 6C"), SIX))
        assertTrue(solver.isValidBook(d.cards("JK JK JK"), SIX))
        assertTrue(solver.isValidBook(d.cards("6H 6S 6C"), SIX))
        assertFalse("a wild does not excuse a mismatched natural", solver.isValidBook(d.cards("8H 9S JK"), SIX))
    }

    // -----------------------------------------------------------------------
    // Runs
    // -----------------------------------------------------------------------

    @Test
    fun `a run is consecutive cards of one suit`() {
        val d = Dealer()
        assertTrue(solver.isValidRun(d.cards("5H 6H 7H"), THREE))
        assertTrue(solver.isValidRun(d.cards("JT QT KT"), THREE))
        assertFalse("two cards", solver.isValidRun(d.cards("5H 6H"), THREE))
        assertFalse("a gap", solver.isValidRun(d.cards("5H 6H 8H"), THREE))
        assertFalse("mixed suits", solver.isValidRun(d.cards("5H 6S 7H"), THREE))
    }

    @Test
    fun `a run rejects a repeated rank even with wilds to spare`() {
        val d = Dealer()
        assertFalse(solver.isValidRun(d.cards("5H 5H 6H"), THREE))
        assertFalse(solver.isValidRun(d.cards("5H 5H 6H JK JK"), THREE))
    }

    @Test
    fun `wilds fill gaps extend ends and sit side by side`() {
        val d = Dealer()
        assertTrue(solver.isValidRun(d.cards("5H JK 7H"), THREE))
        assertTrue(solver.isValidRun(d.cards("5H JK JK 8H"), THREE))
        assertTrue(solver.isValidRun(d.cards("5H 6H JK"), THREE))
        assertTrue(solver.isValidRun(d.cards("JK JK 9S"), THREE))
        assertTrue(solver.isValidRun(d.cards("JK JK JK"), THREE))
        assertFalse("the span needs more cards than there are", solver.isValidRun(d.cards("5H JK 9H"), THREE))
    }

    @Test
    fun `runs live between three and king`() {
        val d = Dealer()
        // Rank 3 to king is eleven ranks; with the rotating wild a natural
        // three would be wild, so use sixes as the wild rank here.
        val full = d.cards("3H 4H 5H JK 7H 8H 9H 10H JH QH KH")
        assertEquals(11, full.size)
        assertTrue(solver.isValidRun(full, SIX))
        assertFalse("twelve cards cannot be a run", solver.isValidRun(full + d.joker(), SIX))
        assertFalse("three and king are ten apart", solver.isValidRun(d.cards("3H JK JK JK JK JK JK JK KH"), SIX))
        assertTrue(solver.isValidRun(d.cards("3H JK JK JK JK JK JK JK JK JK KH"), SIX))
    }

    @Test
    fun `the round's wild rank counts as wild in a run`() {
        val d = Dealer()
        assertTrue(solver.isValidRun(d.cards("5H 8S 7H"), SIX).not())
        // 6S is wild when sixes are wild, so it can stand in for the six.
        assertTrue(solver.isValidRun(d.cards("5H 6S 7H"), SIX))
        assertFalse("with threes wild the 6S is just a spade", solver.isValidRun(d.cards("5H 6S 7H"), THREE))
    }

    @Test
    fun `disjoint melds must come from the hand and share nothing`() {
        val d = Dealer()
        val hand = d.cards("5H 6H 7H 9S 9C 9D")
        val runMeld = run(hand.take(3))
        val bookMeld = book(hand.drop(3))
        assertTrue(solver.validateDisjointMelds(listOf(runMeld, bookMeld), hand, THREE))
        assertFalse(solver.validateDisjointMelds(listOf(runMeld, runMeld), hand, THREE))
        assertFalse(solver.validateDisjointMelds(listOf(runMeld), hand.drop(1), THREE))
        val stranger = book(d.cards("9S 9C 9D"))
        assertFalse("same cards, different ids", solver.validateDisjointMelds(listOf(stranger), hand, THREE))
        assertFalse("a run labelled as a book", solver.validateDisjointMelds(listOf(book(hand.take(3))), hand, THREE))
    }

    // -----------------------------------------------------------------------
    // Solving
    // -----------------------------------------------------------------------

    @Test
    fun `a six card run stays together rather than splitting`() {
        val d = Dealer()
        val solution = solver.solveBestMelds(d.cards("5H 6H 7H 8H 9H 10H"), THREE)
        assertEquals(0, solution.deadwoodPoints)
        assertEquals(1, solution.melds.size)
        assertEquals(6, solution.melds.single().cards.size)
        assertTrue(solver.isValidMeld(solution.melds.single(), THREE))
    }

    @Test
    fun `an empty hand has nothing to solve`() {
        val solution = solver.solveBestMelds(emptyList(), THREE)
        assertEquals(0, solution.deadwoodPoints)
        assertTrue(solution.melds.isEmpty())
    }

    @Test
    fun `a wild with nothing to join stays in the hand at its own price`() {
        val d = Dealer()
        val withJoker = solver.solveBestMelds(d.cards("3H 9S KD JK"), SIX)
        assertEquals(3 + 9 + 13 + 50, withJoker.deadwoodPoints)
        assertTrue(withJoker.melds.isEmpty())
        val withSix = solver.solveBestMelds(d.cards("3H 9S KD 6C"), SIX)
        assertEquals(3 + 9 + 13 + 20, withSix.deadwoodPoints)
    }

    @Test
    fun `two wilds can always carry one natural into a meld`() {
        val d = Dealer()
        val solution = solver.solveBestMelds(d.cards("KD JK 6C"), SIX)
        assertEquals(0, solution.deadwoodPoints)
        assertEquals(1, solution.melds.size)
    }

    @Test
    fun `the wilds the solver spends are the dearest ones`() {
        val d = Dealer()
        // Only one wild is needed to turn the pair of nines into a book, but a
        // book takes any number, so every wild is hidden and nothing is left.
        val solution = solver.solveBestMelds(d.cards("9H 9S JK 6C 4D"), SIX)
        assertEquals(4, solution.deadwoodPoints)
        assertEquals(listOf("4♦"), solution.unusedCards.map { it.label })
    }

    @Test
    fun `a spare wild is hidden in a book but never forced to stand alone`() {
        val d = Dealer()
        val solution = solver.solveBestMelds(d.cards("9H 9S JK 4C"), SIX)
        // The joker joins the nines; the 4 is left.
        assertEquals(4, solution.deadwoodPoints)
        assertEquals(1, solution.melds.size)
        assertEquals(3, solution.melds.single().cards.size)
    }

    @Test
    fun `wilds alone make a meld`() {
        val d = Dealer()
        val solution = solver.solveBestMelds(d.cards("JK JK 6H 6S"), SIX)
        assertEquals(0, solution.deadwoodPoints)
        assertEquals(1, solution.melds.size)
        assertEquals(4, solution.melds.single().cards.size)
        // Two of them are not enough.
        assertEquals(70, solver.solveBestMelds(d.cards("JK 6H"), SIX).deadwoodPoints)
    }

    @Test
    fun `optimal partition matches an exhaustive search`() {
        val deck = CoronationRules.doubleDeck()
        val random = Random(99)
        repeat(300) {
            val size = random.nextInt(3, 10)
            val wild = CoronationRank.byValue(random.nextInt(3, 14))
            val hand = deck.shuffled(random).take(size)
            val solution = solver.solveBestMelds(hand, wild)

            assertEquals("deadwood for $hand with $wild wild", bruteForce(hand, wild), solution.deadwoodPoints)
            assertSolutionConsistent(hand, wild, solution)
        }
    }

    @Test
    fun `thirteen card hands with several wilds solve quickly and consistently`() {
        val deck = CoronationRules.doubleDeck()
        val random = Random(2024)
        val hands = List(150) {
            val wild = CoronationRank.byValue(random.nextInt(3, 14))
            val pool = deck.shuffled(random)
            val wilds = pool.filter { it.isWild(wild) }.take(4)
            val rest = pool.filter { !it.isWild(wild) }.take(9)
            (wilds + rest) to wild
        }
        // Warm the JIT, then time it.
        hands.take(20).forEach { (hand, wild) -> solver.solveBestMelds(hand, wild) }
        var worst = 0L
        var total = 0L
        for ((hand, wild) in hands) {
            lateinit var solution: MeldSolution
            val nanos = measureNanoTime { solution = solver.solveBestMelds(hand, wild) }
            assertSolutionConsistent(hand, wild, solution)
            total += nanos
            worst = maxOf(worst, nanos)
        }
        val averageMs = total / hands.size / 1_000_000.0
        assertTrue("average solve took ${averageMs}ms", averageMs < 5.0)
    }

    @Test
    fun `thirteen cards of one suit with duplicates still solve in time`() {
        val d = Dealer()
        val hand = d.cards("3H 4H 5H 6H 7H 8H 9H 10H JH QH KH 5H 9H")
        lateinit var solution: MeldSolution
        val nanos = measureNanoTime { solution = solver.solveBestMelds(hand, SIX) }
        assertSolutionConsistent(hand, SIX, solution)
        assertTrue("took ${nanos / 1_000_000}ms", nanos < 500_000_000)
    }

    @Test
    fun `discard options are sorted and exact`() {
        val d = Dealer()
        val hand = d.cards("5H 6H 7H KS")
        val options = solver.findBestDiscardOptions(hand, THREE)
        assertEquals(4, options.size)
        assertEquals("K♠", options.first().card.label)
        assertEquals(0, options.first().solution.deadwoodPoints)
        assertEquals(options.map { it.solution.deadwoodPoints }, options.map { it.solution.deadwoodPoints }.sorted())
        options.forEach { assertSolutionConsistent(hand.filter { c -> c.id != it.card.id }, THREE, it.solution) }
    }

    @Test
    fun `a meld may not use the same card twice`() {
        val d = Dealer()
        val eight = d.card(EIGHT, CoronationSuit.HEARTS)
        assertFalse(solver.isValidBook(listOf(eight, eight, eight), SIX))
        val five = d.card(FIVE, CoronationSuit.HEARTS)
        val six = d.card(SEVEN, CoronationSuit.HEARTS)
        assertFalse(solver.isValidRun(listOf(five, six, six), THREE))
        val joker = d.joker()
        assertFalse(solver.isValidBook(listOf(joker, joker, joker), SIX))
    }

    @Test
    fun `a card has a suit exactly when it is not a joker`() {
        assertThrows(IllegalArgumentException::class.java) { CoronationCard(1, EIGHT, null) }
        assertThrows(IllegalArgumentException::class.java) { CoronationCard(2, JOKER, CoronationSuit.STARS) }
    }

    @Test
    fun `a pile of wilds beyond eleven stays one book`() {
        val d = Dealer()
        val wilds = d.cards("JK JK JK JK JK JK") + d.cards("6H 6S 6C 6D 6T 6H 6S")
        assertEquals(13, wilds.size)
        val solution = solver.solveBestMelds(wilds, SIX)
        assertEquals(0, solution.deadwoodPoints)
        assertEquals(1, solution.melds.size)
        assertEquals(CoronationMeldType.BOOK, solution.melds.single().type)
        assertEquals(13, solution.melds.single().cards.size)
        assertTrue(solver.isValidMeld(solution.melds.single(), SIX))
    }

    // -----------------------------------------------------------------------

    private fun assertSolutionConsistent(hand: List<CoronationCard>, wild: CoronationRank, solution: MeldSolution) {
        assertTrue("melds must be valid and disjoint: $solution", solver.validateDisjointMelds(solution.melds, hand, wild))
        val melded = solution.melds.flatMap { it.cards }.map { it.id }
        val everything = (melded + solution.unusedCards.map { it.id }).sorted()
        assertEquals("every card is placed exactly once", hand.map { it.id }.sorted(), everything)
        assertEquals(solution.unusedCards.sumOf { it.points(wild) }, solution.deadwoodPoints)
    }

    /** Smallest leftover over every way of cutting the hand into valid melds. */
    private fun bruteForce(hand: List<CoronationCard>, wild: CoronationRank): Int {
        if (hand.isEmpty()) return 0
        val first = hand.first()
        val rest = hand.drop(1)
        var best = first.points(wild) + bruteForce(rest, wild)
        for (mask in 0 until (1 shl rest.size)) {
            val chosen = listOf(first) + rest.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
            if (chosen.size < 3) continue
            val valid = solver.isValidBook(chosen, wild) || solver.isValidRun(chosen, wild)
            if (!valid) continue
            val remaining = rest.filterIndexed { i, _ -> mask and (1 shl i) == 0 }
            best = minOf(best, bruteForce(remaining, wild))
        }
        return best
    }
}
