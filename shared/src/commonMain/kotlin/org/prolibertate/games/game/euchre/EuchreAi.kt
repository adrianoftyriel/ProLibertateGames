package org.prolibertate.games.game.euchre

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
 * A heuristic Euchre opponent.
 *
 * It does not look at anybody else's cards and it does not search — it counts
 * trump, respects its partner, and plays the cheapest card that does the job.
 * That is enough to be a reasonable table opponent without pretending to be a
 * solver.
 */
class EuchreAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<EuchreState, EuchreMove> {

    /**
     * Thresholds are calibrated against the score an average five-card hand
     * earns from [handValue], which sits around 11. A threshold near that mean
     * means every seat bids and the card is never turned down — see
     * EuchreBiddingRateTest, which pins the resulting order-up rate.
     */
    private companion object {
        const val BID_THRESHOLD = 24.0
        const val ALONE_THRESHOLD = 32.0
    }

    /** Cards this AI has watched played in the current hand, per seat it plays. */
    private val memory = HashMap<Int, SeenCards>()
    private val memoryLock = PlatformLock()

    private class SeenCards {
        var key: Long = Long.MIN_VALUE
        val cards = HashSet<Card>()
    }

    /** Public information only: cards that have appeared on the table this hand. */
    private fun observe(state: EuchreState, seat: Int): Set<Card> = memoryLock.withLock {
        val seen = memory.getOrPut(seat) { SeenCards() }
        val key = state.seed * 1_000_003L + state.handNumber
        if (key != seen.key || state.phase == EuchrePhase.BID_ROUND_1) {
            seen.key = key
            seen.cards.clear()
        }
        state.trick.forEach { seen.cards.add(it.card) }
        state.completedTrick.forEach { seen.cards.add(it.card) }
        state.turnedDown?.let { seen.cards.add(it) }
        seen.cards.removeAll(state.hands[seat].toSet())
        seen.cards.toSet()
    }

