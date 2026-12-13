package org.prolibertate.games.score

import org.junit.Test
import org.junit.Assert.assertEquals

class RecentNamesTest {
    @Test
    fun newestComesFirst() {
        assertEquals(listOf("Bo", "Al"), RecentNames.with(listOf("Al"), "Bo"))
    }

    @Test
    fun repeatMovesToFrontIgnoringCase() {
        assertEquals(listOf("al", "Bo"), RecentNames.with(listOf("Bo", "Al"), " al "))
    }

    @Test
    fun blankChangesNothing() {
        assertEquals(listOf("Al"), RecentNames.with(listOf("Al"), "   "))
    }

    @Test
    fun keepsOnlyTen() {
        val names = (1..10).map { "n$it" }
        val result = RecentNames.with(names, "new")
        assertEquals(10, result.size)
        assertEquals("new", result.first())
        assertEquals("n9", result.last())
    }
}
