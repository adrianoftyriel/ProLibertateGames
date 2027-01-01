package org.prolibertate.games.ui.game.starfarers

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig
import org.prolibertate.games.game.starfarers.PlanetTokenKind
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.StarfarersOptions
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.prolibertate.games.i18n.EnglishStringsRule

class StarfarersTutorialTest {

    @get:Rule val strings = EnglishStringsRule()

    private val json = Json { encodeDefaults = true }

    private fun baseState(tutorial: Boolean = true, pointsToWin: Int = 15) =
        StarfarersRules.initialState(
            TableConfig(
                gameId = StarfarersRules.gameId,
                seats = (0 until 3).map { PlayerSlot(it, "Player $it", PlayerKind.HUMAN_LOCAL, it) },
                optionsJson = json.encodeToString(StarfarersOptions(playerCount = 3, pointsToWin = pointsToWin, tutorial = tutorial)),
                seed = 77L,
            ),
        )

    @Test
    fun introSlidesCoverFullGameAndRespectTargetVp() {
        val opts = StarfarersOptions(playerCount = 3, pointsToWin = 12, tutorial = true)
        val slides = StarfarersTutorial.introSlides(opts)
        assertEquals(12, slides.size)
        val ids = slides.map { it.id }.toSet()
        assertEquals("Slide IDs must be unique", 12, ids.size)
        assertTrue(slides.all { it.title.isNotBlank() && it.body.isNotBlank() })
        assertTrue(slides.first().body.contains("12"))
        assertTrue(slides.last().title.contains("12"))
    }

    @Test
    fun contextualTipsFireAndRespectSeenIds() {
        val s0 = baseState()
        val mySeat = s0.turn

        val rollTip = StarfarersTutorial.contextualTip(s0, mySeat, emptySet())
        assertNotNull(rollTip)
        assertEquals("tip_roll", rollTip!!.id)
        assertNull(StarfarersTutorial.contextualTip(s0, mySeat, setOf("tip_roll")))

        val sevenState = s0.copy(phase = SfPhase.DISCARDING)
        val sevenTip = StarfarersTutorial.contextualTip(sevenState, mySeat, emptySet())
        assertEquals("tip_seven", sevenTip?.id)

        val encState = s0.copy(phase = SfPhase.ENCOUNTER)
        assertEquals("tip_encounter", StarfarersTutorial.contextualTip(encState, mySeat, emptySet())?.id)

        val flightState = s0.copy(phase = SfPhase.FLIGHT)
        assertEquals("tip_flight_move", StarfarersTutorial.contextualTip(flightState, mySeat, emptySet())?.id)

        val pirateBoard = s0.board.copy(
            planets = s0.board.planets.mapIndexed { idx, p ->
                if (idx == 12) p.copy(faceDown = false, tokenKind = PlanetTokenKind.PIRATE_BASE, challengeThreshold = 3)
                else p
            },
        )
        val pirateState = s0.copy(phase = SfPhase.FLIGHT, board = pirateBoard)
        val firstTip = StarfarersTutorial.contextualTip(pirateState, mySeat, emptySet())
        val secondTip = StarfarersTutorial.contextualTip(pirateState, mySeat, setOf(firstTip!!.id))
        assertNotNull(secondTip)
        assertNotEquals(firstTip.id, secondTip!!.id)

        val overState = s0.copy(phase = SfPhase.GAME_OVER)
        assertNull(StarfarersTutorial.contextualTip(overState, mySeat, emptySet()))
    }

    @Test
    fun rulesGuidePopulatesEveryTopic() {
        val opts = StarfarersOptions(playerCount = 4, pointsToWin = 15)
        for (topic in StarfarersRulesGuide.Topic.entries) {
            val sections = StarfarersRulesGuide.sectionsFor(topic, opts)
            assertTrue("Topic $topic must have at least one section", sections.isNotEmpty())
            for (sec in sections) {
                assertTrue("Topic $topic has blank heading", sec.heading.isNotBlank())
                assertTrue("Topic $topic has empty bullets", sec.bullets.isNotEmpty())
                assertTrue("Topic $topic has blank bullet", sec.bullets.all { it.isNotBlank() })
            }
        }
    }
}
