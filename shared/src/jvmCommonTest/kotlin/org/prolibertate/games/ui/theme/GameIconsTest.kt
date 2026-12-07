package org.prolibertate.games.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.GameMenu

class GameIconsTest {

    @Test
    fun `every menu category has a distinct icon resource`() {
        val icons = GameMenu.entries.map { it.iconRes() }
        assertEquals(GameMenu.entries.size, icons.distinct().size)
    }

    @Test
    fun `every catalog game has a distinct icon resource`() {
        val icons = GameCatalog.all.map { it.iconRes() }
        assertEquals(GameCatalog.all.size, icons.distinct().size)
    }
}
