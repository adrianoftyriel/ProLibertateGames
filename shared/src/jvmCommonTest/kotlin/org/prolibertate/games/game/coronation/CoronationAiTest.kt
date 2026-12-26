package org.prolibertate.games.game.coronation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.coronation.CoronationRank.*
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class CoronationAiTest {

    private val rules = CoronationRules

    private fun table(players: Int, difficulty: AiDifficulty, seed: Long): TableConfig {
        val base = config(players, seed)
        return base.copy(
            aiDifficulty = difficulty,
            seats = (0 until players).map { PlayerSlot(it, "P$it", PlayerKind.AI, it) },
        )
    }

    private fun playOut(cfg: TableConfig): CoronationState {
        val ai = CoronationAi(AiProfiles(cfg))
        var state = rules.initialState(cfg)
        var moves = 0
        var rounds = 1
        while (!rules.isFinished(state)) {
            if (state.phase == CoronationPhase.ROUND_OVER) {
                state = rules.nextRound(state)
                rounds++
                continue
            }
            val seat = requireNotNull(rules.currentSeat(state)) { "no seat on turn in ${state.phase}" }
            val legal = rules.legalMoves(state, seat)
            assertTrue("seat $seat has no move in round ${state.round}", legal.isNotEmpty())
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("illegal $move from seat $seat", rules.isLegalMove(state, seat, move))
            state = rules.applyMove(state, seat, move)
            check(++moves < 60_000) { "game did not finish" }
        }
        assertEquals(11, rounds)
        assertEquals(11, state.roundHistory.size)
        return state
    }

    @Test
    fun `every difficulty plays whole games at every table size`() {
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM)) {
            for (players in 2..7) {
                val end = playOut(table(players, difficulty, seed = 100L + players))
                assertEquals(players, end.scores.size)
                assertTrue(end.scores.all { it >= 0 })
            }
        }
    }

    @Test
    fun `hard plays whole games too`() {
        for (players in listOf(2, 4, 6)) {
            playOut(table(players, AiDifficulty.HARD, seed = 200L + players))
        }
    }

    @Test
    fun `mixed levels share a table`() {
        playOut(table(5, AiDifficulty.MIXED, seed = 9))
    }

    @Test
    fun `it goes out whenever it can`() {
        for (difficulty in AiDifficulty.entries) {
            val d = Dealer()
            val base = rules.initialState(table(2, difficulty, 5))
            val hand = d.cards("3H 4H 5H 6H 7H 8H 9C 10C JC QD QH QS QC 5D")
            val state = base.copy(
                round = 10,
                hands = listOf(hand, d.cards("3H 3S 5C 5D 7T 7H 9S 9C JD JT QH 10C 6D")),
                handCounts = listOf(14, 13),
                turn = 0,
                turnStep = CoronationTurnStep.DISCARD,
            )
            val legal = rules.legalMoves(state, 0)
            val move = CoronationAi(AiProfiles(table(2, difficulty, 5))).chooseMove(state, 0, legal)
            assertTrue("$difficulty should go out, played $move", move is GoOut)
        }
    }

    @Test
    fun `it takes a discard that lets it go out`() {
        val d = Dealer()
        val base = rules.initialState(table(2, AiDifficulty.MEDIUM, 5))
        // 5♦ completes nothing, but the 8♥ completes the run of three through eight.
        val hand = d.cards("3H 4H 5H 6H 7H 9C 10C JC QD QH QS QC 5D")
        val state = base.copy(
            round = 10,
            hands = listOf(hand, d.cards("3H 3S 5C 5D 7T 7H 9S 9C JD JT QH 10C 6D")),
            handCounts = listOf(13, 13),
            turn = 0,
            turnStep = CoronationTurnStep.DRAW,
            discardPile = d.cards("8H"),
        )
        val ai = CoronationAi(AiProfiles(table(2, AiDifficulty.MEDIUM, 5)))
        assertEquals(DrawDiscard, ai.chooseMove(state, 0, rules.legalMoves(state, 0)))
    }

    @Test
    fun `it keeps its wilds when it must discard`() {
        val d = Dealer()
        val base = rules.initialState(table(2, AiDifficulty.MEDIUM, 5))
        // Sevens are wild this round; a wild is dear to keep and dear to hold.
        val hand = d.cards("9H 9S 9C 4D KS 7C")
        val state = base.copy(
            round = 4,
            hands = listOf(hand, d.cards("3H 3S 5C 5D 7T 7H")),
            handCounts = listOf(6, 6),
            turn = 0,
            turnStep = CoronationTurnStep.DISCARD,
        )
        assertEquals(SEVEN, state.wildRank)
        val ai = CoronationAi(AiProfiles(table(2, AiDifficulty.MEDIUM, 5)))
        val move = ai.chooseMove(state, 0, rules.legalMoves(state, 0)) as Discard
        val thrown = hand.first { it.id == move.cardId }
        assertEquals("the king is the card to throw", KING, thrown.rank)
    }

    @Test
    fun `a final turn lays down the layout that leaves the least behind`() {
        val d = Dealer()
        val base = rules.initialState(table(2, AiDifficulty.EASY, 5))
        val hand = d.cards("3H 4H 5H 9C 9D 9S KH 10T")
        val state = base.copy(
            round = 4,
            phase = CoronationPhase.FINAL_TURNS,
            firstOutSeat = 1,
            hands = listOf(hand, emptyList()),
            handCounts = listOf(8, 0),
            turn = 0,
            turnStep = CoronationTurnStep.DISCARD,
        )
        val legal = rules.legalMoves(state, 0)
        val ai = CoronationAi(AiProfiles(table(2, AiDifficulty.EASY, 5)))
        val move = ai.chooseMove(state, 0, legal) as FinishFinalTurn
        val thrown = hand.first { it.id == move.discardCardId }
        assertEquals("the king is the dearest card to be left with", KING, thrown.rank)
        assertEquals(2, move.melds.size)
        assertTrue(rules.isLegalMove(state, 0, move))
    }

    private fun roundFour(d: Dealer, mine: List<CoronationCard>, step: CoronationTurnStep) =
        rules.initialState(table(2, AiDifficulty.MEDIUM, 5)).copy(
            round = 4,
            hands = listOf(mine, d.cards("3S 5D 8C 9H JT QD 4T")),
            handCounts = listOf(mine.size, 7),
            turn = 0,
            turnStep = step,
        )

    @Test
    fun `it throws a natural rather than a wild it cannot use`() {
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.MEDIUM, AiDifficulty.HARD)) {
            val d = Dealer()
            // Sevens are wild; nothing here pairs or runs, so the joker and the
            // seven would both sit unmelded, yet neither is the card to throw.
            val hand = d.cards("JK 7C 3H 9S KD 5C 8D 4S")
            val state = roundFour(d, hand, CoronationTurnStep.DISCARD)
            val ai = CoronationAi(AiProfiles(table(2, difficulty, 5)))
            val move = ai.chooseMove(state, 0, rules.legalMoves(state, 0)) as Discard
            val thrown = hand.first { it.id == move.cardId }
            assertFalse("$difficulty threw $thrown", thrown.isWild(state.wildRank))
        }
    }

    @Test
    fun `it does not pick up an unusable wild on a final turn`() {
        val d = Dealer()
        val hand = d.cards("3H 9S KD 5C 8D 4S 6H")
        val state = roundFour(d, hand, CoronationTurnStep.DRAW).copy(
            phase = CoronationPhase.FINAL_TURNS,
            firstOutSeat = 1,
            discardPile = d.cards("8S") + d.cards("JK"),
            drawPile = d.cards("KC"),
            drawPileCount = 1,
        )
        for (difficulty in AiDifficulty.entries) {
            val ai = CoronationAi(AiProfiles(table(2, difficulty, 5)))
            assertEquals("$difficulty", DrawStock, ai.chooseMove(state, 0, rules.legalMoves(state, 0)))
        }
    }

    @Test
    fun `going out it keeps the wild out of the next hand when a natural will do`() {
        for (difficulty in AiDifficulty.entries) {
            val d = Dealer()
            val base = rules.initialState(table(2, difficulty, 5))
            val hand = d.cards("3H 4H 5H 6H 7H 8H 9C 10C JC QD QH QS QC JK")
            val state = base.copy(
                round = 10,
                hands = listOf(hand, d.cards("3H 3S 5C 5D 7T 7H 9S 9C JD JT QH 10C 6D")),
                handCounts = listOf(14, 13),
                turn = 0,
                turnStep = CoronationTurnStep.DISCARD,
            )
            val legal = rules.legalMoves(state, 0)
            assertTrue("the joker is a legal discard", legal.filterIsInstance<GoOut>().any { go ->
                hand.first { it.id == go.discardCardId }.isJoker
            })
            val move = CoronationAi(AiProfiles(table(2, difficulty, 5))).chooseMove(state, 0, legal) as GoOut
            assertFalse("$difficulty threw away the joker", hand.first { it.id == move.discardCardId }.isWild(state.wildRank))
        }
    }

    @Test
    fun `whole games are not stalled by wilds being passed back and forth`() {
        var called = 0
        for (difficulty in listOf(AiDifficulty.MEDIUM, AiDifficulty.HARD)) {
            for (players in listOf(2, 4)) {
                repeat(5) { game ->
                    val end = playOut(table(players, difficulty, seed = 500L + game * 13 + players))
                    called += end.log.count { it.startsWith("The round is called") }
                }
            }
        }
        assertEquals("rounds that had to be called", 0, called)
    }

    @Test
    fun `it never takes a discard only to throw the same card back`() {
        val cases = listOf(
            AiDifficulty.MEDIUM to 11347L,
            AiDifficulty.HARD to 21051L,
            AiDifficulty.HARD to 21273L,
        )
        for ((difficulty, seed) in cases) {
            val cfg = table(2, difficulty, seed)
            val ai = CoronationAi(AiProfiles(cfg))
            var state = rules.initialState(cfg)
            var rounds = 1
            var moves = 0
            var takenId: Int? = null
            while (!rules.isFinished(state)) {
                if (state.phase == CoronationPhase.ROUND_OVER) {
                    state = rules.nextRound(state)
                    rounds++
                    continue
                }
                val seat = rules.currentSeat(state)!!
                val move = ai.chooseMove(state, seat, rules.legalMoves(state, seat))
                if (move == DrawDiscard) takenId = state.discardPile.last().id
                if (move is Discard) {
                    assertTrue(
                        "$difficulty seed $seed round ${state.round + 1}: took and threw back the same card",
                        move.cardId != takenId,
                    )
                }
                if (move !is DrawDiscard && move !is DrawStock) takenId = null
                state = rules.applyMove(state, seat, move)
                check(++moves < 60_000) { "game did not finish" }
            }
            assertEquals(11, rounds)
            assertEquals("$difficulty seed $seed", 0, state.log.count { it.startsWith("The round is called") })
        }
    }
}
