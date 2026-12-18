package org.prolibertate.games.game.kaiser

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.game.cards.Decks
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock

/**
 * A heuristic Kaiser opponent.
 *
 * It rates a hand by its best suit, bids only when it can see the points, and
 * in play chases the five of hearts while trying not to be the one holding the
 * trick the three of spades lands in.
 */
class KaiserAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<KaiserState, KaiserMove> {

    private companion object {
        /** Hand strength needed before bidding above the floor. */
        const val BID_THRESHOLD = 16.0
        const val EASY_BID_THRESHOLD = 15.0
    }

    /** Cards this AI has watched played in the current hand, per seat it plays. */
    private val memory = HashMap<Int, SeenCards>()
    private val memoryLock = PlatformLock()

    private class SeenCards {
        var key: Long = Long.MIN_VALUE
        val cards = HashSet<Card>()
    }

    /** Public information only: cards that have appeared on the table this hand. */
    private fun observe(state: KaiserState, seat: Int): Set<Card> = memoryLock.withLock {
        val seen = memory.getOrPut(seat) { SeenCards() }
        val key = state.seed * 1_000_003L + state.handNumber
        if (key != seen.key || state.phase == KaiserPhase.BIDDING) {
            seen.key = key
            seen.cards.clear()
        }
        state.trick.forEach { seen.cards.add(it.card) }
        state.completedTrick.forEach { seen.cards.add(it.card) }
        seen.cards.removeAll(state.hands[seat].toSet())
        seen.cards.toSet()
    }

