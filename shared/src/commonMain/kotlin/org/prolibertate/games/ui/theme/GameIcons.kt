package org.prolibertate.games.ui.theme

import org.prolibertate.games.resources.*
import org.jetbrains.compose.resources.DrawableResource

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
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameDescriptor
import org.prolibertate.games.game.GameMenu

fun GameMenu.iconRes(): DrawableResource = when (this) {
    GameMenu.SOLITAIRE -> Res.drawable.ic_menu_solitaire
    GameMenu.TRICK_TAKING -> Res.drawable.ic_menu_trick_taking
    GameMenu.CARDS -> Res.drawable.ic_menu_cards
    GameMenu.BOARD -> Res.drawable.ic_menu_board
}

fun gameIconRes(gameId: String): DrawableResource = when (gameId) {
    GameCatalog.EUCHRE -> Res.drawable.ic_game_euchre
    GameCatalog.KAISER -> Res.drawable.ic_game_kaiser
    GameCatalog.PRESIDENT -> Res.drawable.ic_game_president
    GameCatalog.GOLF -> Res.drawable.ic_game_golf
    GameCatalog.WIZARD -> Res.drawable.ic_game_wizard
    GameCatalog.CRAZY_EIGHTS -> Res.drawable.ic_game_crazy8s
    GameCatalog.CORONATION -> Res.drawable.ic_game_coronation
    GameCatalog.CRIBBAGE -> Res.drawable.ic_game_cribbage
    GameCatalog.HEARTS -> Res.drawable.ic_game_hearts
    GameCatalog.KLONDIKE -> Res.drawable.ic_game_klondike
    GameCatalog.FREECELL -> Res.drawable.ic_game_freecell
    GameCatalog.SPIDER -> Res.drawable.ic_game_spider
    GameCatalog.PYRAMID -> Res.drawable.ic_game_pyramid
    GameCatalog.SEQUENCE -> Res.drawable.ic_game_sequence
    GameCatalog.MASTERMIND -> Res.drawable.ic_game_mastermind
    GameCatalog.BACKGAMMON -> Res.drawable.ic_game_backgammon
    GameCatalog.CHESS -> Res.drawable.ic_game_chess
    GameCatalog.CHECKERS -> Res.drawable.ic_game_checkers
    GameCatalog.MORRIS -> Res.drawable.ic_game_morris
    GameCatalog.PEG_SOLITAIRE -> Res.drawable.ic_game_pegsolitaire
    GameCatalog.YAHTZEE -> Res.drawable.ic_game_yahtzee
    GameCatalog.PIRATES -> Res.drawable.ic_game_pirates
    GameCatalog.TAYU -> Res.drawable.ic_game_tayu
    GameCatalog.CATAN -> Res.drawable.ic_game_catan
    GameCatalog.STARFARERS -> Res.drawable.ic_game_starfarers
    GameCatalog.MEOWDOKU -> Res.drawable.ic_game_meowdoku
    else -> Res.drawable.ic_menu_board
}

fun GameDescriptor.iconRes(): DrawableResource = gameIconRes(id)

/**
 * Rounded emblem badge used in menus, setup headers, resume cards, and lobby rows.
 */
@Composable
fun IconBadge(
    iconRes: DrawableResource,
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
