package org.prolibertate.games.ui

import org.prolibertate.games.i18n.EnglishStringsRule
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedGameTextTest {
    @get:Rule val strings = EnglishStringsRule()

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun `how long ago reads like a person would say it`() {
        assertEquals("just now", agoText(1_000, 1_000))
        assertEquals("just now", agoText(30_000, 0))
        assertEquals("a minute ago", agoText(minute + 20_000, 0))
        assertEquals("5 minutes ago", agoText(5 * minute, 0))
        assertEquals("an hour ago", agoText(90 * minute, 0))
        assertEquals("3 hours ago", agoText(3 * hour, 0))
        assertEquals("yesterday", agoText(30 * hour, 0))
        assertEquals("4 days ago", agoText(4 * day, 0))
    }

    @Test
    fun `a clock that ran backwards does not say nonsense`() {
        assertEquals("just now", agoText(0, 10 * minute))
    }
}
