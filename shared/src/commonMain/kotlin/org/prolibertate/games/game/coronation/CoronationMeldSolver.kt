package org.prolibertate.games.game.coronation

import kotlin.math.max
import kotlin.math.min

/** The best way to lay a set of cards down, and what that leaves in the hand. */
data class MeldSolution(
    val melds: List<CoronationMeld>,
    val unusedCards: List<CoronationCard>,
    val deadwoodPoints: Int,
) {
    val meldedCount: Int get() = melds.sumOf { it.cards.size }
}

/** What a hand looks like after throwing [card] away. */
data class DiscardEvaluation(val card: CoronationCard, val solution: MeldSolution)

/**
 * Meld validation and an exact optimal partition of a hand into books and runs.
 *
 * Wilds are interchangeable inside a meld, so the only choices that matter are
 * which natural cards group together and how many wilds each group borrows. The
 * solver memoises over the set of naturals still to place and the number of
 * wilds already spent. It spends wilds in descending point order — jokers before
 * the rotating wild — which is optimal because a wild left over costs its own
 * points, so the dearest ones are always the best to hide in a meld.
 */
object CoronationMeldSolver {

    const val MIN_MELD = 3
    const val MAX_RUN = 11

    // -----------------------------------------------------------------------
    // Validation
    // -----------------------------------------------------------------------

    fun isValidBook(cards: List<CoronationCard>, wildRank: CoronationRank): Boolean {
        if (cards.size < MIN_MELD || hasDuplicateIds(cards)) return false
        return cards.filter { !it.isWild(wildRank) }.map { it.rank }.distinct().size <= 1
    }

    fun isValidRun(cards: List<CoronationCard>, wildRank: CoronationRank): Boolean {
        if (cards.size !in MIN_MELD..MAX_RUN || hasDuplicateIds(cards)) return false
        val naturals = cards.filter { !it.isWild(wildRank) }
        if (naturals.isEmpty()) return true
        if (naturals.any { it.suit == null }) return false
        if (naturals.map { it.suit }.distinct().size != 1) return false
        val ranks = naturals.map { it.rank.value }
        if (ranks.distinct().size != ranks.size) return false
        val span = ranks.max() - ranks.min() + 1
        return span <= cards.size
    }

    private fun hasDuplicateIds(cards: List<CoronationCard>): Boolean =
        cards.map { it.id }.distinct().size != cards.size

    fun isValidMeld(meld: CoronationMeld, wildRank: CoronationRank): Boolean = when (meld.type) {
        CoronationMeldType.BOOK -> isValidBook(meld.cards, wildRank)
        CoronationMeldType.RUN -> isValidRun(meld.cards, wildRank)
    }

    /**
     * Whether [melds] are all valid, share no card, and are made only of cards
     * in [availableCards]. Cards are matched by id and by value, so a card the
     * hand does not hold cannot be smuggled in.
     */
    fun validateDisjointMelds(
        melds: List<CoronationMeld>,
        availableCards: List<CoronationCard>,
        wildRank: CoronationRank,
    ): Boolean {
        val available = availableCards.associateBy { it.id }
        val used = HashSet<Int>()
        for (meld in melds) {
            if (!isValidMeld(meld, wildRank)) return false
            for (card in meld.cards) {
                if (available[card.id] != card) return false
                if (!used.add(card.id)) return false
            }
        }
        return true
    }

    // -----------------------------------------------------------------------
    // Solving
    // -----------------------------------------------------------------------

    fun solveBestMelds(cards: List<CoronationCard>, wildRank: CoronationRank): MeldSolution {
        if (cards.isEmpty()) return MeldSolution(emptyList(), emptyList(), 0)
        val wilds = cards.filter { it.isWild(wildRank) }
            .sortedWith(compareByDescending<CoronationCard> { it.points(wildRank) }.thenBy { it.id })
        val naturals = cards.filter { !it.isWild(wildRank) }
            .sortedWith(compareBy<CoronationCard> { it.suit?.ordinal ?: -1 }.thenBy { it.rank.value }.thenBy { it.id })
        return Search(naturals, wilds, wildRank).solve()
    }

