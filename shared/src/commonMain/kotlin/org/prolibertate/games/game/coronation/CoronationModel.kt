package org.prolibertate.games.game.coronation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CoronationOptions(
    val playerCount: Int = 4,
    /**
     * When the lowest total after the last round is shared, the players who
     * share it play one more round, six cards each with sixes wild.
     */
    val tieBreakerRound: Boolean = false,
) {
    init {
        require(playerCount in 2..7) { "Coronation seats two to seven" }
    }
}

/**
 * The five suits of the Coronation deck. Kept apart from the four-suit
 * [org.prolibertate.games.game.cards.Suit], which every other card game builds
 * its pack from.
 */
@Serializable
enum class CoronationSuit(val symbol: String) {
    STARS("★"),
    HEARTS("♥"),
    CLUBS("♣"),
    SPADES("♠"),
    DIAMONDS("♦"),
}

/** Threes up to kings: there are no aces and no twos. [JOKER] belongs to no suit. */
@Serializable
enum class CoronationRank(val value: Int, val short: String) {
    THREE(3, "3"),
    FOUR(4, "4"),
    FIVE(5, "5"),
    SIX(6, "6"),
    SEVEN(7, "7"),
    EIGHT(8, "8"),
    NINE(9, "9"),
    TEN(10, "10"),
    JACK(11, "J"),
    QUEEN(12, "Q"),
    KING(13, "K"),
    JOKER(0, "JK"),
    ;

    companion object {
        /** The suited ranks, low to high. */
        val suited: List<CoronationRank> get() = entries.filter { it != JOKER }

        fun byValue(value: Int): CoronationRank =
            entries.first { it.value == value && it != JOKER }
    }
}

/**
 * One card of the 116-card double deck. The [id] is unique across the whole
 * deck, so two eights of hearts — or two jokers — can always be told apart in a
 * hand, a meld or a selection.
 */
@Serializable
data class CoronationCard(
    val id: Int,
    val rank: CoronationRank,
    /** Null exactly when the card is a joker. */
    val suit: CoronationSuit?,
) {
    init {
        require(isJoker == (suit == null)) { "Only jokers have no suit" }
    }

    val isJoker: Boolean get() = rank == CoronationRank.JOKER

    /** Jokers are wild in every round; so is the round's rotating rank. */
    fun isWild(wildRank: CoronationRank): Boolean = isJoker || rank == wildRank

    /** What the card costs when it is left in the hand. */
    fun points(wildRank: CoronationRank): Int = when {
        isJoker -> JOKER_POINTS
        rank == wildRank -> WILD_POINTS
        else -> rank.value
    }

    val label: String get() = if (isJoker) rank.short else "${rank.short}${suit?.symbol.orEmpty()}"

    override fun toString(): String = label

    companion object {
        const val JOKER_POINTS = 50
        const val WILD_POINTS = 20
    }
}

@Serializable
enum class CoronationMeldType { BOOK, RUN }

@Serializable
data class CoronationMeld(val type: CoronationMeldType, val cards: List<CoronationCard>)

@Serializable
enum class CoronationPhase {
    PLAYING,

    /** Somebody has gone out: every other seat gets exactly one more turn. */
    FINAL_TURNS,
    ROUND_OVER,
    GAME_OVER,
}

@Serializable
enum class CoronationTurnStep { DRAW, DISCARD }

@Serializable
data class CoronationState(
    val options: CoronationOptions,
    val seed: Long,
    /** 0..10; the tie-breaker round is numbered 11. */
    val round: Int,
    val isTieBreaker: Boolean = false,
    /** Seats dealt in this round: everyone, except in a tie-breaker. */
    val activeSeats: List<Int>,
    val dealer: Int,
    val phase: CoronationPhase,
    val turnStep: CoronationTurnStep,
    val turn: Int,
    val firstOutSeat: Int? = null,
    /** Seats other than [firstOutSeat] that have had their last turn. */
    val finishedFinalTurnSeats: List<Int> = emptyList(),
    val hands: List<List<CoronationCard>>,
    val handCounts: List<Int>,
    val drawPile: List<CoronationCard>,
    val drawPileCount: Int,
    val discardPile: List<CoronationCard>,
    /** Melds each seat has laid down this round. */
    val laidMelds: List<List<CoronationMeld>>,
    /** What each seat was left holding once it had laid down. */
    val unusedCards: List<List<CoronationCard>>,
    val scores: List<Int>,
    val roundScores: List<Int>,
    val roundHistory: List<List<Int>> = emptyList(),
    /** How many times the discards have been shuffled back in; seeds the next shuffle. */
    val reshuffleCount: Int = 0,
    /** Discards made in this round before anyone went out; see [CoronationRules.MAX_LAPS]. */
    val turnCount: Int = 0,
    val log: List<String> = emptyList(),
) {
    /** Cards each active seat is dealt this round. */
    val cardsDealt: Int get() = if (isTieBreaker) TIE_BREAKER_CARDS else round + 3

    val wildRank: CoronationRank get() = CoronationRank.byValue(cardsDealt)

    val totalRounds: Int get() = TOTAL_ROUNDS

    /** Seats with the lowest total, which is everyone who has won or tied. */
    val leaders: List<Int>
        get() {
            val pool = activeSeats.ifEmpty { scores.indices.toList() }
            val best = pool.minOfOrNull { scores[it] } ?: return emptyList()
            return pool.filter { scores[it] == best }
        }

    companion object {
        const val TOTAL_ROUNDS = 11
        const val TIE_BREAKER_CARDS = 6
    }
}

@Serializable
sealed interface CoronationMove

@Serializable
@SerialName("draw_stock")
data object DrawStock : CoronationMove

@Serializable
@SerialName("draw_discard")
data object DrawDiscard : CoronationMove

@Serializable
@SerialName("discard")
data class Discard(val cardId: Int) : CoronationMove

/** Lay the whole remaining hand down in melds, and discard [discardCardId]. */
@Serializable
@SerialName("go_out")
data class GoOut(val discardCardId: Int, val melds: List<CoronationMeld>) : CoronationMove

/** A last turn after someone else has gone out: lay down whatever forms melds. */
@Serializable
@SerialName("finish_final")
data class FinishFinalTurn(val discardCardId: Int, val melds: List<CoronationMeld>) : CoronationMove
