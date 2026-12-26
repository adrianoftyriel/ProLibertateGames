package org.prolibertate.games.game.coronation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.coronation.CoronationRank.*
import org.prolibertate.games.game.engine.AiProfiles
import org.junit.Assert.assertThrows

class CoronationRulesTest {

    private val rules = CoronationRules

    /**
     * A round-eleven table (kings wild, thirteen cards) with the given hands,
     * on [turn] at [step]. Seats beyond [hands] hold nothing.
     */
    private fun stage(
        players: Int,
        hands: Map<Int, List<CoronationCard>>,
        turn: Int,
        step: CoronationTurnStep = CoronationTurnStep.DISCARD,
        phase: CoronationPhase = CoronationPhase.PLAYING,
        drawPile: List<CoronationCard> = emptyList(),
        discardPile: List<CoronationCard> = emptyList(),
        scores: List<Int> = List(players) { 0 },
        tieBreaker: Boolean = false,
    ): CoronationState {
        val base = rules.initialState(config(players, tieBreaker = tieBreaker))
        val all = List(players) { hands[it].orEmpty() }
        return base.copy(
            round = 10,
            hands = all,
            handCounts = all.map { it.size },
            turn = turn,
            turnStep = step,
            phase = phase,
            drawPile = drawPile,
            drawPileCount = drawPile.size,
            discardPile = discardPile,
            scores = scores,
        )
    }

    /** Fourteen cards that go out with 5♦ left to throw: a run of six, a run of three and a book of four. */
    private fun winningHand(d: Dealer): List<CoronationCard> =
        d.cards("3H 4H 5H 6H 7H 8H 9C 10C JC QD QH QS QC 5D")

    /** Thirteen cards with no meld in them, worth 98 points with kings wild. */
    private fun deadHand(d: Dealer): List<CoronationCard> =
        d.cards("3H 3S 5C 5D 7T 7H 9S 9C JD JT QH 10C 6D")

    // -----------------------------------------------------------------------
    // The deck and the deal
    // -----------------------------------------------------------------------