    /**
     * For every card in [hand], the best layout of the hand without it, best
     * first. This is every discard a player could make, scored exactly.
     */
    fun findBestDiscardOptions(
        hand: List<CoronationCard>,
        wildRank: CoronationRank,
    ): List<DiscardEvaluation> = hand
        .map { card -> DiscardEvaluation(card, solveBestMelds(hand.filter { it.id != card.id }, wildRank)) }
        .sortedWith(
            compareBy<DiscardEvaluation> { it.solution.deadwoodPoints }
                .thenByDescending { it.solution.meldedCount },
        )

    private class Candidate(val mask: Int, val wilds: Int, val capacity: Int, val book: Boolean)

    private class Search(
        private val naturals: List<CoronationCard>,
        private val wilds: List<CoronationCard>,
        private val wildRank: CoronationRank,
    ) {
        private val n = naturals.size
        private val w = wilds.size
        private val width = w + 1

        /** Points of the wilds from index k on: what is left if only the first k are used. */
        private val wildSuffix = IntArray(w + 1).also { suffix ->
            for (k in w - 1 downTo 0) suffix[k] = suffix[k + 1] + wilds[k].points(wildRank)
        }
        private val naturalPoints = IntArray(n) { naturals[it].points(wildRank) }

        private val byLow: Array<ArrayList<Candidate>> = Array(n) { ArrayList() }

        private val cost = IntArray((1 shl n) * width * width) { UNSET }
        private val choice = IntArray(cost.size)

        init {
            buildCandidates()
        }

        /** Every group of naturals that is, or can become with wilds, a book or a run. */
        private fun buildCandidates() {
            val size = 1 shl n
            val sameRank = BooleanArray(size)
            val distinctSameSuit = BooleanArray(size)
            val rankBits = IntArray(size)
            for (mask in 1 until size) {
                val low = mask.countTrailingZeroBits()
                val rest = mask and (mask - 1)
                val card = naturals[low]
                if (rest == 0) {
                    sameRank[mask] = true
                    distinctSameSuit[mask] = true
                    rankBits[mask] = 1 shl card.rank.value
                    if (w >= MIN_MELD - 1) {
                        byLow[low] += Candidate(mask, MIN_MELD - 1, Int.MAX_VALUE, book = true)
                    }
                    continue
                }
                val other = naturals[rest.countTrailingZeroBits()]
                sameRank[mask] = sameRank[rest] && card.rank == other.rank
                val bit = 1 shl card.rank.value
                distinctSameSuit[mask] = distinctSameSuit[rest] && card.suit == other.suit &&
                    (rankBits[rest] and bit) == 0
                rankBits[mask] = rankBits[rest] or bit

                val count = mask.countOneBits()
                if (sameRank[mask]) {
                    val need = max(0, MIN_MELD - count)
                    if (need <= w) byLow[low] += Candidate(mask, need, Int.MAX_VALUE, book = true)
                } else if (distinctSameSuit[mask]) {
                    val lowest = rankBits[mask].countTrailingZeroBits()
                    val highest = 31 - rankBits[mask].countLeadingZeroBits()
                    val length = max(MIN_MELD, highest - lowest + 1)
                    val need = length - count
                    if (length <= MAX_RUN && need <= w) {
                        byLow[low] += Candidate(mask, need, MAX_RUN - length, book = false)
                    }
                }
            }
        }

        private fun key(mask: Int, used: Int, capacity: Int): Int = (mask * width + used) * width + capacity

        private fun capacityAfter(current: Int, candidate: Candidate): Int =
            if (candidate.book) w else min(w, current + candidate.capacity)

        /** The cost of the wilds still in hand once every natural is decided. */
        private fun terminal(used: Int, capacity: Int): Int = terminalChoice(used, capacity).second

        private fun terminalChoice(used: Int, capacity: Int): Pair<Int, Int> {
            val left = w - used
            var bestAbsorb = 0
            var best = Int.MAX_VALUE
            for (absorb in 0..min(left, capacity)) {
                val rest = left - absorb
                val value = when {
                    rest == 0 -> 0
                    rest >= MIN_MELD -> wildMeldCount(rest)
                    else -> wildSuffix[used + absorb] * POINT + rest * CARD
                }
                if (value < best) {
                    best = value
                    bestAbsorb = absorb
                }
            }
            return bestAbsorb to best
        }

        /** Pure wilds always go down as one book, which has no length limit. */
        private fun wildMeldCount(@Suppress("UNUSED_PARAMETER") count: Int): Int = 1

        private fun search(mask: Int, used: Int, capacity: Int): Int {
            if (mask == 0) return terminal(used, capacity)
            val k = key(mask, used, capacity)
            if (cost[k] != UNSET) return cost[k]

            val low = mask.countTrailingZeroBits()
            var best = naturalPoints[low] * POINT + CARD + search(mask and (mask - 1), used, capacity)
            var chosen = DEAD
            val candidates = byLow[low]
            for (index in candidates.indices) {
                val c = candidates[index]
                if (c.mask and mask.inv() != 0 || used + c.wilds > w) continue
                val value = 1 + search(mask xor c.mask, used + c.wilds, capacityAfter(capacity, c))
                if (value < best) {
                    best = value
                    chosen = index
                }
            }
            cost[k] = best
            choice[k] = chosen
            return best
        }

        fun solve(): MeldSolution {
            val full = (1 shl n) - 1
            search(full, 0, 0)

            class Placed(val candidate: Candidate, val wilds: MutableList<CoronationCard>)

            val placed = ArrayList<Placed>()
            val unused = ArrayList<CoronationCard>()
            var mask = full
            var used = 0
            var capacity = 0
            var nextWild = 0
            while (mask != 0) {
                search(mask, used, capacity)
                val low = mask.countTrailingZeroBits()
                val picked = choice[key(mask, used, capacity)]
                if (picked == DEAD) {
                    unused += naturals[low]
                    mask = mask and (mask - 1)
                } else {
                    val c = byLow[low][picked]
                    placed += Placed(c, wilds.subList(nextWild, nextWild + c.wilds).toMutableList())
                    nextWild += c.wilds
                    used += c.wilds
                    capacity = capacityAfter(capacity, c)
                    mask = mask xor c.mask
                }
            }

            // Wilds still in hand: first hidden in existing melds, then melded
            // among themselves, and whatever is left over stays in the hand.
            val (absorb, _) = terminalChoice(used, capacity)
            var spare = absorb
            val hosts = placed.sortedByDescending { it.candidate.book }
            for (host in hosts) {
                if (spare == 0) break
                val room = if (host.candidate.book) spare else min(spare, host.candidate.capacity)
                host.wilds += wilds.subList(nextWild, nextWild + room)
                nextWild += room
                spare -= room
            }
            val extraMelds = ArrayList<CoronationMeld>()
            val rest = w - nextWild
            if (rest >= MIN_MELD) {
                extraMelds += CoronationMeld(CoronationMeldType.BOOK, wilds.subList(nextWild, w).toList())
                nextWild = w
            }
            unused += wilds.subList(nextWild, w)

            val melds = placed.map { host ->
                val group = host.candidate.mask.let { bits ->
                    (0 until n).filter { bits and (1 shl it) != 0 }.map { naturals[it] }
                }
                if (host.candidate.book) {
                    CoronationMeld(CoronationMeldType.BOOK, group + host.wilds)
                } else {
                    CoronationMeld(CoronationMeldType.RUN, arrangeRun(group, host.wilds))
                }
            } + extraMelds

            val leftovers = unused.sortedWith(
                compareByDescending<CoronationCard> { it.points(wildRank) }.thenBy { it.id },
            )
            return MeldSolution(melds, leftovers, leftovers.sumOf { it.points(wildRank) })
        }

        /**
         * Lays a run out in order, with wilds standing in for the ranks
         * between the naturals and the rest piled on above them — or below
         * once the king is reached.
         */
        private fun arrangeRun(group: List<CoronationCard>, extra: List<CoronationCard>): List<CoronationCard> {
            val size = group.size + extra.size
            val byRank = group.associateBy { it.rank.value }
            val lowest = group.minOf { it.rank.value }
            val start = min(lowest, KING_VALUE + 1 - size)
            val spare = extra.iterator()
            return (start until start + size).map { rank -> byRank[rank] ?: spare.next() }
        }
    }

    private const val POINT = 10_000
    private const val CARD = 100
    private const val UNSET = -1
    private const val DEAD = -2
    private const val KING_VALUE = 13
}