    override fun chooseMove(state: EuchreState, seat: Int, legal: List<EuchreMove>): EuchreMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val seen = if (profile.level == AiLevel.HARD) observe(state, seat) else emptySet()
        val move = try {
            when (state.phase) {
                EuchrePhase.BID_ROUND_1 -> chooseBidRound1(state, seat, legal, profile)
                EuchrePhase.BID_ROUND_2 -> chooseBidRound2(state, seat, legal, profile)
                EuchrePhase.DEALER_DISCARD -> chooseDiscard(state, legal, profile)
                EuchrePhase.PLAYING -> choosePlay(state, seat, legal, profile, seen)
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

    /**
     * Rates a hand for a candidate trump suit. Bowers and trump length carry
     * the hand; off-suit aces are worth a trick more often than not.
     */
    private fun handValue(hand: List<Card>, trump: Suit): Int {
        var value = 0
        var trumpCount = 0
        for (card in hand) {
            value += when {
                isRightBower(card, trump) -> 10
                isLeftBower(card, trump) -> 8
                isTrumpCard(card, trump) -> 4 + (card.rank.order - Rank.NINE.order) / 2
                card.rank == Rank.ACE -> 3
                card.rank == Rank.KING -> 1
                else -> 0
            }
            if (isTrumpCard(card, trump)) trumpCount++
        }
        // A void is a chance to trump in — but only while there is trump left
        // to do it with. Counting voids on a trumpless hand was inflating
        // exactly the weak hands that should be passing.
        if (trumpCount >= 2) {
            val sideSuits = Suit.entries.filter { it != trump }
            value += sideSuits.count { suit -> hand.none { effectiveSuit(it, trump) == suit } } * 2
        }
        return value
    }

    /** The five-card hand left after the dealer picks up [upCard] and discards the least useful card. */
    private fun bestAfterPickup(hand: List<Card>, upCard: Card, trump: Suit): Int {
        val six = hand + upCard
        return six.maxOf { dropped -> handValue(six - dropped, trump) }
    }

    /** A hand worth playing without a partner: real trump length with a bower to lead it. */
    private fun soundAlone(hand: List<Card>, trump: Suit): Boolean {
        val trumps = hand.count { isTrumpCard(it, trump) }
        val bower = hand.any { isRightBower(it, trump) || isLeftBower(it, trump) }
        return trumps >= 3 && bower
    }

    /** Easy misjudges how good its hand is. */
    private fun misjudge(value: Int, profile: AiProfile): Int =
        if (profile.level == AiLevel.EASY) value + profile.random.nextInt(-5, 6) else value

    private fun chooseBidRound1(
        state: EuchreState,
        seat: Int,
        legal: List<EuchreMove>,
        profile: AiProfile,
    ): EuchreMove {
        val upCard = state.upCard ?: return Pass
        val trump = upCard.suit
        val isDealer = seat == state.dealer
        val partnerDealer = partnerOf(seat) == state.dealer
        val hard = profile.level == AiLevel.HARD

        // If our partner is the dealer they gain the turn card, and if we are
        // the dealer we gain it ourselves — both make the hand stronger than it
        // looks. Ordering up into an opponent dealer instead hands them a card.
        val owned = if (isDealer) state.hands[seat] + upCard else state.hands[seat]
        var value = when {
            isDealer && hard -> bestAfterPickup(state.hands[seat], upCard, trump) + 3
            else -> handValue(owned, trump)
        }
        if (partnerDealer) value += 2
        if (!isDealer && !partnerDealer) {
            value -= 2
            // An opposing dealer who picks up a jack gets a bower out of our bid.
            if (hard && upCard.rank == Rank.JACK) value -= 2
        }
        value = misjudge(value, profile)

        val bidThreshold = profile.bolder(BID_THRESHOLD, -3.0)
        var aloneThreshold = profile.bolder(ALONE_THRESHOLD, -3.0)
        if (profile.level == AiLevel.EASY) aloneThreshold += 4.0

        val alone = OrderUp(alone = true)
        if (value >= aloneThreshold && legal.contains(alone) && (!hard || soundAlone(owned, trump))) {
            return alone
        }
        val order = OrderUp(alone = false)
        if (value >= bidThreshold && legal.contains(order)) return order
        return if (legal.contains(Pass)) Pass else legal.first()
    }

    private fun chooseBidRound2(
        state: EuchreState,
        seat: Int,
        legal: List<EuchreMove>,
        profile: AiProfile,
    ): EuchreMove {
        val hand = state.hands[seat]
        val callable = legal.filterIsInstance<CallTrump>()
        if (callable.isEmpty()) return legal.first()
        val plain = callable.filter { !it.alone }

        val best: CallTrump
        val bestValue: Int
        if (profile.level == AiLevel.EASY) {
            val noisy = plain.associateWith { handValue(hand, it.suit) + profile.random.nextInt(-5, 6) }
            val ranked = plain.sortedByDescending { noisy.getValue(it) }
            best = if (ranked.isEmpty()) callable.first() else profile.pick(ranked)
            bestValue = noisy[best] ?: handValue(hand, best.suit)
        } else {
            best = plain.maxByOrNull { handValue(hand, it.suit) } ?: callable.first()
            bestValue = handValue(hand, best.suit)
        }

        val bidThreshold = profile.bolder(BID_THRESHOLD, -3.0)
        var aloneThreshold = profile.bolder(ALONE_THRESHOLD, -3.0)
        if (profile.level == AiLevel.EASY) aloneThreshold += 4.0

        val alone = callable.firstOrNull { it.alone && it.suit == best.suit }
        val alonePlausible = profile.level != AiLevel.HARD || soundAlone(hand, best.suit)
        if (alone != null && bestValue >= aloneThreshold && alonePlausible) return alone
        if (bestValue >= bidThreshold) return best
        // Stuck as dealer with a bad hand: name the least-bad suit anyway.
        return if (legal.contains(Pass)) Pass else best
    }

    private fun chooseDiscard(
        state: EuchreState,
        legal: List<EuchreMove>,
        profile: AiProfile,
    ): EuchreMove {
        val trump = requireNotNull(state.trump)
        val discards = legal.filterIsInstance<Discard>()
        // Prefer to void a side suit entirely; otherwise throw the lowest card.
        val hand = state.hands[state.dealer]
        val suitCounts = hand.groupingBy { effectiveSuit(it, trump) }.eachCount()
        fun keepScore(discard: Discard): Int {
            val card = discard.card
            val suit = effectiveSuit(card, trump)
            val trumpPenalty = if (suit == trump) 1000 else 0
            val singletonBonus = if (suitCounts[suit] == 1 && card.rank != Rank.ACE) -20 else 0
            return trumpPenalty + singletonBonus + card.rank.order
        }
        return when (profile.level) {
            AiLevel.HARD -> discards
                .sortedWith(
                    compareByDescending<Discard> { handValue(hand - it.card, trump) }
                        .thenBy { keepScore(it) },
                )
                .first()
            AiLevel.EASY -> profile.pick(discards.sortedBy { keepScore(it) })
            AiLevel.MEDIUM -> discards.minByOrNull { keepScore(it) } ?: discards.first()
        }
    }

    // -----------------------------------------------------------------------
    // Card play
    // -----------------------------------------------------------------------

    private fun choosePlay(
        state: EuchreState,
        seat: Int,
        legal: List<EuchreMove>,
        profile: AiProfile,
        seen: Set<Card>,
    ): EuchreMove {
        val trump = requireNotNull(state.trump)
        val cards = legal.filterIsInstance<PlayCard>().map { it.card }
        if (cards.size == 1) return PlayCard(cards.first())

        val maker = state.maker
        val defending = maker != null && teamOf(maker) != teamOf(seat)
        val makerSide = maker != null && teamOf(maker) == teamOf(seat)
        // A spoiler on the defence leads trump to cut the maker's trump down.
        val spiteful = defending && profile.style.spite >= 0.5

        val best = if (profile.level == AiLevel.HARD) {
            hardPlay(state, seat, cards, trump, seen, makerSide, spiteful)
        } else {
            standardPlay(state, seat, cards, trump, spiteful, profile)
        }
        if (profile.level != AiLevel.EASY) return PlayCard(best)

        // Easy sometimes burns a high card it should have kept.
        val ranked = listOf(best) + (cards - best).sortedByDescending { trumpStrength(it, trump) }
        return PlayCard(profile.pick(ranked))
    }

    private fun standardPlay(
        state: EuchreState,
        seat: Int,
        cards: List<Card>,
        trump: Suit,
        spiteful: Boolean,
        profile: AiProfile,
    ): Card {
        if (state.trick.isEmpty()) return chooseLead(cards, trump, spiteful)

        val ledSuit = effectiveSuit(state.trick.first().card, trump)
        val bestSoFar = state.trick.maxBy { trickStrength(it.card, trump, ledSuit) }
        val partnerWinning = partnerOf(bestSoFar.seat) == seat
        val lastToPlay = state.trick.size == state.activeSeatCount - 1

        // Partner already has it and we are last: never waste a good card.
        // (Easy sometimes forgets and overtakes anyway.)
        if (partnerWinning && lastToPlay && !profile.slips()) {
            return lowest(cards, trump, ledSuit)
        }

        val bestStrength = trickStrength(bestSoFar.card, trump, ledSuit)
        val winners = cards.filter { trickStrength(it, trump, ledSuit) > bestStrength }
        return when {
            // Take it as cheaply as we can.
            winners.isNotEmpty() && (!partnerWinning || !lastToPlay || profile.level == AiLevel.EASY) ->
                winners.minBy { trickStrength(it, trump, ledSuit) }

            else -> lowest(cards, trump, ledSuit)
        }
    }

    /**
     * The strong player's choice. It remembers which cards have gone, so it
     * knows when a card is the best one left, and it lets a partner who is
     * already safe take the trick.
     */
    private fun hardPlay(
        state: EuchreState,
        seat: Int,
        cards: List<Card>,
        trump: Suit,
        seen: Set<Card>,
        makerSide: Boolean,
        spiteful: Boolean,
    ): Card {
        val hand = state.hands[seat]
        // Cards that could still be in somebody else's hand.
        val unseen = Decks.euchre(state.options.deckSize).filter { it !in seen && it !in hand }
        val unseenTrump = unseen.count { isTrumpCard(it, trump) }

        /** No unseen card of its suit beats it; trump is ignored for a side-suit card. */
        fun isBoss(card: Card): Boolean {
            val led = effectiveSuit(card, trump)
            val mine = trickStrength(card, trump, led)
            val cardIsTrump = isTrumpCard(card, trump)
            return unseen.none { other ->
                (cardIsTrump || !isTrumpCard(other, trump)) && trickStrength(other, trump, led) > mine
            }
        }

        if (state.trick.isEmpty()) {
            val myTrump = cards.filter { isTrumpCard(it, trump) }
            val off = cards.filter { !isTrumpCard(it, trump) }
            val bossTrump = myTrump.filter { isBoss(it) }.maxByOrNull { trumpStrength(it, trump) }
            if (unseenTrump > 0 && bossTrump != null && (makerSide || myTrump.size >= 2)) return bossTrump
            if (unseenTrump > 0 && makerSide && myTrump.size >= 3) {
                return myTrump.maxBy { trumpStrength(it, trump) }
            }
            if (unseenTrump > 0 && spiteful && myTrump.size >= 2) {
                return myTrump.maxBy { trumpStrength(it, trump) }
            }
            val bossOff = off.filter { isBoss(it) }.maxByOrNull { it.rank.order }
            if (bossOff != null) return bossOff
            if (bossTrump != null) return bossTrump
            if (off.isEmpty()) return cards.maxBy { trumpStrength(it, trump) }
            if (makerSide) return chooseLead(cards, trump, false)
            // On the defence with nothing sure: lead low from the shortest suit,
            // which keeps the aces and sets up a ruff.
            val counts = hand.groupingBy { effectiveSuit(it, trump) }.eachCount()
            return off.minWith(
                compareBy<Card>({ counts[effectiveSuit(it, trump)] ?: 0 }, { it.rank.order }),
            )
        }

        val ledSuit = effectiveSuit(state.trick.first().card, trump)
        val bestSoFar = state.trick.maxBy { trickStrength(it.card, trump, ledSuit) }
        val partnerWinning = partnerOf(bestSoFar.seat) == seat
        val remaining = state.activeSeatCount - state.trick.size - 1
        val bestStrength = trickStrength(bestSoFar.card, trump, ledSuit)
        val winners = cards.filter { trickStrength(it, trump, ledSuit) > bestStrength }

        fun safe(card: Card): Boolean =
            remaining == 0 ||
                unseen.none { trickStrength(it, trump, ledSuit) > trickStrength(card, trump, ledSuit) }

        fun throwAway(): Card {
            // A card that neither follows nor trumps costs nothing; shed the
            // lowest one that is not a sure winner later.
            val junk = cards.filter { trickStrength(it, trump, ledSuit) == 0 }
            if (junk.isNotEmpty()) {
                return junk.minBy { it.rank.order + if (isBoss(it)) 100 else 0 }
            }
            return lowest(cards, trump, ledSuit)
        }

        if (partnerWinning) {
            val partnerSecure = remaining == 0 ||
                unseen.none { trickStrength(it, trump, ledSuit) > bestStrength }
            if (partnerSecure) return throwAway()
            // Partner may yet be beaten: back them with a side-suit card, but do
            // not spend trump on top of their lead.
            val backing = winners.filter { !isTrumpCard(it, trump) }
                .minByOrNull { trickStrength(it, trump, ledSuit) }
            return backing ?: throwAway()
        }
        if (winners.isNotEmpty()) {
            val sure = winners.filter { safe(it) }
            return (sure.ifEmpty { winners }).minBy { trickStrength(it, trump, ledSuit) }
        }
        return throwAway()
    }

    private fun chooseLead(cards: List<Card>, trump: Suit, spiteTrump: Boolean): Card {
        // Right bower up front pulls trump and protects the left.
        cards.firstOrNull { isRightBower(it, trump) }?.let { return it }
        if (spiteTrump) {
            val trumps = cards.filter { isTrumpCard(it, trump) }
            if (trumps.size >= 2) return trumps.maxBy { trumpStrength(it, trump) }
        }
        // Off-suit aces are most likely to survive early.
        cards.filter { !isTrumpCard(it, trump) && it.rank == Rank.ACE }
            .maxByOrNull { it.rank.order }
            ?.let { return it }
        val offSuit = cards.filter { !isTrumpCard(it, trump) }
        if (offSuit.isNotEmpty()) return offSuit.maxBy { it.rank.order }
        return cards.maxBy { trumpStrength(it, trump) }
    }

    private fun lowest(cards: List<Card>, trump: Suit, ledSuit: Suit): Card =
        cards.minBy { trickStrength(it, trump, ledSuit).takeIf { s -> s > 0 } ?: it.rank.order }
}
