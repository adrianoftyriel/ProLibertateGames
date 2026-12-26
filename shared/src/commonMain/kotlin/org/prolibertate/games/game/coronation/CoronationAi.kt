package org.prolibertate.games.game.coronation

import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A Coronation opponent whose strength and temperament come from the seat's profile.
 *
 * Every decision is scored with the exact meld solver, so no level ever
 * overlooks a meld or a way out. MEDIUM draws the discard when it clearly helps,
 * keeps its wilds and throws the card that leaves the least deadwood, preferring
 * to part with isolated high cards. EASY plays the same way but sometimes
 * overlooks the discard pile and settles for a worse throw. HARD also counts
 * what is still unseen, and when several throws leave the same deadwood it keeps
 * the hand with the most cards that would complete something next turn.
 */
class CoronationAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<CoronationState, CoronationMove> {

    override fun chooseMove(state: CoronationState, seat: Int, legal: List<CoronationMove>): CoronationMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val move = when (state.turnStep) {
            CoronationTurnStep.DRAW -> chooseDraw(state, seat, legal, profile)
            CoronationTurnStep.DISCARD -> chooseDiscard(state, seat, legal, profile)
        }
        return if (move in legal) move else legal.first()
    }

    // -----------------------------------------------------------------------
    // Drawing
    // -----------------------------------------------------------------------

    private fun chooseDraw(
        state: CoronationState,
        seat: Int,
        legal: List<CoronationMove>,
        profile: AiProfile,
    ): CoronationMove {
        val canTake = legal.contains(DrawDiscard)
        val canDraw = legal.contains(DrawStock)
        if (!canTake) return legal.first()
        if (!canDraw) return DrawDiscard

        val wild = state.wildRank
        val hand = state.hands[seat]
        val top = state.discardPile.last()
        val now = CoronationMeldSolver.solveBestMelds(hand, wild)
        val options = CoronationMeldSolver.findBestDiscardOptions(hand + top, wild)
        val playing = state.phase == CoronationPhase.PLAYING

        // Taking the card ends the hand on the spot.
        if (playing && options.first().solution.deadwoodPoints == 0) return DrawDiscard

        // On a last turn throwing an unmelded wild is right, so the best layout
        // stands. Otherwise judge the pickup by the card that would really be
        // thrown: one the ranking refuses to part with is not a gain, and taking
        // a card only to throw it straight back is no move at all.
        val withTop = if (playing) {
            val widened = state.copy(
                hands = state.hands.toMutableList().also { it[seat] = hand + top },
            )
            val thrown = rankDiscards(widened, seat, hand + top, profile).first()
            if (thrown.id == top.id && !top.isWild(wild)) return DrawStock
            CoronationMeldSolver.solveBestMelds((hand + top).filter { it.id != thrown.id }, wild)
        } else {
            options.first().solution
        }

        val gain = now.deadwoodPoints - withTop.deadwoodPoints
        val newMeld = withTop.meldedCount > now.meldedCount
        val bar = threshold(profile)
        var take = when {
            // On a last turn only a card that lowers the count is worth having.
            state.phase == CoronationPhase.FINAL_TURNS -> gain > 0
            top.isWild(wild) -> profile.level != AiLevel.EASY || profile.random.nextDouble() < EASY_WILD_APPETITE
            // Swapping one isolated card for another gets nobody out: the card
            // has to build something, or be worth a great deal.
            newMeld && gain > 0 -> true
            gain >= bar && synergy(top, hand, wild, emptySet()) > 0 -> true
            else -> gain >= bar * 2
        }
        if (profile.slips() && state.phase == CoronationPhase.PLAYING) take = !take
        return if (take) DrawDiscard else DrawStock
    }

    /** What a pickup must save, nudged by temperament: a gambler settles for less. */
    private fun threshold(profile: AiProfile): Int {
        val base = when (profile.level) {
            AiLevel.EASY -> EASY_THRESHOLD
            AiLevel.MEDIUM -> MEDIUM_THRESHOLD
            AiLevel.HARD -> HARD_THRESHOLD
        }
        return (base - (profile.style.boldness * 2).roundToInt()).coerceAtLeast(2)
    }

    // -----------------------------------------------------------------------
    // Discarding and laying down
    // -----------------------------------------------------------------------

    private fun chooseDiscard(
        state: CoronationState,
        seat: Int,
        legal: List<CoronationMove>,
        profile: AiProfile,
    ): CoronationMove {
        val wild = state.wildRank
        val hand = state.hands[seat]

        if (state.phase == CoronationPhase.FINAL_TURNS) {
            val finals = legal.filterIsInstance<FinishFinalTurn>()
            return finals.minWithOrNull(
                compareBy<FinishFinalTurn> { leftOver(hand, it.discardCardId, it.melds, wild) }
                    .thenByDescending { move -> hand.first { it.id == move.discardCardId }.points(wild) },
            ) ?: legal.first()
        }

        // Out is out: nothing is worth more than ending the round at nought.
        val goOuts = legal.filterIsInstance<GoOut>()
        if (goOuts.isNotEmpty()) {
            fun thrown(move: GoOut) = hand.first { it.id == move.discardCardId }
            // Keep a wild out of the next player's hands if a natural will do.
            return goOuts.minWith(
                compareBy<GoOut> { if (thrown(it).isWild(wild)) 1 else 0 }
                    .thenByDescending { thrown(it).points(wild) },
            )
        }

        val ranked = rankDiscards(state, seat, hand, profile)
        val card = when (profile.level) {
            AiLevel.EASY -> profile.pick(ranked)
            else -> ranked.first()
        }
        return Discard(card.id)
    }

    /** Points still in the hand after discarding [discardId] and laying down [melds]. */
    private fun leftOver(
        hand: List<CoronationCard>,
        discardId: Int,
        melds: List<CoronationMeld>,
        wild: CoronationRank,
    ): Int {
        val laid = melds.flatMap { it.cards }.map { it.id }.toSet()
        return hand.filter { it.id != discardId && it.id !in laid }.sumOf { it.points(wild) }
    }

    /**
     * Every card in the hand, the best one to throw first. A wild is thrown
     * only when nothing else is left; otherwise the cards are ordered by what
     * the hand is worth without them, less a credit for the partial melds a
     * card belongs to, so a pair of kings is not broken up to save a jack.
     */
    private fun rankDiscards(
        state: CoronationState,
        seat: Int,
        hand: List<CoronationCard>,
        profile: AiProfile,
    ): List<CoronationCard> {
        val wild = state.wildRank
        val options = CoronationMeldSolver.findBestDiscardOptions(hand, wild)
        val weight = SYNERGY_WEIGHT + profile.style.boldness * 0.5

        fun score(option: DiscardEvaluation): Double {
            val locked = option.solution.melds.flatMap { it.cards }.map { it.id }.toSet()
            return option.solution.deadwoodPoints + weight * synergy(option.card, hand, wild, locked)
        }

        val scored = options.associateWith { score(it) }
        val outs: Map<Int, Int> = if (profile.level == AiLevel.HARD) {
            val contenders = options.filter { !it.card.isWild(wild) }
                .sortedBy { scored.getValue(it) }.take(HARD_CONTENDERS)
            if (contenders.size > 1) outsFor(state, seat, contenders, wild) else emptyMap()
        } else {
            emptyMap()
        }

        return options.sortedWith(
            compareBy<DiscardEvaluation> { if (it.card.isWild(wild)) 1 else 0 }
                .thenBy { scored.getValue(it) - (outs[it.card.id] ?: 0) / OUTS_PER_POINT }
                .thenByDescending { it.card.points(wild) },
        ).map { it.card }
    }

    /**
     * How well a card works with the rest of the hand: a pair is close to a
     * book, and a neighbour or a one-gap partner in the same suit is close to a
     * run. Wilds count for nothing, and neither do partners already locked in a
     * meld. Isolated cards score nothing, so they are thrown first.
     */
    private fun synergy(
        card: CoronationCard,
        hand: List<CoronationCard>,
        wild: CoronationRank,
        locked: Set<Int>,
    ): Int {
        if (card.isWild(wild)) return 0
        var score = 0
        for (other in hand) {
            if (other.id == card.id || other.isWild(wild) || other.id in locked) continue
            if (other.rank == card.rank) score += 2
            if (other.suit == card.suit && abs(other.rank.value - card.rank.value) in 1..2) score += 1
        }
        return score
    }

    /**
     * For each contender, how many of the cards nobody has shown yet would meld
     * into the hand that is left if it were thrown.
     */
    private fun outsFor(
        state: CoronationState,
        seat: Int,
        contenders: List<DiscardEvaluation>,
        wild: CoronationRank,
    ): Map<Int, Int> {
        val seen = HashSet<Int>()
        state.hands[seat].forEach { seen += it.id }
        state.discardPile.forEach { seen += it.id }
        state.laidMelds.forEach { melds -> melds.forEach { meld -> meld.cards.forEach { seen += it.id } } }
        val unseen = CoronationRules.doubleDeck().filter { it.id !in seen }
        // One probe per kind of card, weighted by how many of them are out there.
        val kinds = unseen.groupBy { it.rank to it.suit }.values

        return contenders.associate { option ->
            val kept = state.hands[seat].filter { it.id != option.card.id }
            val before = option.solution.deadwoodPoints
            val outs = kinds.sumOf { copies ->
                val probe = copies.first()
                val after = CoronationMeldSolver.solveBestMelds(kept + probe, wild).deadwoodPoints
                if (after < before + probe.points(wild)) copies.size else 0
            }
            option.card.id to outs
        }
    }

    private companion object {
        /** Pick up the discard when it lowers the hand by at least this much. */
        const val EASY_THRESHOLD = 9
        const val MEDIUM_THRESHOLD = 5
        const val HARD_THRESHOLD = 4
        const val EASY_WILD_APPETITE = 0.6
        const val SYNERGY_WEIGHT = 3.0
        const val HARD_CONTENDERS = 4
        const val OUTS_PER_POINT = 3.0
    }
}