    @Test
    fun `the double deck has 116 distinct cards`() {
        val deck = rules.doubleDeck()
        assertEquals(116, deck.size)
        assertEquals((0 until 116).toList(), deck.map { it.id })
        assertEquals(6, deck.count { it.isJoker })
        assertTrue(deck.filter { it.isJoker }.all { it.suit == null })
        assertTrue(deck.filter { !it.isJoker }.all { it.suit != null })
        val kinds = deck.filter { !it.isJoker }.groupingBy { it.rank to it.suit }.eachCount()
        assertEquals(5 * 11, kinds.size)
        assertTrue(kinds.values.all { it == 2 })
        assertEquals(setOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13), deck.filter { !it.isJoker }.map { it.rank.value }.toSet())
    }

    @Test
    fun `every round deals one more card and a new rank is wild`() {
        var state = rules.initialState(config(players = 4))
        for (round in 0..10) {
            assertEquals(round, state.round)
            assertEquals(round + 3, state.cardsDealt)
            assertEquals(CoronationRank.byValue(round + 3), state.wildRank)
            assertTrue(state.hands.all { it.size == round + 3 })
            assertEquals(state.hands.map { it.size }, state.handCounts)
            assertEquals(1, state.discardPile.size)
            assertEquals(116 - 4 * (round + 3) - 1, state.drawPile.size)
            assertEquals(state.drawPile.size, state.drawPileCount)

            val dealt = state.hands.flatten() + state.drawPile + state.discardPile
            assertEquals(116, dealt.map { it.id }.toSet().size)

            assertEquals(round % 4, state.dealer)
            assertEquals((state.dealer + 1) % 4, state.turn)
            assertEquals(CoronationPhase.PLAYING, state.phase)
            assertEquals(CoronationTurnStep.DRAW, state.turnStep)
            if (round < 10) state = rules.nextRound(state.copy(phase = CoronationPhase.ROUND_OVER))
        }
    }

    @Test
    fun `seven players can be dealt the biggest hands`() {
        var state = rules.initialState(config(players = 7))
        repeat(10) { state = rules.nextRound(state.copy(phase = CoronationPhase.ROUND_OVER)) }
        assertEquals(13, state.cardsDealt)
        assertTrue(state.hands.all { it.size == 13 })
        assertEquals(116 - 7 * 13 - 1, state.drawPile.size)
    }

    @Test
    fun `deals are reproducible from the seed`() {
        val a = rules.initialState(config(seed = 11))
        val b = rules.initialState(config(seed = 11))
        val c = rules.initialState(config(seed = 12))
        assertEquals(a, b)
        assertNotEquals(a.hands, c.hands)
    }

    @Test
    fun `the player left of the dealer leads and play goes clockwise`() {
        val state = rules.initialState(config(players = 3))
        assertEquals(0, state.dealer)
        assertEquals(1, rules.currentSeat(state))
        assertEquals(emptyList<CoronationMove>(), rules.legalMoves(state, 0))
        assertTrue(rules.legalMoves(state, 1).containsAll(listOf(DrawStock, DrawDiscard)))
        val afterDraw = rules.applyMove(state, 1, DrawStock)
        assertEquals(CoronationTurnStep.DISCARD, afterDraw.turnStep)
        assertEquals(4, afterDraw.hands[1].size)
        val afterDiscard = rules.applyMove(afterDraw, 1, Discard(afterDraw.hands[1].first().id))
        assertEquals(2, afterDiscard.turn)
        assertEquals(3, afterDiscard.hands[1].size)
    }

    // -----------------------------------------------------------------------
    // Scoring
    // -----------------------------------------------------------------------

    @Test
    fun `unused cards cost their face value with the wild rank at twenty and jokers at fifty`() {
        val d = Dealer()
        val king = d.card(KING, CoronationSuit.HEARTS)
        val queen = d.card(QUEEN, CoronationSuit.HEARTS)
        val seven = d.card(SEVEN, CoronationSuit.CLUBS)
        val joker = d.joker()
        assertEquals(13, king.points(SIX))
        assertEquals(20, king.points(KING))
        assertEquals(12, queen.points(KING))
        assertEquals(20, seven.points(SEVEN))
        assertEquals(50, joker.points(KING))
        assertEquals(50, joker.points(SIX))
        assertTrue(joker.isWild(KING))
        assertTrue(king.isWild(KING))
        assertFalse(queen.isWild(KING))
    }

    // -----------------------------------------------------------------------
    // Going out and the final turns
    // -----------------------------------------------------------------------

    @Test
    fun `a go out needs every remaining card melded`() {
        val d = Dealer()
        val hand = winningHand(d)
        val state = stage(2, mapOf(0 to hand, 1 to deadHand(d)), turn = 0)
        val spare = hand.last()

        val legal = rules.legalMoves(state, 0)
        assertEquals(14, legal.count { it is Discard })
        val goOuts = legal.filterIsInstance<GoOut>()
        assertTrue(goOuts.any { it.discardCardId == spare.id })
        assertTrue("a go out must leave nothing over", goOuts.all {
            it.melds.sumOf { m -> m.cards.size } == 13
        })

        // Leaving a card out of the melds is not a go out.
        val solved = goOuts.first { it.discardCardId == spare.id }
        val short = solved.copy(melds = solved.melds.dropLast(1))
        assertFalse(rules.isLegalMove(state, 0, short))
        // Neither is discarding a card that is needed.
        val wrongDiscard = solved.copy(discardCardId = hand.first().id)
        assertFalse(rules.isLegalMove(state, 0, wrongDiscard))
        assertThrows(IllegalArgumentException::class.java) { rules.applyMove(state, 0, short) }
        // Nor is it your move when it is not your turn.
        assertFalse(rules.isLegalMove(state, 1, solved))
    }

    @Test
    fun `a different valid grouping of the same cards is also accepted`() {
        val d = Dealer()
        val hand = winningHand(d)
        val state = stage(2, mapOf(0 to hand, 1 to deadHand(d)), turn = 0)
        val c = hand.associateBy { it.label }
        // The solver keeps the six-run whole; two threes are just as good.
        val split = GoOut(
            discardCardId = c.getValue("5♦").id,
            melds = listOf(
                run(listOf(c.getValue("3♥"), c.getValue("4♥"), c.getValue("5♥"))),
                run(listOf(c.getValue("6♥"), c.getValue("7♥"), c.getValue("8♥"))),
                run(listOf(c.getValue("9♣"), c.getValue("10♣"), c.getValue("J♣"))),
                book(listOf(c.getValue("Q♦"), c.getValue("Q♥"), c.getValue("Q♠"), c.getValue("Q♣"))),
            ),
        )
        assertTrue(split !in rules.legalMoves(state, 0))
        assertTrue(rules.isLegalMove(state, 0, split))
        val next = rules.applyMove(state, 0, split)
        assertEquals(CoronationPhase.FINAL_TURNS, next.phase)
        assertEquals(0, next.firstOutSeat)
        assertEquals(0, next.roundScores[0])
        assertEquals(4, next.laidMelds[0].size)
        assertEquals(0, next.hands[0].size)
        assertEquals(c.getValue("5♦"), next.discardPile.last())
    }

    @Test
    fun `everyone else gets exactly one final turn`() {
        val d = Dealer()
        val stock = d.cards("4S 6D 8C 9D KS KD 3T 4T")
        var state = stage(
            players = 3,
            hands = mapOf(0 to winningHand(d), 1 to deadHand(d), 2 to deadHand(d)),
            turn = 0,
            drawPile = stock,
            discardPile = d.cards("8H"),
        )
        val out = rules.legalMoves(state, 0).filterIsInstance<GoOut>().first()
        state = rules.applyMove(state, 0, out)
        assertEquals(CoronationPhase.FINAL_TURNS, state.phase)
        assertEquals(1, state.turn)
        assertEquals(CoronationTurnStep.DRAW, state.turnStep)

        // A final turn offers no plain discard: it is a draw, then lay down.
        state = rules.applyMove(state, 1, DrawStock)
        assertTrue(rules.legalMoves(state, 1).all { it is FinishFinalTurn })
        assertFalse(rules.isLegalMove(state, 1, Discard(state.hands[1].first().id)))
        val finish = rules.legalMoves(state, 1).filterIsInstance<FinishFinalTurn>().minBy { move ->
            state.hands[1].filter { it.id != move.discardCardId && it.id !in move.melds.flatMap { m -> m.cards }.map { c -> c.id } }
                .sumOf { it.points(state.wildRank) }
        }
        state = rules.applyMove(state, 1, finish)
        assertEquals(CoronationPhase.FINAL_TURNS, state.phase)
        assertEquals(listOf(1), state.finishedFinalTurnSeats)
        assertEquals(2, state.turn)

        state = rules.applyMove(state, 2, DrawDiscard)
        val last = rules.legalMoves(state, 2).filterIsInstance<FinishFinalTurn>().first()
        state = rules.applyMove(state, 2, last)

        // Round eleven is the last, so the game ends with it.
        assertEquals(CoronationPhase.GAME_OVER, state.phase)
        assertNull(rules.currentSeat(state))
        assertEquals(0, state.roundScores[0])
        assertTrue(state.roundScores[1] > 0)
        assertEquals(state.roundScores, state.scores)
        assertEquals(listOf(state.roundScores), state.roundHistory)
    }

    @Test
    fun `a final turn scores what is left after laying down every meld it can`() {
        val d = Dealer()
        val hand = deadHand(d)
        val stock = d.cards("8S")
        var state = stage(
            players = 2,
            hands = mapOf(0 to winningHand(d), 1 to hand),
            turn = 0,
            drawPile = stock,
            discardPile = d.cards("8C"),
        )
        state = rules.applyMove(state, 0, rules.legalMoves(state, 0).filterIsInstance<GoOut>().first())
        state = rules.applyMove(state, 1, DrawStock)
        // 8♠ joins nothing, so the best throw is the queen and 94 points remain.
        val finish = rules.legalMoves(state, 1).filterIsInstance<FinishFinalTurn>()
            .first { move -> state.hands[1].first { it.id == move.discardCardId }.rank == QUEEN }
        assertTrue(finish.melds.isEmpty())
        state = rules.applyMove(state, 1, finish)
        assertEquals(94, state.roundScores[1])
        assertEquals(94, state.scores[1])
        assertEquals(0, state.scores[0])
        assertEquals(CoronationPhase.GAME_OVER, state.phase)
        assertEquals(13, state.unusedCards[1].size)
        assertEquals(94, state.unusedCards[1].sumOf { it.points(state.wildRank) })
    }

    // -----------------------------------------------------------------------
    // Stock
    // -----------------------------------------------------------------------

    @Test
    fun `an empty stock is refilled from the discards and keeps the top card`() {
        val d = Dealer()
        val old = d.cards("4S 6D 8C 9D KS")
        val state = stage(
            players = 2,
            hands = mapOf(0 to deadHand(d), 1 to deadHand(d)),
            turn = 0,
            step = CoronationTurnStep.DRAW,
            drawPile = d.cards("3T"),
            discardPile = old,
        )
        val drawn = rules.applyMove(state, 0, DrawStock)
        assertEquals(4, drawn.drawPile.size)
        assertEquals(4, drawn.drawPileCount)
        assertEquals(listOf(old.last()), drawn.discardPile)
        assertEquals(old.dropLast(1).map { it.id }.toSet(), drawn.drawPile.map { it.id }.toSet())
        assertEquals(1, drawn.reshuffleCount)
        // The same state always reshuffles the same way.
        assertEquals(drawn, rules.applyMove(state, 0, DrawStock))
    }

    @Test
    fun `with nothing in the stock the discard can still be taken`() {
        val d = Dealer()
        val state = stage(
            players = 2,
            hands = mapOf(0 to deadHand(d), 1 to deadHand(d)),
            turn = 0,
            step = CoronationTurnStep.DRAW,
            discardPile = d.cards("4S"),
        )
        assertEquals(listOf<CoronationMove>(DrawDiscard), rules.legalMoves(state, 0))
    }

    @Test
    fun `a round nobody can close is called after enough laps`() {
        val d = Dealer()
        val state = stage(
            players = 2,
            hands = mapOf(0 to deadHand(d) + d.cards("8S"), 1 to deadHand(d)),
            turn = 0,
            drawPile = d.cards("4S"),
            discardPile = d.cards("8C"),
        ).copy(turnCount = 2 * CoronationRules.MAX_LAPS - 1)
        val thrown = state.hands[0].first { it.rank == QUEEN }
        val next = rules.applyMove(state, 0, Discard(thrown.id))
        assertNull(next.firstOutSeat)
        assertEquals(CoronationPhase.GAME_OVER, next.phase)
        assertEquals(94, next.roundScores[0])
        assertEquals(98, next.roundScores[1])
    }

    @Test
    fun `a redacted view still offers the stock`() {
        val d = Dealer()
        val state = stage(
            players = 2,
            hands = mapOf(0 to deadHand(d), 1 to deadHand(d)),
            turn = 0,
            step = CoronationTurnStep.DRAW,
            drawPile = d.cards("4S 6D"),
            discardPile = d.cards("8H"),
        )
        val view = rules.viewFor(state, 0)
        assertTrue(view.drawPile.isEmpty())
        assertTrue(DrawStock in rules.legalMoves(view, 0))
        assertTrue(rules.isLegalMove(view, 0, DrawStock))
        val empty = state.copy(drawPile = emptyList(), drawPileCount = 0)
        assertFalse(DrawStock in rules.legalMoves(empty, 0))
    }

    @Test
    fun `the reshuffle limit never cuts a final turn short`() {
        val d = Dealer()
        val limit = CoronationRules.MAX_RESHUFFLES
        var state = stage(
            players = 3,
            hands = mapOf(0 to winningHand(d), 1 to deadHand(d), 2 to deadHand(d)),
            turn = 0,
            drawPile = emptyList(),
            discardPile = d.cards("4S 6D 8C 9D KS KD 3T"),
        ).copy(reshuffleCount = limit)
        // Going out with an empty stock still leaves the next seat something to draw.
        state = rules.applyMove(state, 0, rules.legalMoves(state, 0).filterIsInstance<GoOut>().first())
        assertEquals(CoronationPhase.FINAL_TURNS, state.phase)
        assertTrue(state.drawPileCount > 0)
        assertEquals(limit + 1, state.reshuffleCount)

        // Drawing the very last card is refilled too, past the limit.
        state = state.copy(
            drawPile = state.drawPile.take(1),
            drawPileCount = 1,
            discardPile = d.cards("4C 5D 8T") + state.discardPile,
        )
        state = rules.applyMove(state, 1, DrawStock)
        assertTrue(state.drawPileCount > 0)
        state = rules.applyMove(state, 1, rules.legalMoves(state, 1).first())
        assertEquals(CoronationPhase.FINAL_TURNS, state.phase)
        assertEquals(2, state.turn)
        assertTrue(DrawStock in rules.legalMoves(state, 2) || DrawDiscard in rules.legalMoves(state, 2))

        state = rules.applyMove(state, 2, DrawStock)
        state = rules.applyMove(state, 2, rules.legalMoves(state, 2).first())
        assertEquals(listOf(1, 2), state.finishedFinalTurnSeats)
        assertEquals(CoronationPhase.GAME_OVER, state.phase)
        assertNull(rules.currentSeat(state))
    }

    @Test
    fun `tie-breaker leaders ignore seats that are out`() {
        val base = stage(
            players = 3,
            hands = emptyMap(),
            turn = 0,
            phase = CoronationPhase.GAME_OVER,
            scores = listOf(10, 10, 5),
            tieBreaker = true,
        ).copy(isTieBreaker = true, activeSeats = listOf(0, 1))
        assertEquals(listOf(0, 1), base.leaders)
        assertTrue(rules.summary(base).contains("tied on 10"))
        val decided = base.copy(scores = listOf(10, 12, 5))
        assertEquals(listOf(0), decided.leaders)
        assertTrue(rules.summary(decided).startsWith("Seat 0 wins"))
    }

    @Test
    fun `a tie-breaker cannot be dealt without a tie`() {
        val state = stage(
            players = 2,
            hands = emptyMap(),
            turn = 0,
            phase = CoronationPhase.ROUND_OVER,
            scores = listOf(3, 9),
            tieBreaker = true,
        )
        assertThrows(IllegalStateException::class.java) { rules.nextRound(state) }
        val off = state.copy(scores = listOf(5, 5), options = state.options.copy(tieBreakerRound = false))
        assertThrows(IllegalStateException::class.java) { rules.nextRound(off) }
    }

    // -----------------------------------------------------------------------
    // Hidden information
    // -----------------------------------------------------------------------

    @Test
    fun `a view hides other hands and the stock but not the table`() {
        val d = Dealer()
        var state = stage(
            players = 3,
            hands = mapOf(0 to winningHand(d), 1 to deadHand(d), 2 to deadHand(d)),
            turn = 0,
            drawPile = d.cards("4S 6D"),
            discardPile = d.cards("8H"),
        )
        val before = rules.viewFor(state, 1)
        assertEquals(emptyList<CoronationCard>(), before.hands[0])
        assertEquals(state.hands[1], before.hands[1])
        assertEquals(emptyList<CoronationCard>(), before.hands[2])
        assertEquals(state.handCounts, before.handCounts)
        assertEquals(emptyList<CoronationCard>(), before.drawPile)
        assertEquals(2, before.drawPileCount)
        assertEquals(state.discardPile, before.discardPile)

        state = rules.applyMove(state, 0, rules.legalMoves(state, 0).filterIsInstance<GoOut>().first())
        val during = rules.viewFor(state, 2)
        assertEquals("what was laid down is public", state.laidMelds[0], during.laidMelds[0])
        assertEquals(emptyList<CoronationCard>(), during.hands[1])
        assertEquals(state.hands[2], during.hands[2])
    }

    @Test
    fun `scoring is visible to everyone once the round is over`() {
        val d = Dealer()
        var state = stage(
            players = 2,
            hands = mapOf(0 to winningHand(d), 1 to deadHand(d)),
            turn = 0,
            drawPile = d.cards("8S 9H"),
            discardPile = d.cards("8C"),
        )
        state = rules.applyMove(state, 0, rules.legalMoves(state, 0).filterIsInstance<GoOut>().first())
        state = rules.applyMove(state, 1, DrawStock)
        state = rules.applyMove(state, 1, rules.legalMoves(state, 1).first())
        assertEquals(CoronationPhase.GAME_OVER, state.phase)
        val view = rules.viewFor(state, 0)
        assertEquals(state.laidMelds, view.laidMelds)
        assertEquals(state.unusedCards, view.unusedCards)
        assertEquals(state.roundScores, view.roundScores)
    }

    // -----------------------------------------------------------------------
    // Tie-breaker
    // -----------------------------------------------------------------------

    @Test
    fun `a shared lowest score plays a six card round for only the tied seats`() {
        val state = stage(
            players = 3,
            hands = emptyMap(),
            turn = 0,
            phase = CoronationPhase.ROUND_OVER,
            scores = listOf(40, 40, 55),
            tieBreaker = true,
        )
        val next = rules.nextRound(state)
        assertTrue(next.isTieBreaker)
        assertEquals(listOf(0, 1), next.activeSeats)
        assertEquals(6, next.cardsDealt)
        assertEquals(SIX, next.wildRank)
        assertEquals(6, next.hands[0].size)
        assertEquals(6, next.hands[1].size)
        assertEquals(emptyList<CoronationCard>(), next.hands[2])
        assertTrue("an out seat is never on turn", next.turn in next.activeSeats)
        assertEquals(listOf(40, 40, 55), next.scores)
        assertEquals(CoronationPhase.PLAYING, next.phase)
    }

    @Test
    fun `the last round ends the game, or goes to a tie-breaker when asked`() {
        fun finalRound(tieBreaker: Boolean, scores: List<Int>): CoronationState {
            val d = Dealer()
            var state = stage(
                players = 2,
                hands = mapOf(0 to winningHand(d), 1 to deadHand(d)),
                turn = 0,
                drawPile = d.cards("8S 9H"),
                discardPile = d.cards("8C"),
                scores = scores,
                tieBreaker = tieBreaker,
            )
            state = rules.applyMove(state, 0, rules.legalMoves(state, 0).filterIsInstance<GoOut>().first())
            state = rules.applyMove(state, 1, DrawStock)
            return rules.applyMove(state, 1, rules.legalMoves(state, 1).first())
        }

        val probe = finalRound(false, listOf(0, 0))
        val gap = probe.roundScores[1]
        // Seat 0 starts that far behind, so both finish on the same total.
        val tied = listOf(gap, 0)

        val off = finalRound(false, tied)
        assertEquals(listOf(gap, gap), off.scores)
        assertEquals(CoronationPhase.GAME_OVER, off.phase)
        assertTrue(rules.isFinished(off))

        val on = finalRound(true, tied)
        assertEquals(CoronationPhase.ROUND_OVER, on.phase)
        assertFalse(rules.isFinished(on))
        val breaker = rules.nextRound(on)
        assertTrue(breaker.isTieBreaker)
        assertEquals(listOf(0, 1), breaker.activeSeats)

        // An outright winner needs no tie-breaker even when it is on.
        val clear = finalRound(true, listOf(0, 0))
        assertEquals(CoronationPhase.GAME_OVER, clear.phase)
    }

    @Test
    fun `a tie-breaker round ends the game and its points count`() {
        val d = Dealer()
        val base = stage(
            players = 2,
            hands = emptyMap(),
            turn = 0,
            phase = CoronationPhase.ROUND_OVER,
            scores = listOf(10, 10),
            tieBreaker = true,
        )
        var state = rules.nextRound(base)
        // Strip the deal down to something known: six cards each, wild sixes.
        val mine = d.cards("3H 4H 5H 9C 9D 9S 10T")
        val theirs = d.cards("3S 5C 7D 8T JH QH")
        state = state.copy(
            hands = listOf(mine, theirs),
            handCounts = listOf(mine.size, theirs.size),
            turn = 0,
            turnStep = CoronationTurnStep.DISCARD,
            discardPile = d.cards("KC"),
            drawPile = d.cards("4C"),
            drawPileCount = 1,
        )
        val goOut = rules.legalMoves(state, 0).filterIsInstance<GoOut>().first()
        state = rules.applyMove(state, 0, goOut)
        state = rules.applyMove(state, 1, DrawStock)
        state = rules.applyMove(state, 1, rules.legalMoves(state, 1).first())
        assertEquals(CoronationPhase.GAME_OVER, state.phase)
        assertEquals(10, state.scores[0])
        assertTrue(state.scores[1] > 10)
        assertEquals(listOf(0), state.leaders)
        assertTrue(rules.summary(state).startsWith("Seat 0 wins"))
    }

    // -----------------------------------------------------------------------
    // Whole games
    // -----------------------------------------------------------------------

    @Test
    fun `a full eleven round game plays to the end`() {
        val cfg = config(players = 4, seed = 31)
        val ai = CoronationAi(AiProfiles(cfg))
        var state = rules.initialState(cfg)
        var rounds = 1
        var moves = 0
        while (!rules.isFinished(state)) {
            if (state.phase == CoronationPhase.ROUND_OVER) {
                state = rules.nextRound(state)
                rounds++
                continue
            }
            val seat = rules.currentSeat(state)!!
            val legal = rules.legalMoves(state, seat)
            val move = ai.chooseMove(state, seat, legal)
            assertTrue(rules.isLegalMove(state, seat, move))
            state = rules.applyMove(state, seat, move)
            check(++moves < 20_000) { "game did not finish" }
        }
        assertEquals(11, rounds)
        assertEquals(11, state.roundHistory.size)
        assertEquals(state.scores, state.roundHistory.reduce { a, b -> a.zip(b) { x, y -> x + y } })
        assertEquals(CoronationPhase.GAME_OVER, state.phase)
    }

    @Test
    fun `a state survives encoding and decoding`() {
        val state = rules.initialState(config(players = 5))
        val again = rules.decodeState(rules.encodeState(state))
        assertEquals(state, again)
        val move = GoOut(3, listOf(run(CoronationRules.doubleDeck().take(3))))
        assertEquals(move, rules.decodeMove(rules.encodeMove(move)))
        assertEquals(DrawStock, rules.decodeMove(rules.encodeMove(DrawStock)))
    }
}
