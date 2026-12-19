package org.prolibertate.games.game.wizard

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.game.cards.Decks
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock

/**
 * A heuristic Wizard opponent.
 *
 * Bidding counts the tricks the hand can reasonably expect: a wizard is one,
 * a jester is none, and everything else is worth a fraction depending on how
 * high it is and whether it is trump. In play it chases tricks while it is
 * short of its bid and ducks once it has them, which is the whole game.
 */
class WizardAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<WizardState, WizardMove> {

    private companion object {
        /** Optimists overbid and go down; Easy leans this way. */
        const val EASY_BID_BIAS = 0.35
        val DECK: List<Card> = Decks.wizard()
    }

    /** Cards this AI has watched played in the current round, per seat it plays. */
    private val memory = HashMap<Int, SeenCards>()
    private val memoryLock = PlatformLock()

    private class SeenCards {
        var key: Long = Long.MIN_VALUE
        val cards = HashSet<Card>()
    }

    /** Public information only: cards that have appeared on the table this round. */
    private fun observe(state: WizardState, seat: Int): Set<Card> = memoryLock.withLock {
        val seen = memory.getOrPut(seat) { SeenCards() }
        val key = state.seed * 1_000_003L + state.round
        if (key != seen.key || state.phase == WizardPhase.BIDDING) {
            seen.key = key
            seen.cards.clear()
        }
        state.trick.forEach { seen.cards.add(it.card) }
        state.completedTrick.forEach { seen.cards.add(it.card) }
        seen.cards.removeAll(state.hands[seat].toSet())
        seen.cards.toSet()
    }

