package org.prolibertate.games.game.cribbage

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Decks
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import kotlin.math.abs
import kotlin.random.Random

/**
 * A cribbage opponent that counts rather than guesses.
 *
 * The lay-away is the decision that decides most hands, so it is the one part
 * that is worked out exactly: every way of keeping four is scored against all
 * forty-six cards that could still be cut, and the average is compared. What
 * goes to the crib is then valued separately and added or subtracted depending
 * on whose crib it is — the same two cards are a gift to your own crib and a
 * present to the other side's.
 *
 * The play is a heuristic: take the points on offer, and try not to leave the
 * count where a ten-card collects fifteen or thirty-one.
 *
 * Per seat, from [profiles]: Easy settles for a worse lay-away or card now and
 * then; Hard also samples the crib (what the unseen cards might add to it) and
 * weighs what a reply could score off each card it plays. Boldness trades the
 * two counts-to-avoid and crib ownership; spite weighs the other side's crib.
 */
class CribbageAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<CribbageState, CribbageMove> {

    override fun chooseMove(
        state: CribbageState,
        seat: Int,
        legal: List<CribbageMove>,
    ): CribbageMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val layAways = legal.filterIsInstance<LayAway>()
        if (layAways.isNotEmpty()) return chooseLayAway(state, seat, layAways, profile)
        val pegs = legal.filterIsInstance<PegCard>()
        if (pegs.isNotEmpty()) return choosePeg(state, seat, pegs, profile)
        return legal.first()
    }

    private fun chooseLayAway(
        state: CribbageState,
        seat: Int,
        choices: List<LayAway>,
        profile: AiProfile,
    ): LayAway {
        val hand = state.hands[seat]
        val held = hand.toSet()
        val unseen = Decks.standard52().filter { it !in held }
        // A partner's crib is your crib. That is the whole of four-handed play.
        val ownCrib = state.options.teamOf(seat) == state.options.teamOf(state.dealer)
        val boldness = profile.style.boldness
        // Bold seats back their own crib; careful ones fear the other side's.
        val cribSign = if (ownCrib) {
            1.0 + 0.25 * boldness
        } else {
            -(1.0 - 0.25 * boldness + 0.3 * profile.style.spite)
        }
        val trials = if (profile.level == AiLevel.HARD) sampleCribs(hand, unseen, state.options) else null

        val scored = choices.map { choice ->
            val given = choice.cards.toSet()
            val keep = hand.filter { it !in given }
            val expected = unseen.sumOf { starter ->
                CribbageScoring.show(keep, starter, isCrib = false).sumOf { it.points }
            }.toDouble() / unseen.size
            val crib = if (trials != null) {
                // Heuristic and sampled estimates agree on direction; averaging
                // them smooths the sampling noise without losing the structure.
                (sampledCribValue(choice.cards, trials) + cribValue(choice.cards)) / 2.0
            } else {
                cribValue(choice.cards)
            }
            choice to expected + crib * cribSign
        }
        // Stable sort: ties resolve to the first choice, as maxByOrNull did.
        val ranked = scored.sortedByDescending { it.second }.map { it.first }
        return profile.pick(ranked)
    }

    /** Sets of unseen cards a crib might receive, plus a cut, for Hard to average over. */
    private fun sampleCribs(
        hand: List<Card>,
        unseen: List<Card>,
        options: CribbageOptions,
    ): List<List<Card>> {
        val random = Random(hand.sumOf { it.rank.ordinal * 4 + it.suit.ordinal }.toLong())
        // Whatever the crib is short of after our own cards, plus the cut.
        val others = (CRIB_SIZE - options.layAwaySize).coerceAtLeast(0)
        return List(CRIB_SAMPLES) {
            val picked = LinkedHashSet<Card>()
            while (picked.size < others + 1) picked += unseen[random.nextInt(unseen.size)]
            picked.toList()
        }
    }

    private fun sampledCribValue(given: List<Card>, trials: List<List<Card>>): Double {
        var total = 0
        for (trial in trials) {
            val starter = trial.last()
            val crib = given + trial.dropLast(1)
            total += CribbageScoring.show(crib, starter, isCrib = true).sumOf { it.points }
        }
        return total.toDouble() / trials.size
    }

    /**
     * Roughly what a lay-away is worth to whoever owns the crib.
     *
     * A five is the card of the game — every one of the sixteen ten-cards makes
     * fifteen with it — so it is never given away cheaply, and a pair or a
     * fifteen laid away together is two points the crib scores whatever is cut.
     */
    private fun cribValue(cards: List<Card>): Double {
        var value = cards.sumOf { card ->
            when (card.rank) {
                Rank.FIVE -> 2.0
                Rank.JACK -> 0.6
                Rank.TWO, Rank.THREE -> 0.3
                Rank.ACE, Rank.QUEEN, Rank.KING -> 0.1
                else -> 0.0
            }
        }
        if (cards.size == 2) {
            val first = cards[0]
            val second = cards[1]
            if (first.rank == second.rank) value += 2.0
            if (pipValue(first) + pipValue(second) == 15) value += 2.0
            when (abs(runOrder(first) - runOrder(second))) {
                1 -> value += 1.0
                2 -> value += 0.5
            }
        }
        return value
    }

    private fun choosePeg(
        state: CribbageState,
        seat: Int,
        choices: List<PegCard>,
        profile: AiProfile,
    ): PegCard {
        val count = state.count
        val onTheTable = state.series.map { it.card }
        val boldness = profile.style.boldness
        // Bold seats risk leaving five or twenty-one; careful ones really avoid it.
        val countPenalty = 3.0 - boldness * 1.5
        val leadFivePenalty = 4.0 - boldness * 2.0
        val hard = profile.level == AiLevel.HARD
        // Cards a reply could come from: nothing this seat holds, has seen played or was cut.
        val unseen = if (hard) {
            val known = (state.remaining(seat) + state.played.map { it.card } + listOfNotNull(state.starter)).toSet()
            Decks.standard52().filter { it !in known && it !in state.hands[seat] }
        } else {
            emptyList()
        }

        val scored = choices.map { choice ->
            val points = CribbageScoring.peg(onTheTable + choice.card).sumOf { it.points }
            val after = count + pipValue(choice.card)
            var value = points * 10.0
            // Five and twenty-one are the two counts to avoid leaving: any of
            // the sixteen ten-cards takes fifteen or thirty-one off them.
            if (after == 5 || after == 21) value -= countPenalty
            // Leading a five is the same present, offered first.
            if (count == 0 && choice.card.rank == Rank.FIVE) value -= leadFivePenalty
            // Big cards early. Low ones are what let you keep playing at the
            // awkward end of a series, where the last card is worth a point.
            value += pipValue(choice.card) * 0.1
            if (hard && unseen.isNotEmpty() && after < CRIBBAGE_LIMIT) {
                value -= replyThreat(onTheTable + choice.card, after, unseen) * 8.0
            }
            choice to value
        }
        val ranked = scored.sortedByDescending { it.second }.map { it.first }
        return profile.pick(ranked)
    }

    /** Average points a reply scores off [series], over the cards still unseen. */
    private fun replyThreat(series: List<Card>, after: Int, unseen: List<Card>): Double {
        var total = 0
        var playable = 0
        for (card in unseen) {
            if (after + pipValue(card) > CRIBBAGE_LIMIT) continue
            playable++
            total += CribbageScoring.peg(series + card).sumOf { it.points }
        }
        // Nothing playable is a go for them, worth a point to whoever last played.
        return if (playable == 0) 0.0 else total.toDouble() / unseen.size
    }

    private companion object {
        const val CRIB_SIZE = 4
        const val CRIB_SAMPLES = 60
    }
}
