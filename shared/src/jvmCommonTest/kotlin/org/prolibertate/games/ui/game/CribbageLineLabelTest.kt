package org.prolibertate.games.ui.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.i18n.EnglishStringsRule
import org.prolibertate.games.i18n.TestStrings
import org.prolibertate.games.settings.AppLanguage

/**
 * The scorer writes English labels into the game state; the screen translates
 * them on display. In English every one must come back exactly as written.
 */
class CribbageLineLabelTest {
    @get:Rule
    val strings = EnglishStringsRule()

    private val labels = listOf(
        "Fifteen", "3 fifteens", "His nob", "Thirty-one", "Run of 4", "2 runs of 3",
        "Pair of 5s", "Pair royal of Js", "Double pair royal of 10s", "Flush of 5",
    )

    @Test
    fun englishLabelsRoundTrip() {
        for (label in labels) assertEquals(label, cribbageLineLabel(label))
    }

    @Test
    fun frenchLabelsAreTranslated() {
        TestStrings.install(AppLanguage.FRENCH)
        assertEquals("Paire de 5", cribbageLineLabel("Pair of 5s"))
        assertEquals("Suite de 4", cribbageLineLabel("Run of 4"))
        assertNotEquals("Fifteen", cribbageLineLabel("Fifteen"))
    }

    @Test
    fun unknownLabelsPassThrough() {
        assertEquals("Something else", cribbageLineLabel("Something else"))
    }
}
