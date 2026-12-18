package org.prolibertate.games.game.yahtzee

import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.math.pow

/**
 * Plays the dice by eye rather than by arithmetic.
 *
 * It deliberately does not try each way of keeping and look at what came back.
 * The throw is a pure function of the state and what is held, so an AI that
 * enumerated the thirty-two subsets and applied them would be reading the roll
 * before making it — beating the player by seeing the future rather than by
 * playing well. Everything below decides from the dice already on the table.
 *
 * Per seat, from [profiles]: Easy sometimes holds a poor set of dice and
 * sometimes writes a lesser box than the best on offer. Hard works out, for
 * every way of holding dice, the *expected* value of what could be thrown
 * (averaging over all outcomes, never over the roll that will actually come),
 * valuing each box by what it scores less what that box is usually worth, with
 * the upper-section bonus tracked. Boldness chases the bonus and big combos
 * and rolls on with slimmer odds; caution takes a sure score sooner.
 */
class YahtzeeAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<YahtzeeState, YahtzeeMove> {

    override fun chooseMove(state: YahtzeeState, seat: Int, legal: List<YahtzeeMove>): YahtzeeMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val rolls = legal.filterIsInstance<RollDice>()
        val writes = legal.filterIsInstance<ScoreIn>()

        // Nothing on the table yet, so there is only one thing to do.
        if (!state.hasRolled) return rolls.firstOrNull() ?: writes.first()
        if (profile.level == AiLevel.HARD && writes.isNotEmpty()) {
            return chooseExpected(state, seat, rolls, writes, profile)
        }

        val ranked = writes.sortedByDescending { scoreOf(it.category, state.dice) }
        // Easy sometimes writes the second or third best box rather than the best.
        val best = if (ranked.isEmpty()) null else profile.pick(ranked.take(EASY_BOXES))
        val bestScore = best?.let { scoreOf(it.category, state.dice) } ?: 0

        // A hand already worth taking, or no rolls left, ends the turn.
        if (rolls.isEmpty()) return best ?: writes.first()
        if (bestScore >= profile.bolder(WORTH_KEEPING.toDouble(), 4.0)) return best!!

