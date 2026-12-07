package org.prolibertate.games.net

import org.prolibertate.games.i18n.EnglishStringsRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.prolibertate.games.game.engine.GameAi
import org.prolibertate.games.game.engine.GameRules
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.SavedGameStore
import org.prolibertate.games.game.engine.TableConfig
import java.io.File

/**
 * Saving a table as it is played, and starting a table from a save.
 *
 * The game here is a counter: one seat, a move adds one, and it is finished at
 * [GOAL]. It has hidden state — [Counter.secret] — so the tests can check that
 * what is saved is the true state, not the view a player is shown.
 */
class MatchSaverTest {
    @get:Rule val strings = EnglishStringsRule()


    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
    }

    private data class Counter(val n: Int, val secret: String)

    private object Rules : GameRules<Counter, String> {
        override val gameId = "counter"
        override fun initialState(config: TableConfig) = Counter(0, "hidden-${config.seed}")
        override fun currentSeat(state: Counter): Int? = if (state.n >= GOAL) null else 0
        override fun legalMoves(state: Counter, seat: Int) = if (state.n >= GOAL) emptyList() else listOf("add")
        override fun applyMove(state: Counter, seat: Int, move: String) = state.copy(n = state.n + 1)
        override fun isFinished(state: Counter) = state.n >= GOAL
        override fun summary(state: Counter) = "at ${state.n}"
        override fun viewFor(state: Counter, seat: Int) = state.copy(secret = "")
        override fun encodeState(state: Counter) = "${state.n}|${state.secret}"
        override fun decodeState(json: String): Counter {
            val (n, secret) = json.split("|", limit = 2)
            return Counter(n.toInt(), secret)
        }

        override fun encodeMove(move: String) = move
        override fun decodeMove(json: String) = json
    }

    private val config = TableConfig(
        gameId = "counter",
        seats = listOf(PlayerSlot(0, "You", PlayerKind.HUMAN_LOCAL, 0)),
        optionsJson = "{}",
        seed = 7L,
    )

    private fun scope() = CoroutineScope(Job() + Dispatchers.Default).also { scopes += it }

    private fun controller(): MatchController<Counter, String> = MatchController(
        rules = Rules,
        ai = object : GameAi<Counter, String> {
            override fun chooseMove(state: Counter, seat: Int, legal: List<String>) = legal.first()
        },
        config = config,
        scope = scope(),
        role = MatchController.Role.HOST,
        localSeats = setOf(0),
        primarySeat = 0,
    )

    private fun store() = SavedGameStore(File(folder.root, "saves"))

    private fun waitFor(what: String, check: () -> Boolean) = runBlocking {
        repeat(200) {
            if (check()) return@runBlocking
            delay(10)
        }
        error("Timed out waiting for $what")
    }

    private fun saver(s: SavedGameStore, c: MatchController<Counter, String>) =
        MatchSaver(s, "counter", config, localSeat = 0, scope = scope(), clock = { 123L }).also {
            it.start()
            c.onHostState = it::offer
        }

    @Test
    fun `every position the table reaches is kept, with the true state`() {
        val s = store()
        val c = controller()
        saver(s, c)
        c.startAsHost(emptyList())
        waitFor("the deal") { c.state.value != null }
        c.submit("add")
        c.submit("add")
        waitFor("two moves") { s.load("counter")?.stateJson?.startsWith("2|") == true }

        val saved = s.load("counter")!!
        assertEquals("2|hidden-7", saved.stateJson) // the hidden part is saved; the view blanks it
        assertEquals("at 2", saved.summary)
        assertEquals(123L, saved.savedAtMillis)
        assertEquals(config, saved.config)
    }

    @Test
    fun `a table started from a save carries on from where it stood`() {
        val s = store()
        val first = controller()
        saver(s, first)
        first.startAsHost(emptyList())
        waitFor("the deal") { first.state.value != null }
        repeat(3) { first.submit("add") }
        waitFor("three moves") { s.load("counter")?.stateJson?.startsWith("3|") == true }
        first.close()

        val second = controller()
        assertTrue(second.restore(s.load("counter")!!.stateJson))
        second.startAsHost(emptyList())
        waitFor("the restored table") { second.state.value != null }
        assertEquals(3, second.state.value!!.n)
        second.submit("add")
        waitFor("a move after resuming") { second.state.value!!.n == 4 }
    }

    @Test
    fun `a save the game cannot read is refused and the table is dealt afresh`() {
        val c = controller()
        assertFalse(c.restore("not a counter"))
        c.startAsHost(emptyList())
        waitFor("a fresh deal") { c.state.value != null }
        assertEquals(0, c.state.value!!.n)
    }

    @Test
    fun `a finished game is not kept`() {
        val s = store()
        val c = controller()
        saver(s, c)
        c.startAsHost(emptyList())
        waitFor("the deal") { s.load("counter") != null }
        repeat(GOAL) { c.submit("add") }
        waitFor("the finish") { c.finished.value }
        waitFor("the slot to clear") { s.load("counter") == null }
    }

    @Test
    fun `flush writes the position the background writer has not reached`() {
        val s = store()
        val saver = MatchSaver(s, "counter", config, 0, scope(), clock = { 1L })
        // Not started: nothing is written in the background at all.
        saver.offer(MatchController.HostSnapshot(false, "at 5") { "5|x" })
        assertNull(s.load("counter"))
        saver.flush()
        assertEquals("5|x", s.load("counter")!!.stateJson)
    }

    @Test
    fun `ending a game on purpose forgets it and writes no more`() {
        val s = store()
        val saver = MatchSaver(s, "counter", config, 0, scope(), clock = { 1L })
        saver.offer(MatchController.HostSnapshot(false, "at 1") { "1|x" })
        saver.flush()
        assertNotNull(s.load("counter"))
        saver.discard()
        assertNull(s.load("counter"))
        // Leaving after ending must not put it back.
        saver.offer(MatchController.HostSnapshot(false, "at 2") { "2|x" })
        saver.flush()
        assertNull(s.load("counter"))
    }

    private companion object {
        const val GOAL = 5
    }
}
