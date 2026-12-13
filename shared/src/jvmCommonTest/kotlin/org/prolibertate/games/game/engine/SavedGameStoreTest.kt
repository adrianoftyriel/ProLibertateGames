package org.prolibertate.games.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SavedGameStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = SavedGameStore(File(folder.root, "saves"))

    private fun match(gameId: String = "chess", state: String = "{\"turn\":1}", at: Long = 1_000L) = SavedMatch(
        gameId = gameId,
        config = TableConfig(
            gameId = gameId,
            seats = listOf(
                PlayerSlot(0, "You", PlayerKind.HUMAN_LOCAL, 0),
                PlayerSlot(1, "Computer", PlayerKind.AI, 1),
            ),
            optionsJson = "{}",
            seed = 42L,
        ),
        localSeat = 0,
        stateJson = state,
        savedAtMillis = at,
        summary = "White to move",
    )

    @Test
    fun `a saved game comes back exactly as it went in`() {
        val s = store()
        s.save(match())
        assertEquals(match(), s.load("chess"))
    }

    @Test
    fun `there is nothing to load before anything is saved`() {
        assertNull(store().load("chess"))
        assertTrue(store().all().isEmpty())
    }

    @Test
    fun `a game keeps one slot, and saving again replaces it`() {
        val s = store()
        s.save(match(state = "one", at = 1))
        s.save(match(state = "two", at = 2))
        assertEquals("two", s.load("chess")!!.stateJson)
        assertEquals(1, s.all().size)
    }

    @Test
    fun `clearing forgets the game and leaves the others`() {
        val s = store()
        s.save(match("chess"))
        s.save(match("golf"))
        s.clear("chess")
        assertNull(s.load("chess"))
        assertEquals("golf", s.load("golf")!!.gameId)
        s.clear("chess") // clearing nothing is fine
    }

    @Test
    fun `the most recently played game is listed first`() {
        val s = store()
        s.save(match("chess", at = 10))
        s.save(match("golf", at = 30))
        s.save(match("catan", at = 20))
        assertEquals(listOf("golf", "catan", "chess"), s.all().map { it.gameId })
    }

    @Test
    fun `a file that cannot be read is dropped rather than thrown`() {
        val s = store()
        s.save(match())
        File(folder.root, "saves/chess.json").writeText("{ this is not json")
        assertNull(s.load("chess"))
        assertFalse(File(folder.root, "saves/chess.json").exists())
    }

    @Test
    fun `a file holding another game is not served as this one`() {
        val s = store()
        s.save(match("golf"))
        File(folder.root, "saves/golf.json").copyTo(File(folder.root, "saves/chess.json"))
        assertNull(s.load("chess"))
    }

    @Test
    fun `a save that was cut off half way leaves the previous position`() {
        val s = store()
        s.save(match(state = "good"))
        // What a kill mid-write leaves behind: a stray temporary file.
        File(folder.root, "saves/chess.json.tmp").writeText("{ half a wri")
        assertEquals("good", s.load("chess")!!.stateJson)
        assertEquals(1, s.all().size)
    }

    @Test
    fun `a game id cannot climb out of the folder`() {
        val bad = runCatching { store().load("../secret") }
        assertTrue(bad.isFailure)
    }

    @Test
    fun `an unknown field from a newer build does not stop a save loading`() {
        val s = store()
        s.save(match())
        val file = File(folder.root, "saves/chess.json")
        file.writeText(file.readText().replaceFirst("{", "{\"addedLater\":true,"))
        assertEquals("chess", s.load("chess")!!.gameId)
    }
}