        val keep = if (profile.slips()) poorKeep(state.dice) else whatToKeep(state.dice).toSet()
        return rolls.firstOrNull { it.keep == keep } ?: rolls.first()
    }

    /** What a distracted player holds: the high dice, or the pair they notice second. */
    private fun poorKeep(dice: List<Int>): Set<Int> {
        val counts = countsOf(dice)
        val second = counts.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .drop(1)
            .firstOrNull { it.value >= 2 }
        if (second != null) return dice.indices.filter { dice[it] == second.key }.toSet()
        return dice.indices.filter { dice[it] >= 4 }.toSet()
    }

    /**
     * What to hold on to: a run if one is nearly there, otherwise the face there
     * is most of. Holding the biggest group is what turns three of a kind into
     * four, and it is the whole of ordinary dice play.
     */
    private fun whatToKeep(dice: List<Int>): List<Int> {
        val run = runIndices(dice)
        if (run.size >= 4) return run

        val counts = countsOf(dice)
        val most = counts.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
            .first()
        if (most.value >= 2) {
            return dice.indices.filter { dice[it] == most.key }
        }
        // Five different faces and no run worth keeping: hold the big ones and
        // throw the rest.
        return dice.indices.filter { dice[it] >= 5 }
    }

    /** Positions making up the longest run of consecutive faces, one die per face. */
    private fun runIndices(dice: List<Int>): List<Int> {
        val faces = dice.distinct().sorted()
        var bestStart = 0
        var bestLength = 0
        var start = 0
        for (i in faces.indices) {
            if (i > 0 && faces[i] != faces[i - 1] + 1) start = i
            val length = i - start + 1
            if (length > bestLength) {
                bestLength = length
                bestStart = start
            }
        }
        if (bestLength < 4) return emptyList()
        val wanted = faces.subList(bestStart, bestStart + bestLength).toSet()
        // One die per face: a second five adds nothing to a straight.
        val taken = mutableSetOf<Int>()
        return dice.indices.filter { index ->
            val face = dice[index]
            face in wanted && taken.add(face)
        }
    }

    // -- Hard: expected values ------------------------------------------------

    /**
     * Values every box as what it scores now less what it is normally worth, so
     * that writing a zero in Ones costs little and writing one in Yahtzee costs a
     * lot, then looks two throws ahead by averaging over every possible outcome
     * of every way of holding dice.
     */
    private fun chooseExpected(
        state: YahtzeeState,
        seat: Int,
        rolls: List<RollDice>,
        writes: List<ScoreIn>,
        profile: AiProfile,
    ): YahtzeeMove {
        val valuation = Valuation(state, seat, profile.style.boldness)
        val dice = state.dice
        val stop = writes.maxByOrNull { valuation.gain(it.category, dice) } ?: writes.first()
        if (rolls.isEmpty()) return stop
        val stopValue = valuation.gain(stop.category, dice)

        // terminal[i]: best write for the i-th multiset of dice with no throws left.
        val terminal = DoubleArray(DiceTables.multisets.size) { i ->
            val faces = DiceTables.facesOf(i)
            writes.maxOf { valuation.gain(it.category, faces) }
        }
        // Each throw still to come after the next one, worked backwards.
        var next = terminal
        repeat(state.rollsLeft - 1) {
            val previous = next
            next = DoubleArray(terminal.size) { i ->
                maxOf(terminal[i], bestKeep(i, previous).second)
            }
        }
        val here = DiceTables.indexOf(countVector(dice))
        val (keepCounts, expected) = bestKeep(here, next)
        val margin = -profile.style.boldness
        if (expected <= stopValue + margin) return stop

        val remaining = keepCounts.copyOf()
        val keep = dice.indices.filter { position ->
            val face = dice[position] - 1
            if (remaining[face] > 0) {
                remaining[face]--
                true
            } else {
                false
            }
        }.toSet()
        return rolls.firstOrNull { it.keep == keep } ?: stop
    }

    /** The best set of dice to hold from multiset [index], and what throwing the rest is worth. */
    private fun bestKeep(index: Int, after: DoubleArray): Pair<IntArray, Double> {
        var bestKeep = DiceTables.keepsOf(index).first()
        var best = Double.NEGATIVE_INFINITY
        for (keep in DiceTables.keepsOf(index)) {
            val thrown = DICE_COUNT - keep.sum()
            var key = 0
            for (face in 0 until 6) key += keep[face] * DiceTables.POWERS[face]
            var total = 0.0
            for (outcome in DiceTables.rerolls[thrown]) {
                total += outcome.probability * after[DiceTables.indexOfKey[key + outcome.key]]
            }
            if (total > best + 1e-9) {
                best = total
                bestKeep = keep
            }
        }
        return bestKeep to best
    }

    private fun countVector(dice: List<Int>): IntArray {
        val counts = IntArray(6)
        dice.forEach { counts[it - 1]++ }
        return counts
    }

    /** What a box is worth to this card right now, in points relative to its usual yield. */
    private class Valuation(state: YahtzeeState, seat: Int, private val boldness: Double) {
        private val card = state.cards[seat]
        private val yahtzeeBonus = state.options.yahtzeeBonus && card[YahtzeeCategory.YAHTZEE] == YAHTZEE_SCORE
        private val openUpper = YahtzeeCategory.entries.filter {
            it.section == YahtzeeSection.UPPER && !card.isFilled(it)
        }
        private val secured = card.upperSubtotal >= UPPER_BONUS_AT
        private val diff = YahtzeeCategory.entries
            .filter { it.section == YahtzeeSection.UPPER && card.isFilled(it) }
            .sumOf { (card[it] ?: 0) - 3 * it.face!! }
        private val bonusValue = UPPER_BONUS * (1.0 + 0.4 * boldness)

        fun gain(category: YahtzeeCategory, dice: List<Int>): Double {
            val score = scoreOf(category, dice)
            var value = score - TYPICAL[category.ordinal]
            if (category.section == YahtzeeSection.UPPER && !secured) {
                val face = category.face!!
                val after = if (card.upperSubtotal + score >= UPPER_BONUS_AT) {
                    1.0
                } else {
                    chance(diff + score - 3 * face, openUpper - category)
                }
                value += bonusValue * (after - chance(diff, openUpper))
            }
            // The big combinations: a bold seat values them a little more.
            if (score > 0 && (category == YahtzeeCategory.LARGE_STRAIGHT ||
                    category == YahtzeeCategory.YAHTZEE || category == YahtzeeCategory.FOUR_OF_A_KIND)
            ) {
                value += boldness * 2.0
            }
            if (yahtzeeBonus && isYahtzee(dice)) value += YAHTZEE_BONUS
            return value
        }

        /** Likelihood the upper section still reaches the bonus from [difference] with [open] to fill. */
        private fun chance(difference: Int, open: List<YahtzeeCategory>): Double {
            if (open.isEmpty()) return if (difference >= 0) 1.0 else 0.0
            val expected = open.sumOf { TYPICAL[it.ordinal] - 3 * it.face!! }
            val spread = 2.2 * sqrt(open.size.toDouble()) + 0.3
            return 1.0 / (1.0 + exp(-(difference + expected + 1.5) / spread))
        }
    }

    /** Every multiset of five dice and every throw of n dice, worked out once. */
    private object DiceTables {
        class Outcome(val key: Int, val probability: Double)

        val POWERS = intArrayOf(1, 6, 36, 216, 1296, 7776)
        val indexOfKey = IntArray(46656) { -1 }
        val multisets: List<IntArray> = vectors(DICE_COUNT)
        val rerolls: Array<List<Outcome>> = Array(DICE_COUNT + 1) { n ->
            val factorial = IntArray(6) { f -> (1..f).fold(1) { a, b -> a * b } }
            val total = 6.0.pow(n.toDouble())
            vectors(n).map { counts ->
                val ways = (1..n).fold(1) { a, b -> a * b } / counts.fold(1) { a, c -> a * factorial[c] }
                Outcome(keyOf(counts), ways / total)
            }
        }
        private val keeps: Array<List<IntArray>?> = arrayOfNulls(multisets.size)

        init {
            multisets.forEachIndexed { i, counts -> indexOfKey[keyOf(counts)] = i }
        }

        fun indexOf(counts: IntArray): Int = indexOfKey[keyOf(counts)]

        fun facesOf(index: Int): List<Int> {
            val faces = ArrayList<Int>(DICE_COUNT)
            multisets[index].forEachIndexed { f, c -> repeat(c) { faces += f + 1 } }
            return faces
        }

        /** Every distinct set of dice that can be held back from multiset [index]. */
        fun keepsOf(index: Int): List<IntArray> {
            keeps[index]?.let { return it }
            val counts = multisets[index]
            var all = listOf(IntArray(6))
            for (face in 0 until 6) {
                all = all.flatMap { partial ->
                    (0..counts[face]).map { n -> partial.copyOf().also { it[face] = n } }
                }
            }
            keeps[index] = all
            return all
        }

        private fun keyOf(counts: IntArray): Int {
            var key = 0
            for (face in 0 until 6) key += counts[face] * POWERS[face]
            return key
        }

        /** Every way to split [size] dice over six faces. */
        private fun vectors(size: Int): List<IntArray> {
            val out = ArrayList<IntArray>()
            fun build(face: Int, left: Int, current: IntArray) {
                if (face == 5) {
                    current[5] = left
                    out += current.copyOf()
                    return
                }
                for (n in 0..left) {
                    current[face] = n
                    build(face + 1, left - n, current)
                }
            }
            build(0, size, IntArray(6))
            return out
        }
    }

    private companion object {
        /**
         * Good enough to stop throwing. Set at a full house, which is the point
         * where a hand is worth more than an average reroll of it.
         */
        const val WORTH_KEEPING = 25

        /** How many of the best boxes Easy chooses among when it writes a score. */
        const val EASY_BOXES = 3

        /**
         * What each box yields on average under strong play, in the order of
         * [YahtzeeCategory]: the cost of spending it.
         */
        val TYPICAL = doubleArrayOf(
            2.11, 5.28, 8.57, 12.16, 15.69, 19.19, 21.66, 13.10, 22.59, 29.46, 32.71, 16.87, 22.01,
        )
    }
}
