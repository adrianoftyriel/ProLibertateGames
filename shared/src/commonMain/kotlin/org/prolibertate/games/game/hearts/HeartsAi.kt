package org.prolibertate.games.game.hearts

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi
import kotlin.math.pow

/**
 * A Hearts player whose strength and temperament come from the seat's profile.
 *
 * MEDIUM (the default) avoids points rather than shooting the moon: it sheds
 * the queen of spades and the guards above her at the first opportunity, ducks
 * under whoever is winning a trick when it can, and takes a trick as cheaply as
 * possible when it cannot get out of the way.
 *
 * EASY plays the same plan but sometimes settles for a worse card in each
 * decision. HARD counts the penalty cards and spades that have been taken,
 * leads by risk, sheds by what is still dangerous, shoots the moon when its
 * hand and the table allow it and tries to break a moon somebody else is on.
 * It only uses its own hand and what the table has shown.
 */
class HeartsAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) : GameAi<HeartsState, HeartsMove> {

    override fun chooseMove(state: HeartsState, seat: Int, legal: List<HeartsMove>): HeartsMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val move = when (state.phase) {
            HeartsPhase.PASSING -> choosePass(state, seat, legal, profile)
            else -> choosePlay(state, seat, legal, profile)
        }
        return if (move in legal) move else legal.first()
    }

    // -----------------------------------------------------------------------
    // Passing
    // -----------------------------------------------------------------------

    private fun choosePass(
        state: HeartsState,
        seat: Int,
        legal: List<HeartsMove>,
        profile: AiProfile,
    ): HeartsMove {
        val hand = state.hands[seat]
        val wanted: Set<Card> = when (profile.level) {
            AiLevel.MEDIUM -> hand.sortedByDescending { passDanger(it, hand) }.take(PASS_SIZE).toSet()
            AiLevel.EASY -> easyPass(hand, profile)
            AiLevel.HARD -> hardPass(state, hand, profile)
        }
        // Prefer the exact bundle the heuristic asked for, but fall back rather
        // than fail: the caller's list is what the host will validate against.
        return legal.firstOrNull { it is PassCards && it.cards.toSet() == wanted } ?: legal.first()
    }

    private fun easyPass(hand: List<Card>, profile: AiProfile): Set<Card> {
        val ranked = hand.sortedByDescending { passDanger(it, hand) }
        val chosen = ranked.take(PASS_SIZE).toMutableList()
        if (profile.slips()) {
            // Keeps one of the cards it should have sent.
            val spare = ranked.drop(PASS_SIZE).take(4)
            if (spare.isNotEmpty()) {
                chosen[profile.random.nextInt(chosen.size)] = spare[profile.random.nextInt(spare.size)]
            }
        }
        return chosen.toSet()
    }

    private fun hardPass(state: HeartsState, hand: List<Card>, profile: AiProfile): Set<Card> {
        if (state.options.allowShootTheMoon && moonHand(hand, profile)) {
            // Keep every high card and heart, send the three smallest.
            val junk = hand.filter { !(it.suit == Suit.HEARTS && it.rank.order >= 10) }
                .sortedBy { it.rank.order }
            if (junk.size >= PASS_SIZE) return junk.take(PASS_SIZE).toSet()
        }
        return hand.sortedByDescending { passDanger(it, hand) + shortSuitBonus(it, hand) }
            .take(PASS_SIZE).toSet()
    }

    /** Sending away the last cards of a short suit makes a void, which is worth a lot when discarding. */
    private fun shortSuitBonus(card: Card, hand: List<Card>): Int {
        if (card.suit == Suit.HEARTS || card.suit == Suit.SPADES) return 0
        val length = hand.count { it.suit == card.suit }
        return if (length > 3) 0 else (4 - length) * 8
    }

    /** A hand worth trying to take all twenty-six with: lots of high cards and a heart suit to run. */
    private fun moonHand(hand: List<Card>, profile: AiProfile): Boolean {
        val hearts = hand.count { it.suit == Suit.HEARTS }
        if (hearts < 4) return false
        val strength = hand.count { it.rank.order >= Rank.QUEEN.order } +
            hand.count { it.suit == Suit.HEARTS && it.rank.order >= 9 }
        return strength >= profile.bolder(8.0, -2.0)
    }

    /**
     * How much a card wants to be somebody else's problem.
     *
     * The queen is the whole game, and the ace and king of spades are only
     * dangerous because they can be forced to capture her — so a long spade
     * holding, which gives room to duck, makes all three far less urgent.
     */
    private fun passDanger(card: Card, hand: List<Card>): Int {
        val spades = hand.count { it.suit == Suit.SPADES }
        val guarded = spades >= 5
        return when {
            card == QUEEN_OF_SPADES -> if (guarded) 45 else 100
            card.suit == Suit.SPADES && card.rank.order > Rank.QUEEN.order ->
                if (guarded) 30 else 90

            card.suit == Suit.HEARTS -> 40 + card.rank.order
            else -> card.rank.order
        }
    }

    // -----------------------------------------------------------------------
    // Playing
    // -----------------------------------------------------------------------

    private fun choosePlay(
        state: HeartsState,
        seat: Int,
        legal: List<HeartsMove>,
        profile: AiProfile,
    ): HeartsMove {
        val cards = legal.filterIsInstance<PlayCard>().map { it.card }
        if (cards.isEmpty()) return legal.first()
        val chosen = when (profile.level) {
            AiLevel.MEDIUM -> standardRanking(state, cards).first()
            AiLevel.EASY -> profile.pick(standardRanking(state, cards))
            AiLevel.HARD -> hardPlay(state, seat, cards, profile)
        }
        return PlayCard(if (chosen in cards) chosen else cards.first())
    }

    /** The standard plan's preferences, best first. */
    private fun standardRanking(state: HeartsState, cards: List<Card>): List<Card> =
        if (state.trick.isEmpty()) rankedLead(cards) else rankedFollow(state, cards)

    /**
     * Leads low, and keeps off spades while the queen is still unaccounted for —
     * leading a spade under her is how a seat ends up holding her.
     */
    private fun rankedLead(cards: List<Card>): List<Card> {
        val offSpades = cards.filter { it.suit != Suit.SPADES }.sortedBy { it.rank.order }
        val spades = cards.filter { it.suit == Suit.SPADES }.sortedBy { it.rank.order }
        return offSpades + spades
    }

    private fun rankedFollow(state: HeartsState, cards: List<Card>): List<Card> {
        val led = state.trick.first().card.suit
        val best = state.trick.maxOf { trickStrength(it.card, led) }
        val pot = pointsIn(state.trick.map { it.card })
        val last = state.trick.size == state.options.playerCount - 1

        val ducking = cards.filter { trickStrength(it, led) < best }
        if (ducking.isNotEmpty()) {
            // Safe under the current winner, so shed the most expensive card
            // that still loses.
            val rest = (cards - ducking.toSet()).sortedBy { it.rank.order }
            return ducking.sortedByDescending { it.rank.order + pointsOf(it) * 2 } + rest
        }

        // Every card left would take the trick. Playing last with nothing in the
        // pot means it costs nothing, so there is no reason to waste a high card
        // on it; otherwise take it as cheaply as possible.
        return if (last && pot == 0) {
            cards.sortedByDescending { it.rank.order }
        } else {
            cards.sortedBy { it.rank.order }
        }
    }

    // -----------------------------------------------------------------------
    // Hard play
    // -----------------------------------------------------------------------

    /** What this seat can legitimately know: its hand, and every card taken or on the table. */
    private class Memory(state: HeartsState, seat: Int) {
        val hand: List<Card> = state.hands[seat]
        val unseen: List<Card>

        init {
            val seen = HashSet<Card>()
            state.taken.forEach { seen.addAll(it) }
            state.trick.forEach { seen.add(it.card) }
            seen.addAll(hand)
            unseen = FULL_DECK.filter { it !in seen }
        }

        val queenUnseen: Boolean get() = QUEEN_OF_SPADES in unseen

        fun unseenIn(suit: Suit): Int = unseen.count { it.suit == suit }

        fun unseenHigher(card: Card): Int =
            unseen.count { it.suit == card.suit && it.rank.order > card.rank.order }
    }

    private fun hardPlay(state: HeartsState, seat: Int, cards: List<Card>, profile: AiProfile): Card {
        val mem = Memory(state, seat)
        if (isShooting(state, seat, mem, profile)) return shootPlay(state, cards, mem)
        return if (state.trick.isEmpty()) {
            hardLead(cards, mem, profile)
        } else {
            hardFollow(state, seat, cards, mem, profile)
        }
    }

    /** Holding every point so far, with a hand that can keep winning. */
    private fun isShooting(state: HeartsState, seat: Int, mem: Memory, profile: AiProfile): Boolean {
        if (!state.options.allowShootTheMoon) return false
        val all = pointsIn(state.taken.flatten())
        val mine = pointsIn(state.taken[seat])
        if (mine != all) return false
        if (mine == 0 && !moonHand(mem.hand, profile)) return false
        if (mem.hand.isEmpty()) return false
        val masters = mem.hand.count { mem.unseenHigher(it) == 0 }
        return masters.toDouble() / mem.hand.size >= profile.bolder(0.6, -0.15)
    }

    private fun shootPlay(state: HeartsState, cards: List<Card>, mem: Memory): Card {
        if (state.trick.isEmpty()) {
            val masters = cards.filter { mem.unseenHigher(it) == 0 }
            if (masters.isNotEmpty()) {
                return masters.sortedWith(
                    compareBy<Card> { it.suit == Suit.HEARTS }.thenByDescending { it.rank.order },
                ).first()
            }
            return cards.maxBy { it.rank.order }
        }
        val led = state.trick.first().card.suit
        val best = state.trick.maxOf { trickStrength(it.card, led) }
        val remaining = state.options.playerCount - state.trick.size - 1
        val winning = cards.filter { trickStrength(it, led) > best }
        if (winning.isNotEmpty()) {
            if (remaining == 0) return winning.minBy { it.rank.order }
            return winning.filter { mem.unseenHigher(it) == 0 }.minByOrNull { it.rank.order }
                ?: winning.maxBy { it.rank.order }
        }
        // Cannot win this one: lose it with a card that is not a point.
        return cards.minBy { pointsOf(it) * 100 + it.rank.order }
    }

    /** Another seat that has taken every penalty card so far and looks set to run the table. */
    private fun moonThreat(state: HeartsState, seat: Int): Int? {
        if (!state.options.allowShootTheMoon) return null
        val all = pointsIn(state.taken.flatten())
        if (all < 14 && !(state.trickNumber >= 6 && all >= 8)) return null
        return (0 until state.options.playerCount).firstOrNull {
            it != seat && pointsIn(state.taken[it]) == all
        }
    }

    private fun scoreLeader(state: HeartsState, seat: Int): Int? =
        (0 until state.options.playerCount).filter { it != seat }.minByOrNull { state.scores[it] }

    private fun hardLead(cards: List<Card>, mem: Memory, profile: AiProfile): Card {
        // A cautious seat weighs a trick it might win more heavily than a bold one.
        val weight = 1.0 - 0.25 * profile.style.boldness

        fun risk(card: Card): Double {
            val others = mem.unseenIn(card.suit)
            val higher = mem.unseenHigher(card)
            val winChance = if (others == 0) 1.0 else (1.0 - higher.toDouble() / others).pow(3.0)
            var points = 0.5
            if (card.suit == Suit.HEARTS) points += 2.0
            if (card.suit == Suit.SPADES && mem.queenUnseen) points += 13 * 0.3
            // A suit nobody else holds lets everyone dump on whoever wins it.
            if (others == 0) points += 3.0
            val shedding = if (winChance < 0.15) 0.05 * card.rank.order else 0.0
            return winChance * points * weight - shedding
        }
        return cards.minBy { risk(it) }
    }

    private fun hardFollow(
        state: HeartsState,
        seat: Int,
        cards: List<Card>,
        mem: Memory,
        profile: AiProfile,
    ): Card {
        val trick = state.trick
        val led = trick.first().card.suit
        val winner = trick.maxBy { trickStrength(it.card, led) }
        val best = trickStrength(winner.card, led)
        val pot = pointsIn(trick.map { it.card })
        val remaining = state.options.playerCount - trick.size - 1
        val winning = cards.filter { trickStrength(it, led) > best }
        val ducking = cards.filter { trickStrength(it, led) < best }
        val threat = moonThreat(state, seat)

        // Taking even a few points is far better than letting a moon through.
        if (threat != null && pot > 0 && winning.isNotEmpty()) {
            return winning.minBy { it.rank.order }
        }

        val void = cards.none { it.suit == led }
        if (void) return hardDischarge(state, seat, cards, mem, profile, winner.seat, threat)

        if (ducking.isNotEmpty()) {
            return ducking.maxBy { it.rank.order + pointsOf(it) * 2 }
        }
        // Forced to win. Last to play, the trick is taken whatever is played,
        // so spend the highest card; otherwise win as cheaply as possible.
        return if (remaining == 0) {
            cards.maxBy { it.rank.order }
        } else {
            cards.minBy { it.rank.order }
        }
    }

    /** Void in the led suit: throw away whatever is still dangerous to hold. */
    private fun hardDischarge(
        state: HeartsState,
        seat: Int,
        cards: List<Card>,
        mem: Memory,
        profile: AiProfile,
        winnerSeat: Int,
        threat: Int?,
    ): Card {
        val spoil = profile.style.spite >= 0.5 && winnerSeat == scoreLeader(state, seat)

        fun score(card: Card): Double {
            var s: Double = when {
                card == QUEEN_OF_SPADES -> 1000.0
                else -> card.rank.order.toDouble()
            }
            // The ace and king of spades only matter while the queen is out there.
            if (card.suit == Suit.SPADES && card.rank.order > Rank.QUEEN.order && mem.queenUnseen) s += 200
            if (card.suit == Suit.HEARTS) s += 100
            if (pointsOf(card) == 0 && mem.hand.count { it.suit == card.suit } <= 2) s += 10
            if (spoil && pointsOf(card) > 0) s += 300
            // Do not feed a seat that is running for the moon.
            if (threat != null && winnerSeat == threat && pointsOf(card) > 0) s -= 2000
            return s
        }
        return cards.maxBy { score(it) }
    }

    private companion object {
        val FULL_DECK: List<Card> = Suit.entries.flatMap { suit -> Rank.standard.map { Card(it, suit) } }
    }
}
