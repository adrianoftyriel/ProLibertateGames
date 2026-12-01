package org.prolibertate.games.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.chess.Piece
import org.prolibertate.games.game.chess.PieceKind

class BoardArtAssetsTest {

    @Test
    fun `every chess piece kind and colour maps to a distinct non-zero drawable`() {
        val drawables = PieceKind.entries.flatMap { kind ->
            listOf(true, false).map { white ->
                chessPieceIconRes(Piece(kind = kind, white = white))
            }
        }
        assertEquals(12, drawables.size)
        assertTrue(drawables.all { it != 0 })
        assertEquals(12, drawables.distinct().size)
    }

    @Test
    fun `meowdokuCatIconRes maps 0 through 9 to distinct non-zero drawables and wraps safely`() {
        val baseIcons = (0..9).map { region -> meowdokuCatIconRes(region) }
        assertEquals(10, baseIcons.size)
        assertTrue(baseIcons.all { it != 0 })
        assertEquals(10, baseIcons.distinct().size)

        assertEquals(baseIcons[9], meowdokuCatIconRes(-1))
        assertEquals(baseIcons[0], meowdokuCatIconRes(10))
        assertEquals(baseIcons[5], meowdokuCatIconRes(25))
    }
}
