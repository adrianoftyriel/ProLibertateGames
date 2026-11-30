package org.prolibertate.games.ui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.R
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameDescriptor
import org.prolibertate.games.game.GameMenu

@DrawableRes
fun GameMenu.iconRes(): Int = when (this) {
    GameMenu.SOLITAIRE -> R.drawable.ic_menu_solitaire
    GameMenu.TRICK_TAKING -> R.drawable.ic_menu_trick_taking
    GameMenu.CARDS -> R.drawable.ic_menu_cards
    GameMenu.BOARD -> R.drawable.ic_menu_board
}

@DrawableRes
fun gameIconRes(gameId: String): Int = when (gameId) {
    GameCatalog.EUCHRE -> R.drawable.ic_game_euchre
    GameCatalog.KAISER -> R.drawable.ic_game_kaiser
    GameCatalog.PRESIDENT -> R.drawable.ic_game_president
    GameCatalog.GOLF -> R.drawable.ic_game_golf
    GameCatalog.WIZARD -> R.drawable.ic_game_wizard
    GameCatalog.CRAZY_EIGHTS -> R.drawable.ic_game_crazy8s
    GameCatalog.CRIBBAGE -> R.drawable.ic_game_cribbage
    GameCatalog.HEARTS -> R.drawable.ic_game_hearts
    GameCatalog.KLONDIKE -> R.drawable.ic_game_klondike
    GameCatalog.FREECELL -> R.drawable.ic_game_freecell
    GameCatalog.SPIDER -> R.drawable.ic_game_spider
    GameCatalog.PYRAMID -> R.drawable.ic_game_pyramid
    GameCatalog.SEQUENCE -> R.drawable.ic_game_sequence
    GameCatalog.MASTERMIND -> R.drawable.ic_game_mastermind
    GameCatalog.BACKGAMMON -> R.drawable.ic_game_backgammon
    GameCatalog.CHESS -> R.drawable.ic_game_chess
    GameCatalog.CHECKERS -> R.drawable.ic_game_checkers
    GameCatalog.MORRIS -> R.drawable.ic_game_morris
    GameCatalog.PEG_SOLITAIRE -> R.drawable.ic_game_pegsolitaire
    GameCatalog.YAHTZEE -> R.drawable.ic_game_yahtzee
    GameCatalog.PIRATES -> R.drawable.ic_game_pirates
    GameCatalog.TAYU -> R.drawable.ic_game_tayu
    GameCatalog.CATAN -> R.drawable.ic_game_catan
    GameCatalog.MEOWDOKU -> R.drawable.ic_game_meowdoku
    else -> R.drawable.ic_menu_board
}

@DrawableRes
fun GameDescriptor.iconRes(): Int = gameIconRes(id)

/**
 * Rounded emblem badge used in menus, setup headers, resume cards, and lobby rows.
 */
@Composable
fun IconBadge(
    @DrawableRes iconRes: Int,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}
