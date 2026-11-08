package org.prolibertate.games.game.crazyeights

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi

/**
 * A Crazy 8s opponent whose strength and temperament come from the seat's profile.
 *
 * MEDIUM (the default) sheds expensive cards first, keeps its eights back for
 * when it is stuck, and when it does play one it names the suit it holds most of.
 *
 * EASY plays the same way but sometimes sheds a cheaper card or wastes an eight.
 * HARD counts the cards on the discard pile to know what is still out, plays to
 * keep a long suit it can run, and when someone is close to going out it turns
 * the game to a suit that is nearly exhausted so they cannot follow.
 */
class CrazyEightsAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<CrazyEightsState, CrazyEightsMove> {

    override fun chooseMove(
        state: CrazyEightsState,
        seat: Int,
        legal: List<CrazyEightsMove>,
    ): CrazyEightsMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val plays = legal.filterIsInstance<PlayCard>()
        if (plays.isEmpty()) return legal.first()

        val move: CrazyEightsMove = when (profile.level) {
            AiLevel.MEDIUM -> standardRanking(state, seat, plays, EIGHT_ENDGAME).first()
            AiLevel.EASY -> profile.pick(standardRanking(state, seat, plays, EASY_EIGHT_ENDGAME))
            AiLevel.HARD -> hard(state, seat, plays, profile)
        }
        return if (move in legal) move else legal.first()
    }

    /**
     * Ordinary cards first, most expensive leading, then eights with the suit
     * this hand holds most of named first.
     */
    private fun standardRanking(
        state: CrazyEightsState,
        seat: Int,
        plays: List<PlayCard>,
        eightEndgame: Int,
    ): List<PlayCard> {
        val hand = state.hands[seat]
        val ordinary = plays.filter { !isWild(it.card) }

        // An eight is the only card that always plays, so it is worth more held
        // than spent — unless the hand is nearly gone, or nothing else works.
        val useEight = ordinary.isEmpty() || hand.size <= eightEndgame
        val pool = if (useEight) plays else ordinary

        val ranked = pool.filter { !isWild(it.card) }.sortedByDescending { crazyEightsPenalty(it.card) }
        if (ranked.isNotEmpty() && !useEight) return ranked

        // Playing an eight: switch the game to whatever we hold most of.
        val suits = Suit.entries.sortedByDescending { suit -> hand.count { it.suit == suit } }
        val wilds = suits.flatMap { suit -> pool.filter { isWild(it.card) && it.nominatedSuit == suit } }
        return ranked + wilds.ifEmpty { pool.filter { isWild(it.card) } }
    }

    // -----------------------------------------------------------------------
    // Hard
    // -----------------------------------------------------------------------

    private fun hard(
        state: CrazyEightsState,
        seat: Int,
        plays: List<PlayCard>,
        profile: AiProfile,
    ): CrazyEightsMove {
        val hand = state.hands[seat]
        val options = state.options

        // Cards this seat can account for: its own hand and everything on the pile.
        val known = HashSet<Card>().also { it.addAll(hand); it.addAll(state.discard) }
        val unseen = FULL_DECK.filter { it !in known }
        fun unseenIn(suit: Suit): Int = unseen.count { it.suit == suit }

        val next = (seat + 1) % options.playerCount
        val nextCount = state.handCounts[next]
        val smallestOpponent = (0 until options.playerCount).filter { it != seat }
            .minOf { state.handCounts[it] }
        // How hard to squeeze the suits: more when somebody is about to go out.
        val urgency = 1.0 + profile.style.spite +
            (if (nextCount <= 2) 1.0 else 0.0) + (if (smallestOpponent <= 2) 0.5 else 0.0)

        /** Value of leaving the game showing [suit], with [remaining] the cards still held. */
        fun suitValue(suit: Suit, remaining: List<Card>): Double =
            3.0 * remaining.count { it.suit == suit } - 0.7 * urgency * unseenIn(suit)

        val ordinary = plays.filter { !isWild(it.card) }
        val wilds = plays.filter { isWild(it.card) }

        // Aggressive seats spend eights earlier; cautious ones keep them as insurance.
        val endgame = (EIGHT_ENDGAME + profile.style.boldness * 2.0)
        val blocking = smallestOpponent <= 1 || (nextCount <= 2 && urgency >= 2.0)
        val useEight = ordinary.isEmpty() || hand.size <= endgame || (blocking && wilds.isNotEmpty())

        if (hand.size == 1) {
            plays.firstOrNull()?.let { return it }
        }

        if (!useEight || wilds.isEmpty()) {
            if (ordinary.isNotEmpty()) {
                // Cautious seats shed liabilities harder, bold ones care more about position.
                val shedWeight = 1.0 - 0.3 * profile.style.boldness
                return ordinary.maxBy { play ->
                    val remaining = hand - play.card
                    crazyEightsPenalty(play.card) * shedWeight + suitValue(play.card.suit, remaining)
                }
            }
        }

        // An eight: name the suit that is best for this hand and worst for the others.
        return wilds.maxBy { play ->
            val remaining = hand - play.card
            suitValue(play.nominatedSuit ?: play.card.suit, remaining)
        }
    }

    private companion object {
        const val EIGHT_ENDGAME = 3
        const val EASY_EIGHT_ENDGAME = 99
        val FULL_DECK: List<Card> = Suit.entries.flatMap { suit -> Rank.standard.map { Card(it, suit) } }
    }
}
