package org.prolibertate.games.game.president

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi

/**
 * A President opponent whose strength and temperament come from the seat's profile.
 *
 * MEDIUM (the default) sheds low cards early, spends the cheapest set that takes
 * the pile, and holds twos back for when they are worth something. It does not
 * count cards.
 *
 * EASY spends high cards freely when leading and sometimes plays a worse set or
 * passes when it should have played. HARD reads the round's log to count which
 * ranks are still out, leads so that its remaining hand is unbeatable, blocks an
 * opponent who is about to go out, and keeps its high cards back when a cheap
 * pile is not worth them.
 */
class PresidentAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<PresidentState, PresidentMove> {

    override fun chooseMove(
        state: PresidentState,
        seat: Int,
        legal: List<PresidentMove>,
    ): PresidentMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val plays = legal.filterIsInstance<PlayCards>()
        if (plays.isEmpty()) return legal.first()

        val move: PresidentMove = when (profile.level) {
            AiLevel.MEDIUM -> standard(state, seat, plays, legal, hoardAbove = HOARD_ABOVE)
            AiLevel.EASY -> easy(state, seat, plays, legal, profile)
            AiLevel.HARD -> hard(state, seat, plays, legal, profile)
        }
        return if (move in legal) move else legal.first()
    }

    private fun standard(
        state: PresidentState,
        seat: Int,
        plays: List<PlayCards>,
        legal: List<PresidentMove>,
        hoardAbove: Int,
    ): PresidentMove =
        if (state.setSize == 0) {
            leadRanking(state, seat, plays, hoardAbove).first()
        } else {
            chooseFollow(state, plays, legal)
        }

    // -----------------------------------------------------------------------
    // Standard plan
    // -----------------------------------------------------------------------

    /**
     * Leading is a chance to shed. Prefer the biggest set of the lowest rank,
     * which clears junk fastest without spending anything valuable.
     */
    private fun leadRanking(
        state: PresidentState,
        seat: Int,
        plays: List<PlayCards>,
        hoardAbove: Int,
    ): List<PlayCards> {
        val endgame = state.hands[seat].size <= 4
        val candidates = plays.filter { play ->
            endgame || presidentRank(play.cards.first()) <= hoardAbove
        }.ifEmpty { plays }

        return candidates.sortedWith(
            compareBy<PlayCards>(
                { presidentRank(it.cards.first()) },
                { -it.cards.size },
            ),
        )
    }

    /**
     * Following costs something, so take the pile with the cheapest set that
     * does it — and don't break up a two unless nothing else works.
     */
    private fun chooseFollow(
        state: PresidentState,
        plays: List<PlayCards>,
        legal: List<PresidentMove>,
    ): PresidentMove {
        val withoutTwos = plays.filter { play -> play.cards.none { isTwo(it) } }
        val pool = withoutTwos.ifEmpty { plays }

        val cheapest = pool.minByOrNull { presidentRank(it.cards.first()) } ?: plays.first()

        // Spending a two to take a single low card is a waste while there is
        // still a game left to play.
        val spendingTwo = cheapest.cards.any { isTwo(it) }
        val worthIt = state.setRank >= 13 || state.pile.size >= 4
        if (spendingTwo && !worthIt && legal.contains(PassTurn)) return PassTurn

        return cheapest
    }

    // -----------------------------------------------------------------------
    // Easy
    // -----------------------------------------------------------------------

    private fun easy(
        state: PresidentState,
        seat: Int,
        plays: List<PlayCards>,
        legal: List<PresidentMove>,
        profile: AiProfile,
    ): PresidentMove {
        if (state.setSize == 0) {
            // Never hoards: leads aces and twos as readily as anything else.
            return profile.pick(leadRanking(state, seat, plays, hoardAbove = 99))
        }
        val best = chooseFollow(state, plays, legal)
        val alternatives = plays.sortedBy { presidentRank(it.cards.first()) }
        val ranked = buildList<PresidentMove> {
            add(best)
            addAll(alternatives.filter { it != best })
            if (PassTurn in legal && best != PassTurn) add(PassTurn)
        }
        return profile.pick(ranked)
    }

    // -----------------------------------------------------------------------
    // Hard
    // -----------------------------------------------------------------------

    /** Ranks still unaccounted for: not in this seat's hand and not played yet this round. */
    private class Counts(state: PresidentState, seat: Int) {
        private val unseen = HashMap<Int, Int>()

        init {
            for (rank in 3..15) unseen[rank] = 4
            state.hands[seat].forEach { dec(presidentRank(it)) }
            val log = state.log
            val start = log.indexOfLast { ROUND_MARK.matches(it) } + 1
            for (i in start until log.size) {
                val line = log[i]
                val at = line.indexOf(" plays ")
                if (!line.startsWith("Seat ") || at < 0) continue
                line.substring(at + " plays ".length).removeSuffix(".").split(' ').forEach { token ->
                    LABELS[token]?.let { dec(presidentRank(it)) }
                }
            }
        }

        private fun dec(rank: Int) {
            unseen[rank] = maxOf(0, (unseen[rank] ?: 0) - 1)
        }

        fun of(rank: Int): Int = unseen[rank] ?: 0

        /** Could an opponent still hold a set of [size] that beats a set of [size] at [rank]? */
        fun beatable(rank: Int, size: Int, options: PresidentOptions): Boolean {
            if (options.twosClear && rank != 15 && of(15) >= size) return true
            if (options.fourOfAKindBomb && size == 4 && (3..15).any { it != rank && of(it) == 4 }) return true
            return (rank + 1..15).any { of(it) >= size }
        }
    }

    private fun hard(
        state: PresidentState,
        seat: Int,
        plays: List<PlayCards>,
        legal: List<PresidentMove>,
        profile: AiProfile,
    ): PresidentMove {
        val hand = state.hands[seat]
        // Going out beats any plan.
        plays.firstOrNull { it.cards.size == hand.size }?.let { return it }

        val counts = Counts(state, seat)
        val others = (0 until state.options.playerCount).filter { it != seat && !state.isOut(it) }
        return if (state.setSize == 0) {
            hardLead(state, seat, plays, counts, others, profile)
        } else {
            hardFollow(state, seat, plays, legal, counts, others, profile)
        }
    }

    /** An opponent who could empty their hand with a set the size of the one on top, or is the score leader close to out. */
    private fun outThreat(
        state: PresidentState,
        seat: Int,
        others: List<Int>,
        profile: AiProfile,
    ): Boolean {
        if (others.any { state.handCounts[it] <= maxOf(1, state.setSize) }) return true
        if (profile.style.spite >= 0.5) {
            val leader = others.maxByOrNull { state.scores[it] }
            if (leader != null && state.handCounts[leader] <= 2) return true
        }
        return false
    }

    private fun hardLead(
        state: PresidentState,
        seat: Int,
        plays: List<PlayCards>,
        counts: Counts,
        others: List<Int>,
        profile: AiProfile,
    ): PresidentMove {
        val hand = state.hands[seat]
        val options = state.options
        val oneCardLeft = others.any { state.handCounts[it] == 1 }

        fun unbeatableAfter(play: PlayCards): Boolean {
            val remaining = hand.toMutableList().also { left -> play.cards.forEach { left.remove(it) } }
            return remaining.groupBy { presidentRank(it) }
                .all { (rank, cards) -> !counts.beatable(rank, cards.size, options) }
        }

        fun key(play: PlayCards): Double {
            val rank = presidentRank(play.cards.first())
            val size = play.cards.size
            var k = rank - 0.9 * size
            if (unbeatableAfter(play)) return k - 50.0
            // Leading aces and twos spends control that is worth more later.
            if (rank >= 14 && hand.size > 4) k += 20.0
            // Somebody is down to one card: a single would let them out if they can beat it.
            if (oneCardLeft && size == 1) k += 10.0 + (15 - rank) * 2.0
            // A bold seat is happier to lead its strong sets early.
            if (rank >= 11) k -= profile.style.boldness * 2.0
            return k
        }
        return plays.minBy { key(it) }
    }

    private fun hardFollow(
        state: PresidentState,
        seat: Int,
        plays: List<PlayCards>,
        legal: List<PresidentMove>,
        counts: Counts,
        others: List<Int>,
        profile: AiProfile,
    ): PresidentMove {
        val hand = state.hands[seat]
        val options = state.options
        val canPass = PassTurn in legal
        val threat = outThreat(state, seat, others, profile)

        val withoutTwos = plays.filter { play -> play.cards.none { isTwo(it) } }
        val pool = withoutTwos.ifEmpty { plays }
        val cheapest = pool.minBy { presidentRank(it.cards.first()) }

        if (threat) {
            // Block them: take the pile with the cheapest set nobody can beat,
            // or failing that the cheapest set there is, twos included.
            val sure = plays.filter { !counts.beatable(presidentRank(it.cards.first()), it.cards.size, options) }
                .minByOrNull { presidentRank(it.cards.first()) }
            return sure ?: plays.minBy { presidentRank(it.cards.first()) }
        }

        val spendingTwo = cheapest.cards.any { isTwo(it) }
        if (spendingTwo) {
            val remaining = hand.toMutableList().also { left -> cheapest.cards.forEach { left.remove(it) } }
            val runOut = remaining.groupBy { presidentRank(it) }
                .all { (rank, cards) -> !counts.beatable(rank, cards.size, options) }
            val worthIt = state.setRank >= 13 || state.pile.size >= 4 || hand.size <= 4 || runOut
            if (!worthIt && canPass) return PassTurn
            return cheapest
        }

        // A cheap pile is not worth a high card while the hand is still big.
        val gap = profile.bolder(6.0, 2.0)
        val cost = presidentRank(cheapest.cards.first()) - state.setRank
        if (canPass && hand.size > 5 && cost > gap && presidentRank(cheapest.cards.first()) >= 12) {
            return PassTurn
        }
        return cheapest
    }

    private companion object {
        const val HOARD_ABOVE = 13
        val ROUND_MARK = Regex("^Round \\d+\\.$")
        val LABELS: Map<String, Card> = Suit.entries.flatMap { suit ->
            Rank.standard.map { Card(it, suit) }
        }.associateBy { it.label }
    }
}