    override fun chooseMove(state: KaiserState, seat: Int, legal: List<KaiserMove>): KaiserMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val seen = if (profile.level == AiLevel.HARD) observe(state, seat) else emptySet()
        val move = try {
            when (state.phase) {
                KaiserPhase.BIDDING -> chooseBid(state, seat, legal, profile)
                KaiserPhase.PLAYING -> choosePlay(state, seat, legal, profile, seen)
                else -> legal.first()
            }
        } catch (e: RuntimeException) {
            legal.first()
        }
        return if (move in legal) move else legal.first()
    }

    /** Trump length and top cards, plus a nod to holding the counters. */
    private fun suitValue(hand: List<Card>, trump: Suit): Int {
        var value = hand.count { it.suit == trump } * 3
        for (card in hand) {
            value += when {
                card.suit == trump && card.rank == Rank.ACE -> 4
                card.suit == trump && card.rank == Rank.KING -> 3
                card == FIVE_OF_HEARTS -> 3
                card.rank == Rank.ACE -> 2
                else -> 0
            }
        }
        // Being long in spades makes the three easier to bury.
        if (hand.contains(THREE_OF_SPADES)) value -= 2
        return value
    }

    /**
     * A finer rating on the same scale as [suitValue]: it rewards a run of top
     * trump, short side suits to ruff with, and only counts the five of hearts
     * when the hand can protect it.
     */
    private fun hardValue(hand: List<Card>, trump: Suit): Int {
        val trumps = hand.filter { it.suit == trump }
        var value = trumps.size * 3
        for (card in trumps) {
            value += when (card.rank) {
                Rank.ACE -> 4
                Rank.KING -> 3
                Rank.QUEEN -> 1
                else -> 0
            }
        }
        // A king backed by the ace, or a queen backed by both, is a real trick.
        val ranks = trumps.map { it.rank.order }.toSet()
        if (Rank.ACE.order in ranks && Rank.KING.order in ranks) value += 2
        if (Rank.ACE.order in ranks && Rank.KING.order in ranks && Rank.QUEEN.order in ranks) value += 1

        for (card in hand) {
            if (card.suit == trump) continue
            if (card.rank == Rank.ACE) value += 2
            else if (card.rank == Rank.KING && hand.any { it.suit == card.suit && it.rank == Rank.ACE }) value += 1
        }
        if (trumps.size >= 3) {
            value += Suit.entries.filter { it != trump }.count { suit -> hand.none { it.suit == suit } } * 2
        }
        if (hand.contains(FIVE_OF_HEARTS)) {
            val guarded = trump == Suit.HEARTS ||
                hand.any { it.suit == Suit.HEARTS && it.rank == Rank.ACE }
            value += if (guarded) 3 else -1
        }
        if (hand.contains(THREE_OF_SPADES)) value -= if (trump == Suit.SPADES) 1 else 2
        return value
    }

    private fun chooseBid(
        state: KaiserState,
        seat: Int,
        legal: List<KaiserMove>,
        profile: AiProfile,
    ): KaiserMove {
        val hand = state.hands[seat]
        val hard = profile.level == AiLevel.HARD
        val easy = profile.level == AiLevel.EASY

        val naming = legal.filterIsInstance<NameTrump>()
        if (naming.isNotEmpty()) {
            val named = naming.filter { it.suit != null }
            return when {
                hard -> named.maxByOrNull { hardValue(hand, it.suit!!) }
                easy -> {
                    val noisy = named.associateWith { suitValue(hand, it.suit!!) + profile.random.nextInt(-4, 5) }
                    named.sortedByDescending { noisy.getValue(it) }.let { if (it.isEmpty()) null else profile.pick(it) }
                }
                else -> named.maxByOrNull { suitValue(hand, it.suit!!) }
            } ?: naming.first()
        }

        val bestSuit: Suit
        val strength: Int
        if (hard) {
            bestSuit = Suit.entries.maxBy { hardValue(hand, it) }
            strength = hardValue(hand, bestSuit)
        } else {
            bestSuit = Suit.entries.maxByOrNull { suitValue(hand, it) } ?: Suit.SPADES
            strength = suitValue(hand, bestSuit) + if (easy) profile.random.nextInt(-5, 6) else 0
        }

        val bids = legal.filterIsInstance<MakeBid>().filter { !it.bid.noTrump }
        var needed = profile.bolder(if (easy) EASY_BID_THRESHOLD else BID_THRESHOLD, -4.0)
        // A spoiler steals contracts from the other side.
        val bidder = state.highBidder
        if (bidder != null && teamOf(bidder) != teamOf(seat) && profile.style.spite >= 0.5) needed -= 2.0
        if (hard && bids.isNotEmpty()) {
            val cheapest = bids.minBy { it.bid.points }
            // A bigger contract needs a bigger hand, and a partner who is
            // already bidding is better supported than outbid.
            needed += 2.0 * (cheapest.bid.points - state.options.minimumBid)
            if (bidder != null && bidder == partnerOf(seat)) needed += 4.0
        }
        if (strength >= needed && bids.isNotEmpty()) {
            // Bid the floor rather than reaching; the contract is what matters.
            return bids.minBy { it.bid.points }
        }
        return legal.firstOrNull { it is PassBid } ?: bids.minByOrNull { it.bid.points } ?: legal.first()
    }

    private fun choosePlay(
        state: KaiserState,
        seat: Int,
        legal: List<KaiserMove>,
        profile: AiProfile,
        seen: Set<Card>,
    ): KaiserMove {
        val cards = legal.filterIsInstance<PlayCard>().map { it.card }
        if (cards.size == 1) return PlayCard(cards.first())

        val bidder = state.highBidder
        val defending = bidder != null && teamOf(bidder) != teamOf(seat)
        val spiteful = defending && profile.style.spite >= 0.5
        val best = if (profile.level == AiLevel.HARD) {
            hardPlay(state, seat, cards, seen, bidder != null && !defending)
        } else {
            standardPlay(state, seat, cards, spiteful, profile)
        }
        if (profile.level != AiLevel.EASY) return PlayCard(best)

        // Easy sometimes throws a high card, or a counter, at the wrong time.
        val ranked = listOf(best) + (cards - best).sortedByDescending { it.rank.order }
        return PlayCard(profile.pick(ranked))
    }

    private fun standardPlay(
        state: KaiserState,
        seat: Int,
        cards: List<Card>,
        spiteful: Boolean,
        profile: AiProfile,
    ): Card {
        if (state.trick.isEmpty()) {
            // Leading: pull with the top trump, else lead an ace.
            val trump = state.trump
            val topTrump = cards.filter { trump != null && it.suit == trump }
                .maxByOrNull { it.rank.order }
            if (topTrump != null && topTrump.rank.order >= Rank.KING.order) return topTrump
            val ace = cards.filter { it.rank == Rank.ACE }.maxByOrNull { it.rank.order }
            if (ace != null) return ace
            return cards.minBy { it.rank.order }
        }

        val ledSuit = state.trick.first().card.suit
        val best = state.trick.maxBy { trickStrength(it.card, state.trump, ledSuit) }
        val partnerWinning = partnerOf(best.seat) == seat
        val bestStrength = trickStrength(best.card, state.trump, ledSuit)
        val winners = cards.filter { trickStrength(it, state.trump, ledSuit) > bestStrength }

        // The five of hearts is worth more than the trick it rides in on.
        val fiveOnTable = state.trick.any { it.card == FIVE_OF_HEARTS }
        val threeOnTable = state.trick.any { it.card == THREE_OF_SPADES }
        // A spoiler on the defence will not leave a trick to a partner who may be beaten.
        val notLast = state.trick.size < 3
        val letPartner = partnerWinning && !threeOnTable &&
            !(spiteful && notLast && winners.isNotEmpty()) && !profile.slips()

        return when {
            // Partner has it and the trick is worth taking: let them have it,
            // unless the three of spades is in there.
            letPartner -> cards.minBy { it.rank.order }

            fiveOnTable && winners.isNotEmpty() ->
                winners.maxBy { trickStrength(it, state.trump, ledSuit) }

            // Nobody wants the three; duck if the trick is already lost.
            threeOnTable && winners.isEmpty() -> cards.minBy { it.rank.order }

            winners.isNotEmpty() && !threeOnTable ->
                winners.minBy { trickStrength(it, state.trump, ledSuit) }

            else -> cards.minBy { it.rank.order }
        }
    }

    /**
     * The strong player's choice: it remembers what has been played, so it
     * knows which of its cards are sure winners, feeds the five of hearts to a
     * partner who is safe, and buries the three of spades under the other side.
     */
    private fun hardPlay(
        state: KaiserState,
        seat: Int,
        cards: List<Card>,
        seen: Set<Card>,
        bidding: Boolean,
    ): Card {
        val trump = state.trump
        val hand = state.hands[seat]
        val unseen = Decks.kaiser().filter { it !in seen && it !in hand }
        val counters = setOf(FIVE_OF_HEARTS, THREE_OF_SPADES)

        fun isBoss(card: Card): Boolean {
            val mine = trickStrength(card, trump, card.suit)
            val cardIsTrump = trump != null && card.suit == trump
            return unseen.none { other ->
                (cardIsTrump || trump == null || other.suit != trump) &&
                    trickStrength(other, trump, card.suit) > mine
            }
        }

        if (state.trick.isEmpty()) {
            val plain = cards.filter { it !in counters }.ifEmpty { return cards.minBy { it.rank.order } }
            val myTrump = plain.filter { trump != null && it.suit == trump }
            val unseenTrump = unseen.count { trump != null && it.suit == trump }
            val bossTrump = myTrump.filter { isBoss(it) }.maxByOrNull { it.rank.order }
            if (bidding && unseenTrump > 0 && bossTrump != null) return bossTrump
            plain.filter { it !in myTrump && isBoss(it) }.maxByOrNull { it.rank.order }?.let { return it }
            if (bidding && unseenTrump > 0 && myTrump.size >= 2) return myTrump.maxBy { it.rank.order }
            if (bossTrump != null) return bossTrump
            val counts = hand.groupingBy { it.suit }.eachCount()
            val offSuit = plain.filter { it !in myTrump }.ifEmpty { plain }
            // The bidders draw a suit out; the defenders shorten one to ruff.
            return if (bidding) {
                offSuit.minWith(compareBy<Card>({ -(counts[it.suit] ?: 0) }, { it.rank.order }))
            } else {
                offSuit.minWith(compareBy<Card>({ counts[it.suit] ?: 0 }, { it.rank.order }))
            }
        }

        val ledSuit = state.trick.first().card.suit
        val best = state.trick.maxBy { trickStrength(it.card, trump, ledSuit) }
        val partnerWinning = partnerOf(best.seat) == seat
        val remaining = 4 - state.trick.size - 1
        val bestStrength = trickStrength(best.card, trump, ledSuit)
        val winners = cards.filter { trickStrength(it, trump, ledSuit) > bestStrength }
        val fiveOnTable = state.trick.any { it.card == FIVE_OF_HEARTS }
        val threeOnTable = state.trick.any { it.card == THREE_OF_SPADES }

        fun sure(card: Card): Boolean =
            remaining == 0 ||
                unseen.none { trickStrength(it, trump, ledSuit) > trickStrength(card, trump, ledSuit) }

        fun throwAway(): Card {
            val plain = cards.filter { it !in counters }
            if (plain.isNotEmpty()) return plain.minBy { it.rank.order }
            // Only counters left: the five belongs with partner, the three does not.
            return if (partnerWinning) cards.maxBy { it.rank.order } else cards.minBy { it.rank.order }
        }

        if (partnerWinning) {
            if (sure(best.card)) {
                // Partner has it: feed them the five of hearts if we can.
                if (FIVE_OF_HEARTS in cards && trickStrength(FIVE_OF_HEARTS, trump, ledSuit) <= bestStrength) {
                    return FIVE_OF_HEARTS
                }
                return throwAway()
            }
            if (!threeOnTable) {
                winners.filter { sure(it) }.minByOrNull { trickStrength(it, trump, ledSuit) }?.let { return it }
            }
            return throwAway()
        }

        // The other side is winning.
        if (threeOnTable) return throwAway()
        if (fiveOnTable && winners.isNotEmpty()) {
            val safe = winners.filter { sure(it) }
            return if (safe.isNotEmpty()) {
                safe.minBy { trickStrength(it, trump, ledSuit) }
            } else {
                winners.maxBy { trickStrength(it, trump, ledSuit) }
            }
        }
        // Bury the three under a trick the other side is certain to take.
        if (THREE_OF_SPADES in cards &&
            trickStrength(THREE_OF_SPADES, trump, ledSuit) <= bestStrength &&
            sure(best.card)
        ) {
            return THREE_OF_SPADES
        }
        if (winners.isNotEmpty()) {
            val safe = winners.filter { sure(it) }
            return (safe.ifEmpty { winners }).minBy { trickStrength(it, trump, ledSuit) }
        }
        return throwAway()
    }
}
