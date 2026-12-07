package org.prolibertate.games.ui.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.i18n.EnglishStringsRule
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.CatanExpansion
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.TbScenario
import org.prolibertate.games.game.catan.TbVariant
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class CatanTutorialTest {

    @get:Rule
    val strings = EnglishStringsRule()

    private val json = Json { encodeDefaults = true }

    @Test
    fun `rules guide covers every topic, scenario, and variant`() {
        for (topic in CatanRulesGuide.Topic.entries) {
            val opts = CatanOptions(
                playerCount = 3,
                pointsToWin = 12,
                expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
                tbScenario = TbScenario.CARAVANS,
                tbVariants = setOf(TbVariant.FRIENDLY_ROBBER, TbVariant.EVENT_CARDS),
            )
            val sections = CatanRulesGuide.sectionsFor(topic, opts)
            assertTrue("Topic $topic should have sections", sections.isNotEmpty())
            assertTrue("Every section has bullets", sections.all { it.bullets.isNotEmpty() })
        }

        val allScenarios = CatanRulesGuide.sectionsFor(CatanRulesGuide.Topic.SCENARIOS, null)
        assertEqualsOrMore(5, allScenarios.size)
        val allVariants = CatanRulesGuide.sectionsFor(CatanRulesGuide.Topic.VARIANTS, null)
        assertEqualsOrMore(4, allVariants.size)
    }

    @Test
    fun `tutorial generates intro slides for every TB scenario and variant`() {
        for (scenario in TbScenario.entries) {
            val opts = CatanOptions(
                playerCount = 3,
                pointsToWin = scenario.defaultPoints,
                expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
                tbScenario = scenario,
                tbVariants = setOf(TbVariant.FRIENDLY_ROBBER, TbVariant.EVENT_CARDS, TbVariant.HARBORMASTER),
                tutorial = true,
            )
            val slides = CatanTutorial.introSlides(opts)
            assertTrue("Expected slides for $scenario", slides.size >= 4)
        }

        val twoPOpts = CatanOptions(
            playerCount = 2,
            pointsToWin = 10,
            expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
            tbScenario = TbScenario.NONE,
            tbVariants = setOf(TbVariant.TWO_PLAYER),
            tutorial = true,
        )
        assertTrue(CatanTutorial.introSlides(twoPOpts).any { it.id == "intro_two_player" })
    }

    @Test
    fun `contextual tips fire once and respect seenIds`() {
        val opts = CatanOptions(
            playerCount = 3,
            pointsToWin = 10,
            expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
            tbScenario = TbScenario.FISHERMEN,
            tutorial = true,
        )
        val state = CatanRules.initialState(
            TableConfig(
                gameId = GameCatalog.CATAN,
                seats = (0..2).map { PlayerSlot(it, "P$it", PlayerKind.HUMAN_LOCAL, it) },
                optionsJson = json.encodeToString(opts),
                seed = 3L,
            ),
        )
        val tip = CatanTutorial.contextualTip(state, state.turn, emptySet())
        assertNotNull(tip)
        val second = CatanTutorial.contextualTip(state, state.turn, setOf(tip!!.id))
        assertNull(second)

        val wagonState = state.copy(phase = CatanPhase.TB_WAGON_MOVE, tb = state.tb!!.copy(scenario = TbScenario.TRADERS_AND_BARBARIANS))
        val wagonTip = CatanTutorial.contextualTip(wagonState, state.turn, setOf(tip.id))
        assertNotNull(wagonTip)
        assertFalse(wagonTip!!.body.isBlank())
    }

    @Test
    fun `flagship tutorial explains traders, wagon movement, upgrades, barbarians and gold`() {
        val opts = CatanOptions(
            playerCount = 3,
            pointsToWin = 10,
            expansions = setOf(CatanExpansion.TRADERS_AND_BARBARIANS),
            tbScenario = TbScenario.TRADERS_AND_BARBARIANS,
            tutorial = true,
        )
        val slides = CatanTutorial.introSlides(opts)
        val ids = slides.map { it.id }
        listOf("intro_flagship", "intro_flagship_cargo", "intro_flagship_move", "intro_flagship_upgrade", "intro_flagship_barbarians")
            .forEach { assertTrue("missing $it", it in ids) }
        assertEquals(ids.size, ids.toSet().size)
        val text = slides.joinToString(" ") { it.body }
        listOf("Castle", "Glassworks", "Quarry", "toll", "Level 5", "2 gold", "7").forEach { assertTrue(it, text.contains(it)) }

        val state = CatanRules.initialState(
            TableConfig(
                gameId = GameCatalog.CATAN,
                seats = (0..2).map { PlayerSlot(it, "P$it", PlayerKind.HUMAN_LOCAL, it) },
                optionsJson = json.encodeToString(opts),
                seed = 3L,
            ),
        )
        val wagonState = state.copy(phase = CatanPhase.TB_WAGON_MOVE)
        val seen = mutableSetOf<String>()
        while (true) {
            val tip = CatanTutorial.contextualTip(wagonState, 0, seen) ?: break
            assertFalse(tip.body.isBlank())
            seen += tip.id
        }
        assertTrue("tip_wagon_move" in seen && "tip_wagon_cargo" in seen)

        val playing = state.copy(phase = CatanPhase.PLAYING, turn = 0)
        val playTips = generateSequence(emptySet<String>()) { s ->
            CatanTutorial.contextualTip(playing, 0, s)?.let { s + it.id }
        }.takeWhile { true }.take(6).last()
        assertTrue("tip_wagon_upgrade" in playTips)

        val seven = state.copy(phase = CatanPhase.ROBBER, turn = 0)
        assertEquals("tip_wagon_seven", CatanTutorial.contextualTip(seven, 0, emptySet())?.id)
    }

    private fun assertEqualsOrMore(expectedMin: Int, actual: Int) {
        assertTrue("Expected at least $expectedMin, got $actual", actual >= expectedMin)
    }
}
