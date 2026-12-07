package org.prolibertate.games.ui.game

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.StringKey

import androidx.compose.runtime.Composable
import org.prolibertate.games.i18n.stringResource
import org.prolibertate.games.game.cards.Suit

/** The spoken name of a suit, for content descriptions. */
internal fun cardsaSuitNameRes(suit: Suit): StringKey = when (suit) {
    Suit.CLUBS -> Str.cardsa_suit_clubs
    Suit.DIAMONDS -> Str.cardsa_suit_diamonds
    Suit.HEARTS -> Str.cardsa_suit_hearts
    Suit.SPADES -> Str.cardsa_suit_spades
}

@Composable
internal fun cardsaSuitName(suit: Suit): String = stringResource(cardsaSuitNameRes(suit))
