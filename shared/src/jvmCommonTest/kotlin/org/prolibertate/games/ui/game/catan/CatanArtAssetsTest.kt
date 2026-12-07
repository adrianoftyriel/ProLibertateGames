package org.prolibertate.games.ui.game.catan

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.catan.Commodity
import org.prolibertate.games.game.catan.DevCardType
import org.prolibertate.games.game.catan.EventFace
import org.prolibertate.games.game.catan.Good
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.catan.Track

class CatanArtAssetsTest {

    @Test
    fun `all resource commodity good build dev track and event drawables map cleanly`() {
        val resourceIcons = Resource.entries.map { it.iconRes() }
        assertEquals(5, resourceIcons.size)
        assertEquals(5, resourceIcons.distinct().size)

        val commodityIcons = Commodity.entries.map { it.iconRes() }
        assertEquals(3, commodityIcons.size)
        assertEquals(3, commodityIcons.distinct().size)
        assertTrue(resourceIcons.toSet().intersect(commodityIcons.toSet()).isEmpty())

        val goodIcons = Good.entries.map { it.iconRes() }
        assertEquals(8, goodIcons.size)
        assertEquals(8, goodIcons.distinct().size)

        val buildIcons = BuildKind.entries.map { it.iconRes() }
        assertEquals(10, buildIcons.size)
        assertEquals(10, buildIcons.distinct().size)

        val devIcons = DevCardType.entries.map { it.iconRes() }
        assertEquals(5, devIcons.size)
        assertEquals(5, devIcons.distinct().size)

        val trackIcons = Track.entries.map { it.iconRes() }
        assertEquals(3, trackIcons.size)
        assertEquals(3, trackIcons.distinct().size)

        val eventIcons = EventFace.entries.map { it.iconRes() }
        assertEquals(4, eventIcons.size)
        assertNotEquals(EventFace.SHIP.iconRes(), EventFace.TRADE.iconRes())
        assertEquals(EventFace.TRADE.iconRes(), EventFace.POLITICS.iconRes())
        assertEquals(EventFace.TRADE.iconRes(), EventFace.SCIENCE.iconRes())
    }

    @Test
    fun `seatCrest maps 4 seats uniquely and wraps safely`() {
        val crests = (0..3).map { seatCrest(it) }
        assertEquals(4, crests.distinct().size)
        assertEquals(crests[3], seatCrest(-1))
        assertEquals(crests[0], seatCrest(4))
        assertEquals(crests[3], seatCrest(7))
    }

    @Test
    fun `seatInkColor picks dark ink on white seat and white ink on deep seats`() {
        assertEquals(Color(0xFF1B1B1B), seatInkColor(Color(0xFFF5F5F5)))
        assertEquals(Color.White, seatInkColor(Color(0xFF1565C0)))
        assertEquals(Color.White, seatInkColor(Color(0xFF8E24AA)))
    }
}
