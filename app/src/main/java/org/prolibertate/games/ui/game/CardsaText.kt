package org.prolibertate.games.ui.game

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.prolibertate.games.R
import org.prolibertate.games.game.cards.Suit

/** The spoken name of a suit, for content descriptions. */
@StringRes
internal fun cardsaSuitNameRes(suit: Suit): Int = when (suit) {
    Suit.CLUBS -> R.string.cardsa_suit_clubs
    Suit.DIAMONDS -> R.string.cardsa_suit_diamonds
    Suit.HEARTS -> R.string.cardsa_suit_hearts
    Suit.SPADES -> R.string.cardsa_suit_spades
}

@Composable
internal fun cardsaSuitName(suit: Suit): String = stringResource(cardsaSuitNameRes(suit))
