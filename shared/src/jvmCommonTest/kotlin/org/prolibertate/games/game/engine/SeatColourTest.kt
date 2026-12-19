package org.prolibertate.games.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.i18n.BundledStrings
import org.prolibertate.games.i18n.EnglishStringsRule
import org.prolibertate.games.settings.AppLanguage

class SeatColourTest {
    @get:Rule val strings = EnglishStringsRule()

    private val shipped = AppLanguage.entries.filter { it != AppLanguage.SYSTEM }

    @Test
    fun `every palette holds distinct colours`() {
        for (palette in listOf(SeatPalette.standard, SeatPalette.catan, SeatPalette.whiteFirst, SeatPalette.blackFirst)) {
            assertEquals(palette.size, palette.map { it.argb }.toSet().size)
            assertEquals(palette.size, palette.toSet().size)
        }
        assertEquals(SeatColour.entries.size, SeatColour.entries.map { it.argb }.toSet().size)
    }

    @Test
    fun `sequence teams are blue red green and keep the chip colours`() {
        assertEquals(listOf(SeatColour.BLUE, SeatColour.RED, SeatColour.GREEN), (0..2).map { teamColour(it) })
        assertEquals(0xFF1565C0, teamColour(0).argb)
        assertEquals(0xFFC62828, teamColour(1).argb)
        assertEquals(0xFF2E7D32, teamColour(2).argb)
        assertEquals(teamColour(3), seatColour(3))
    }

    @Test
    fun `the standard palette seats six and wraps after that`() {
        assertEquals(6, SeatPalette.standard.size)
        assertEquals(seatColour(0), seatColour(6))
        assertEquals(seatColour(5), seatColour(-1))
    }

    @Test
    fun `games with pieces of their own use those colours`() {
        assertEquals(SeatColour.WHITE, seatColourFor(GameCatalog.CHESS, 0))
        assertEquals(SeatColour.BLACK, seatColourFor(GameCatalog.CHESS, 1))
        assertEquals(SeatColour.BLACK, seatColourFor(GameCatalog.CHECKERS, 0))
        assertEquals(SeatColour.WHITE, seatColourFor(GameCatalog.CHECKERS, 1))
        assertEquals(SeatColour.ORANGE, seatColourFor(GameCatalog.CATAN, 1))
        assertEquals(SeatColour.PURPLE, catanSeatColour(3))
        // Partners share the team's colour.
        assertEquals(SeatColour.RED, seatColourFor(GameCatalog.EUCHRE, 3, team = 1))
    }

    @Test
    fun `every colour has a name and a team phrase in every language`() {
        for (language in shipped) {
            val source = BundledStrings.forLanguage(language)
            val names = SeatColour.entries.map { source.string(it.nameKey, emptyArray()) }
            val teams = SeatColour.entries.map { source.string(it.teamKey, emptyArray()) }
            assertTrue(names.all { it.isNotBlank() })
            assertEquals("names are distinct in $language", names.size, names.toSet().size)
            assertEquals("team phrases are distinct in $language", teams.size, teams.toSet().size)
        }
    }

    @Test
    fun `labels read in English`() {
        assertEquals("Blue", SeatColour.BLUE.label())
        assertEquals("Blue team", SeatColour.BLUE.teamLabel())
        assertEquals("blue team", SeatColour.BLUE.teamPhrase())
        assertEquals("Red team", SeatColour.RED.englishTeam)
    }

    @Test
    fun `labels follow the app language`() {
        AppText.install(BundledStrings.forLanguage(AppLanguage.FRENCH))
        assertEquals("Bleu", SeatColour.BLUE.label())
        assertEquals("Équipe verte", SeatColour.GREEN.teamLabel())
        AppText.install(BundledStrings.forLanguage(AppLanguage.SPANISH))
        assertEquals("Equipo rojo", SeatColour.RED.teamLabel())
    }

    @Test
    fun `an unnamed seat is called by its colour`() {
        assertEquals("Blue", defaultSeatName(GameCatalog.HEARTS, 0))
        assertEquals("Red", defaultSeatName(GameCatalog.HEARTS, 1))
        assertEquals("Orange", defaultSeatName(GameCatalog.CATAN, 1))
        assertEquals("Red", defaultSeatName(GameCatalog.EUCHRE, 3, team = 1))
        assertEquals("White", defaultSeatName(GameCatalog.CHESS, 0))
    }

    @Test
    fun `numbered defaults from older versions count as unnamed`() {
        for (old in listOf(
            "", "  ", "Computer 2", "computer 3", "Player 1", "Seat 4", "Ordenador 1", "Ordinateur 2",
            "Computador 3", "Jugador 2", "Joueur 1", "Jogador 3", "Asiento 1", "Place 2", "Lugar 3",
        )) {
            assertTrue("'$old' should be unnamed", isUnnamedSeat(old))
        }
        for (typed in listOf("Ann", "Computer", "Player One", "Seat", "Bot Bob", "R2D2", "Blue")) {
            assertFalse("'$typed' is a real name", isUnnamedSeat(typed))
        }
    }

    @Test
    fun `a typed name is kept and an old default shows the colour`() {
        assertEquals("Ann", seatDisplayName("  Ann ", SeatColour.RED))
        assertEquals("Red", seatDisplayName("Computer 1", SeatColour.RED))
        assertEquals("Green", seatDisplayName("", SeatColour.GREEN))
    }

    @Test
    fun `log lines name seats and teams by colour`() {
        assertEquals("Blue passes.", colourLogLine("Seat 0 passes.", GameCatalog.HEARTS))
        assertEquals("Gold takes the trick.", colourLogLine("Seat 3 takes the trick.", GameCatalog.HEARTS))
        assertEquals("Red wins on 12", colourLogLine("Seat 1 wins on 12", GameCatalog.CRAZY_EIGHTS))
        assertEquals("Red team wins 10–4", colourLogLine("Team 1 wins 10–4", GameCatalog.EUCHRE))
        assertEquals(
            "Blue team is euchred — red team scores 2.",
            colourLogLine("Team 0 is euchred — team 1 scores 2.", GameCatalog.EUCHRE),
        )
        // In a partnership game a seat is shown as its side.
        assertEquals("Red passes.", colourLogLine("Seat 3 passes.", GameCatalog.EUCHRE) { it % 2 })
        assertEquals("Orange rolls 7", colourLogLine("Seat 1 rolls 7", GameCatalog.CATAN))
        assertEquals("Blue 4, Orange 7", colourLogLine("S0 4, S1 7", GameCatalog.CATAN))
        assertEquals("Hand 2 begins.", colourLogLine("Hand 2 begins.", GameCatalog.CATAN))
    }

    @Test
    fun `a seat is never labelled with a number`() {
        for (seat in 0..5) {
            assertNotEquals("Seat $seat", seatColour(seat).label())
            assertTrue(seatColour(seat).label().none { it.isDigit() })
        }
    }
}