    override fun chooseMove(state: WizardState, seat: Int, legal: List<WizardMove>): WizardMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val seen = if (profile.level == AiLevel.HARD) observe(state, seat) else emptySet()
        val move = try {
            when (state.phase) {
                WizardPhase.BIDDING -> chooseBid(state, seat, legal, profile)
                WizardPhase.PLAYING -> choosePlay(state, seat, legal, profile, seen)
                else -> legal.first()
            }
        } catch (e: RuntimeException) {
            legal.first()
        }
        return if (move in legal) move else legal.first()
    }

    // -----------------------------------------------------------------------
    // Bidding
    // -----------------------------------------------------------------------

    private fun chooseBid(
        state: WizardState,
        seat: Int,
        legal: List<WizardMove>,
        profile: AiProfile,
    ): WizardMove {
        val hand = state.hands[seat]
        val hard = profile.level == AiLevel.HARD
        val easy = profile.level == AiLevel.EASY

        val naming = legal.filterIsInstance<ChooseTrump>()
        if (naming.isNotEmpty()) {
            return when {
                hard -> naming.maxByOrNull { hardExpected(state, hand, it.suit) }
                easy -> {
                    val noisy = naming.associateWith { suitStrength(hand, it.suit) + profile.random.nextDouble(-0.8, 0.8) }
                    profile.pick(naming.sortedByDescending { noisy.getValue(it) })
                }
                else -> naming.maxByOrNull { suitStrength(hand, it.suit) }
            } ?: naming.first()
        }

        val bids = legal.filterIsInstance<MakeBid>()
        if (bids.isEmpty()) return legal.first()

        var expected = if (hard) hardExpected(state, hand, state.trump) else expectedTricks(hand, state.trump)
        if (hard) {
            // The last to bid knows how many tricks the others have left on the table.
            val others = state.bids.filterNotNull()
            if (others.size == state.options.playerCount - 1) {
                expected = expected * 0.75 + (state.cardsThisRound - others.sum()) * 0.25
            }
        }
        if (easy) expected += EASY_BID_BIAS + profile.random.nextDouble(-0.8, 0.8)
        // A gambler bids up, a cautious seat bids down.
        expected += profile.bolder(0.0, 0.3)

        val wanted = expected.roundToInt().coerceIn(0, state.cardsThisRound)
        // Screw-the-dealer may have taken the number we wanted away, so settle
        // for the nearest one still on offer.
        val ranked = bids.sortedBy { abs(it.tricks - wanted) }
        return if (easy) profile.pick(ranked) else ranked.first()
    }

    /** How much of a hand a given trump suit would be worth. */
    private fun suitStrength(hand: List<Card>, suit: Suit): Double =
        expectedTricks(hand, suit)

    /**
     * Roughly how many tricks a hand should take. Deliberately blunt: it does
     * not know how many cards are out, only how good its own are.
     */
    private fun expectedTricks(hand: List<Card>, trump: Suit?): Double {
        var expected = 0.0
        for (card in hand) {
            expected += when {
                isWizardCard(card) -> 1.0
                isJester(card) -> 0.0
                trump != null && card.suit == trump -> when {
                    card.rank.order >= Rank.KING.order -> 0.9
                    card.rank.order >= Rank.JACK.order -> 0.6
                    else -> 0.3
                }

                card.rank == Rank.ACE -> 0.75
                card.rank == Rank.KING -> 0.45
                card.rank == Rank.QUEEN -> 0.2
                else -> 0.0
            }
        }
        return expected
    }

    /**
     * The chance [card] takes a trick, from the cards that could still beat it.
     *
     * [pool] is every card that might be in somebody else's hand and [q] the
     * chance any one of them is, and each higher card only threatens the trick
     * if it lands in the same one, which is less likely the longer the round.
     */
    private fun winProb(card: Card, pool: List<Card>, trump: Suit?, q: Double, tricks: Int): Double {
        if (isWizardCard(card)) return 1.0
        if (isJester(card)) return 0.0
        val wizards = pool.count { isWizardCard(it) && it != card }
        val ordinary = { c: Card -> !isWizardCard(c) && !isJester(c) }
        val trumpCard = trump != null && card.suit == trump
        val higher = pool.count { ordinary(it) && it.suit == card.suit && it.rank.order > card.rank.order }
        var danger = (higher + wizards).toDouble()
        if (!trumpCard && trump != null) {
            val voidFactor = 1.0 / (1.0 + 0.5 * (tricks - 1))
            danger += voidFactor * pool.count { ordinary(it) && it.suit == trump }
        }
        val sequencing = 1.0 / (1.0 + 0.35 * (tricks - 1))
        return (1.0 - (q * sequencing).coerceIn(0.0, 1.0)).pow(danger)
    }

    /** Expected tricks from the cards that could still be out, calibrated so the average hand scores its fair share. */
    private fun hardExpected(state: WizardState, hand: List<Card>, trump: Suit?): Double {
        val n = state.cardsThisRound
        val players = state.options.playerCount
        val inPlay = DECK.filter { it != state.trumpCard }
        val mine = inPlay.filter { it !in hand }
        val q = ((players - 1) * n).toDouble() / mine.size.coerceAtLeast(1)

        val own = hand.sumOf { winProb(it, mine, trump, q, n) }
        val average = inPlay.sumOf { winProb(it, inPlay, trump, q, n) } / inPlay.size
        val scale = if (average > 0.0) (1.0 / (players * average)).coerceIn(0.5, 2.0) else 1.0
        return own * scale
    }

    // -----------------------------------------------------------------------
    // Play
    // -----------------------------------------------------------------------

    private fun choosePlay(
        state: WizardState,
        seat: Int,
        legal: List<WizardMove>,
        profile: AiProfile,
        seen: Set<Card>,
    ): WizardMove {
        val cards = legal.filterIsInstance<PlayCard>().map { it.card }
        if (cards.size == 1) return PlayCard(cards.first())

        val hard = profile.level == AiLevel.HARD
        val bid = state.bids[seat] ?: 0
        val stillNeeded = bid - state.tricksWon[seat]
        val tricksLeft = state.hands[seat].size
        // Chase while we are short, and only while there are enough tricks left
        // to be worth chasing. (The careful player keeps chasing even when the
        // bid is out of reach: every trick still cuts the penalty.)
        val wantsTrick = stillNeeded > 0 && (hard || stillNeeded <= tricksLeft)
        // A spoiler who has already blown their own bid takes tricks off anyone
        // who needs exactly one more.
        val spoiling = profile.style.spite >= 0.5 && stillNeeded < 0

        val best = if (hard) {
            hardPlay(state, seat, cards, seen, wantsTrick, spoiling, stillNeeded, tricksLeft)
        } else {
            standardPlay(state, cards, wantsTrick, spoiling)
        }
        if (profile.level != AiLevel.EASY) return PlayCard(best)

        // Easy sometimes burns a strong card at the wrong moment.
        val ranked = listOf(best) + (cards - best).sortedByDescending { it.rank.order }
        return PlayCard(profile.pick(ranked))
    }

    private fun standardPlay(
        state: WizardState,
        cards: List<Card>,
        wantsTrick: Boolean,
        spoiling: Boolean,
    ): Card {
        if (state.trick.isEmpty()) return chooseLead(cards, state.trump, wantsTrick)

        val ledSuit = ledSuitOf(state.trick)
        val order = state.trick.size
        val bestOnTable = state.trick
            .withIndex()
            .maxOf { (index, played) -> trickStrength(played.card, index, state.trump, ledSuit) }

        // A card played now takes the position after everything already down.
        val strengthOf = { card: Card -> trickStrength(card, order, state.trump, ledSuit) }
        val winners = cards.filter { strengthOf(it) > bestOnTable }
        val losers = cards.filter { strengthOf(it) <= bestOnTable }

        return when {
            // Take it as cheaply as we can.
            wantsTrick && winners.isNotEmpty() -> winners.minBy { strengthOf(it) }
            // Spite: stop somebody from landing the bid they need.
            spoiling && winners.isNotEmpty() && victimNeedsOne(state) -> winners.minBy { strengthOf(it) }
            // Cannot take it, or do not want it: throw the least useful card.
            losers.isNotEmpty() -> losers.minBy { strengthOf(it) }
            // Everything we hold wins, and we did not want the trick. Take it
            // with the weakest winner so the good cards stay for later.
            else -> cards.minBy { strengthOf(it) }
        }
    }

    /** Whether whoever is winning the trick right now needs exactly this trick to make their bid. */
    private fun victimNeedsOne(state: WizardState): Boolean {
        val ledSuit = ledSuitOf(state.trick)
        val leading = state.trick
            .withIndex()
            .maxByOrNull { (index, played) -> trickStrength(played.card, index, state.trump, ledSuit) }
            ?: return false
        val victim = leading.value.seat
        return (state.bids[victim] ?: return false) - state.tricksWon[victim] == 1
    }

    /**
     * The strong player's choice. It keeps track of which cards are gone to
     * judge how likely each of its own is to win, spends sure winners when it
     * needs tricks, and sheds its most dangerous cards onto tricks it will
     * lose anyway when it does not.
     */
    private fun hardPlay(
        state: WizardState,
        seat: Int,
        cards: List<Card>,
        seen: Set<Card>,
        wantsTrick: Boolean,
        spoiling: Boolean,
        stillNeeded: Int,
        tricksLeft: Int,
    ): Card {
        val hand = state.hands[seat]
        val unseen = DECK.filter { it != state.trumpCard && it !in seen && it !in hand }
        val oppCards = state.handCounts.sum() - hand.size
        val q = if (unseen.isEmpty()) 0.0 else (oppCards.toDouble() / unseen.size).coerceIn(0.0, 1.0)
        val trump = state.trump
        fun pWin(card: Card): Double = winProb(card, unseen, trump, q, tricksLeft)

        if (state.trick.isEmpty()) {
            if (wantsTrick) {
                val scored = cards.map { it to pWin(it) }
                val bestOverall = scored.maxBy { it.second }
                // With tricks to spare, save the wizard for when it is needed.
                if (tricksLeft > stillNeeded) {
                    val bestPlain = scored.filter { !isWizardCard(it.first) }.maxByOrNull { it.second }
                    if (bestPlain != null && bestPlain.second >= 0.6) return bestPlain.first
                }
                return bestOverall.first
            }
            // Ducking: lead whatever is least likely to win, a jester best of all.
            return cards.minWith(compareBy<Card>({ pWin(it) }, { it.rank.order }))
        }

        val ledSuit = ledSuitOf(state.trick)
        val order = state.trick.size
        val remaining = state.options.playerCount - order - 1
        val bestOnTable = state.trick
            .withIndex()
            .maxOf { (index, played) -> trickStrength(played.card, index, trump, ledSuit) }
        val strengthOf = { card: Card -> trickStrength(card, order, trump, ledSuit) }
        val winners = cards.filter { strengthOf(it) > bestOnTable }
        val losers = cards.filter { strengthOf(it) <= bestOnTable }

        fun sure(card: Card): Boolean =
            remaining == 0 || unseen.none { trickStrength(it, order + 1, trump, ledSuit) > strengthOf(card) }

        if (wantsTrick) {
            if (winners.isNotEmpty()) {
                val certain = winners.filter { sure(it) }
                return (certain.ifEmpty { winners }).minBy { strengthOf(it) }
            }
            // Cannot take this one: keep the strong cards for a trick that can be won.
            return losers.minBy { strengthOf(it) }
        }
        if (spoiling && winners.isNotEmpty() && victimNeedsOne(state)) {
            return winners.minBy { strengthOf(it) }
        }
        if (losers.isNotEmpty()) {
            // Unload the card that would be hardest to lose later, but keep the
            // jester: it is the one card that can never win.
            val nonJester = losers.filter { !isJester(it) }
            return (nonJester.ifEmpty { losers }).maxBy { strengthOf(it) }
        }
        return cards.minBy { strengthOf(it) }
    }

    private fun chooseLead(cards: List<Card>, trump: Suit?, wantsTrick: Boolean): Card {
        if (wantsTrick) {
            // A led wizard is an unloseable trick.
            cards.firstOrNull { isWizardCard(it) }?.let { return it }
            val topTrump = cards.filter { trump != null && it.suit == trump }
                .maxByOrNull { it.rank.order }
            if (topTrump != null && topTrump.rank.order >= Rank.QUEEN.order) return topTrump
            cards.firstOrNull { it.rank == Rank.ACE && !isJester(it) }?.let { return it }
            return cards.filterNot { isJester(it) }.maxByOrNull { it.rank.order } ?: cards.first()
        }

        // Ducking: a led jester cannot take anything at all.
        cards.firstOrNull { isJester(it) }?.let { return it }
        return cards.filterNot { isWizardCard(it) }
            .minByOrNull { it.rank.order + if (trump != null && it.suit == trump) 20 else 0 }
            ?: cards.first()
    }
}
