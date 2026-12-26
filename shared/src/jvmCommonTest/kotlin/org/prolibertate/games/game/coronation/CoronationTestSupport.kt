package org.prolibertate.games.game.coronation

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.coronation.CoronationRank.*
import org.prolibertate.games.game.coronation.CoronationSuit.*

internal fun config(
    players: Int = 4,
    seed: Long = 7L,
    tieBreaker: Boolean = false,
): TableConfig = TableConfig(
    gameId = GameCatalog.CORONATION,
    seats = (0 until players).map { PlayerSlot(it, "P$it", PlayerKind.AI, it) },
    optionsJson = Json.encodeToString(CoronationOptions(players, tieBreaker)),
    seed = seed,
)

/** A hand-built card, numbered from [id] so the cards in one test never collide. */
internal class Dealer(private var next: Int = 1000) {
    fun card(rank: CoronationRank, suit: CoronationSuit?): CoronationCard =
        CoronationCard(next++, rank, suit)

    fun joker(): CoronationCard = card(JOKER, null)

    /** Parses "3H 10S JK" into cards. */
    fun cards(text: String): List<CoronationCard> = text.trim().split(Regex("\\s+")).map { token ->
        if (token == "JK") return@map joker()
        val suitChar = token.last()
        val rankText = token.dropLast(1)
        val suit = when (suitChar) {
            'H' -> HEARTS
            'S' -> SPADES
            'C' -> CLUBS
            'D' -> DIAMONDS
            'T' -> STARS
            else -> error("bad suit in $token")
        }
        card(CoronationRank.entries.first { it.short == rankText }, suit)
    }
}

internal fun run(cards: List<CoronationCard>) = CoronationMeld(CoronationMeldType.RUN, cards)
internal fun book(cards: List<CoronationCard>) = CoronationMeld(CoronationMeldType.BOOK, cards)
