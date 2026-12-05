package org.prolibertate.games.ui.game.catan

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.CatanAi
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanExpansion
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.ProgressType
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.ui.catanDefaultPoints
import org.prolibertate.games.ui.catanPointsChoices
import org.prolibertate.games.ui.catanToggleExpansion

class CatanCkTextTest {
    @get:Rule
    val strings = EnglishStringsRule()


    private val json = Json { encodeDefaults = true }

    @Test
    fun `every position of a Cities and Knights game has a prompt for every seat`() {
        val config = TableConfig(
            gameId = GameCatalog.CATAN,
            seats = (0 until 3).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
            optionsJson = json.encodeToString(
                CatanOptions(3, 13, setOf(CatanExpansion.CITIES_AND_KNIGHTS)),
            ),
            seed = 31L,
        )
        var state = CatanRules.initialState(config)
        val ai = CatanAi()
        var moves = 0
        while (!CatanRules.isFinished(state) && moves++ < 20_000) {
            for (me in 0 until 3) {
                val seats = CatanSeats(me, listOf("A", "B", "C"))
                val text = CatanText.prompt(state, seats, setupVertexChosen = false, building = null)
                assertTrue("blank prompt in ${state.phase} for seat $me", text.isNotBlank())
            }
            val seat = CatanRules.currentSeat(state) ?: break
            state = CatanRules.applyMove(state, seat, ai.chooseMove(state, seat, CatanRules.legalMoves(state, seat)))
        }
    }

    @Test
    fun `every progress card has a name and a description`() {
        ProgressType.entries.forEach {
            assertTrue(CatanText.progress(it).isNotBlank())
            assertTrue("no help for $it", CatanText.progressHelp(it).length > 10)
        }
    }

    @Test
    fun `the setup screen offers each rule set its own targets and switches sensibly`() {
        assertEquals(listOf(5, 8, 10, 12), catanPointsChoices(emptySet()))
        assertEquals(listOf(8, 10, 13, 15), catanPointsChoices(setOf(CatanExpansion.CITIES_AND_KNIGHTS)))
        assertEquals(10, catanDefaultPoints(emptySet()))
        assertEquals(13, catanDefaultPoints(setOf(CatanExpansion.CITIES_AND_KNIGHTS)))

        val base = CatanOptions()
        val ck = catanToggleExpansion(base, CatanExpansion.CITIES_AND_KNIGHTS, true)
        assertEquals(setOf(CatanExpansion.CITIES_AND_KNIGHTS), ck.expansions)
        assertEquals("the published target for the new rules", 13, ck.pointsToWin)
        assertEquals(10, catanToggleExpansion(ck, CatanExpansion.CITIES_AND_KNIGHTS, false).pointsToWin)

        // A short game picked on purpose is kept when both menus have it.
        val short = catanToggleExpansion(base.copy(pointsToWin = 8), CatanExpansion.CITIES_AND_KNIGHTS, true)
        assertEquals(8, short.pointsToWin)
        assertEquals(3, ck.playerCount)

        // Expansions stack: both on has its own menu, and turning one off leaves the other.
        val both = catanToggleExpansion(ck, CatanExpansion.SEAFARERS, true)
        assertEquals(setOf(CatanExpansion.CITIES_AND_KNIGHTS, CatanExpansion.SEAFARERS), both.expansions)
        assertEquals(listOf(10, 12, 14, 16), catanPointsChoices(both.expansions))
        assertEquals(14, both.pointsToWin)
        assertEquals(setOf(CatanExpansion.SEAFARERS), catanToggleExpansion(both, CatanExpansion.CITIES_AND_KNIGHTS, false).expansions)
    }
}
