package org.prolibertate.games.game.yahtzee

import kotlinx.serialization.Serializable

/** What one finished game says about the local player's card. */
@Serializable
data class YahtzeeRecord(
    val total: Int,
    val gotBonus: Boolean,
    /** Yahtzees scored, counting the extra ones that earned the hundred. */
    val yahtzees: Int,
    /** Boxes written in as nothing. */
    val zeros: Int,
    val players: Int,
    val won: Boolean,
)

/** Builds the record of [seat]'s card in a finished game. Ties for first count as a win. */
fun recordOf(state: YahtzeeState, seat: Int): YahtzeeRecord {
    val card = state.cards[seat]
    val mine = state.totalFor(seat)
    val best = state.cards.indices.maxOf { state.totalFor(it) }
    return YahtzeeRecord(
        total = mine,
        gotBonus = card.upperBonus > 0,
        yahtzees = (if (card[YahtzeeCategory.YAHTZEE] == YAHTZEE_SCORE) 1 else 0) +
            state.yahtzeeBonuses[seat] / YAHTZEE_BONUS,
        zeros = card.boxes.count { it == 0 },
        players = state.cards.size,
        won = mine >= best,
    )
}

/** A game set against the ones before it. [rank] is 1 for a new best. */
data class YahtzeeComparison(
    val current: YahtzeeRecord,
    val previousGames: Int,
    val bestBefore: Int?,
    val averageBefore: Double?,
    val rank: Int,
    val gamesRanked: Int,
    val bonusRateBefore: Double?,
    val yahtzeesBefore: Int,
    val winRateBefore: Double?,
)

fun compareToHistory(previous: List<YahtzeeRecord>, current: YahtzeeRecord): YahtzeeComparison =
    YahtzeeComparison(
        current = current,
        previousGames = previous.size,
        bestBefore = previous.maxOfOrNull { it.total },
        averageBefore = previous.takeIf { it.isNotEmpty() }?.map { it.total }?.average(),
        rank = 1 + previous.count { it.total > current.total },
        gamesRanked = previous.size + 1,
        bonusRateBefore = previous.takeIf { it.isNotEmpty() }?.let { p -> p.count { it.gotBonus }.toDouble() / p.size },
        yahtzeesBefore = previous.sumOf { it.yahtzees },
        winRateBefore = previous.takeIf { it.isNotEmpty() }?.let { p -> p.count { it.won }.toDouble() / p.size },
    )
