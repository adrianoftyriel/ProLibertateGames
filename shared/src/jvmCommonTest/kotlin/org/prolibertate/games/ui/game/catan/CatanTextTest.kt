package org.prolibertate.games.ui.game.catan

import org.junit.Rule
import org.prolibertate.games.i18n.EnglishStringsRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.Port
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.ui.game.catan.CatanFixtures.hand
import org.prolibertate.games.ui.game.catan.CatanFixtures.playing
import org.prolibertate.games.ui.game.catan.CatanFixtures.start
import org.prolibertate.games.ui.game.catan.CatanFixtures.withHand

class CatanTextTest {
    @get:Rule
    val strings = EnglishStringsRule()


    private val names = listOf("Ann", "Bo", "Cy")

    @Test
    fun `seats are named, with You for the local player and a number when a name is unknown`() {
        val seats = CatanSeats(me = 1, names = names)
        assertEquals("You", seats.label(1))
        assertEquals("Ann", seats.label(0))
        assertEquals("you", seats.lower(1))
        assertEquals("Seat 4", seats.label(3))
        assertEquals("Seat 1", CatanSeats(me = 1).label(0))
        assertEquals("Seat 1", CatanSeats(me = 1, names = listOf("  ")).label(0))
    }

    @Test
    fun `setup prompts say what to place next`() {
        val state = start()
        val mine = CatanSeats(0, names)
        assertTrue(CatanText.prompt(state, mine, setupVertexChosen = false, building = null).contains("Place a settlement"))
        assertTrue(CatanText.prompt(state, mine, setupVertexChosen = true, building = null).contains("road"))
        assertTrue(CatanText.prompt(state, CatanSeats(1, names), false, null).startsWith("Ann is placing"))
        val second = state.copy(phase = CatanPhase.SETUP_SECOND, setupIndex = 3)
        assertTrue(CatanText.prompt(second, CatanSeats(2, names), false, null).contains("second settlement"))
    }

    @Test
    fun `the turn prompts follow the phase`() {
        val roll = playing().copy(phase = CatanPhase.AWAIT_ROLL)
        assertTrue(CatanText.prompt(roll, CatanSeats(0, names), false, null).contains("Roll the dice"))
        assertEquals("Ann is rolling…", CatanText.prompt(roll, CatanSeats(1, names), false, null))

        val turn = playing()
        assertTrue(CatanText.prompt(turn, CatanSeats(0, names), false, null).contains("Your turn"))
        assertEquals("Tap an edge to build a road.", CatanText.prompt(turn, CatanSeats(0, names), false, BuildKind.ROAD))
        assertEquals("Bo is playing…", CatanText.prompt(playing(turn = 1), CatanSeats(0, names), false, null))

        val robber = playing().copy(phase = CatanPhase.ROBBER)
        assertTrue(CatanText.prompt(robber, CatanSeats(0, names), false, null).contains("robber"))
    }

    @Test
    fun `the discard prompt names the quota`() {
        val state = playing {
            copy(phase = CatanPhase.DISCARDING, discardSeat = 0)
                .withHand(0, hand(Resource.LUMBER to 9))
        }
        assertTrue(CatanText.prompt(state, CatanSeats(0, names), false, null).contains("discard 4"))
        assertTrue(CatanText.prompt(state, CatanSeats(1, names), false, null).contains("Ann must discard half"))
    }

    @Test
    fun `road building counts down in the singular and the plural`() {
        val two = playing().copy(phase = CatanPhase.FREE_ROADS, pendingFreeRoads = 2)
        val one = two.copy(pendingFreeRoads = 1)
        assertTrue(CatanText.prompt(two, CatanSeats(0, names), false, null).endsWith("2 more roads."))
        assertTrue(CatanText.prompt(one, CatanSeats(0, names), false, null).endsWith("1 more road."))
    }

    @Test
    fun `the end of the game names the winner`() {
        val over = playing().copy(phase = CatanPhase.GAME_OVER, winner = 1)
        assertEquals("Bo won the game.", CatanText.prompt(over, CatanSeats(0, names), false, null))
        assertEquals("You won!", CatanText.winnerHeadline(over, CatanSeats(1, names)))
        assertEquals("Bo won", CatanText.winnerHeadline(over, CatanSeats(0, names)))
    }

    @Test
    fun `cards read as a sorted tally`() {
        assertEquals(
            "2 Lumber + 1 Grain",
            CatanText.cards(listOf(Resource.GRAIN, Resource.LUMBER, Resource.LUMBER)),
        )
        assertEquals("nothing", CatanText.cards(emptyList()))
        assertEquals(
            "Ann offers 1 Lumber to you for 2 Ore",
            CatanText.tradeSummary("Ann", "you", listOf(Resource.LUMBER), listOf(Resource.ORE, Resource.ORE)),
        )
    }

    @Test
    fun `costs and harbours read as the rules state them`() {
        assertEquals("1 lumber + 1 brick", CatanText.ROAD_COST)
        assertEquals("2 grain + 3 ore", CatanText.CITY_COST)
        assertEquals("2:1 ore", CatanText.portName(Port(edge = 0, resource = Resource.ORE, ratio = 2)))
        assertEquals("3:1 any", CatanText.portName(Port(edge = 0, resource = null, ratio = 3)))
    }
}
