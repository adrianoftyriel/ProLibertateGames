package org.prolibertate.games.ui.audio

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.backgammon.BackgammonOptions
import org.prolibertate.games.game.backgammon.BackgammonRules
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class SoundEffectsTest {

    @Test
    fun `every sound cue has a distinct non-zero raw resource and valid volume`() {
        val rawIds = SoundCue.entries.map { it.rawRes }
        assertEquals(7, rawIds.size)
        assertTrue(rawIds.all { it != 0 })
        assertEquals(rawIds.size, rawIds.distinct().size)
        assertTrue(SoundCue.entries.all { it.volume in 0.0f..1.0f })
    }

    @Test
    fun `every game in catalog maps to a tactile sound cue without falling back to UI_TAP`() {
        assertTrue(GameCatalog.all.isNotEmpty())
        GameCatalog.all.forEach { game ->
            val cue = moveSoundCueForGame(game.id)
            assertNotEquals("Expected tactile cue for ${game.id}", SoundCue.UI_TAP, cue)
        }
        assertEquals(SoundCue.UI_TAP, moveSoundCueForGame("unknown_future_id"))
    }

    @Test
    fun `transitionSoundCue promotes dice rolls for Catan and Backgammon`() {
        val json = Json { encodeDefaults = true }
        val catanConfig = TableConfig(
            gameId = GameCatalog.CATAN,
            seats = (0 until 3).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
            optionsJson = json.encodeToString(CatanOptions()),
            seed = 7L,
        )
        val catanBefore = CatanRules.initialState(catanConfig)
        val catanRolled = catanBefore.copy(lastDice = listOf(4, 4))
        val catanMoved = catanBefore.copy(turnNumber = catanBefore.turnNumber + 1)

        assertEquals(SoundCue.DICE_ROLL, transitionSoundCue(GameCatalog.CATAN, catanBefore, catanRolled))
        assertEquals(SoundCue.PIECE_PLACE, transitionSoundCue(GameCatalog.CATAN, catanBefore, catanMoved))

        val bgBefore = BackgammonRules.initialState(BackgammonOptions(), seed = 1L)
        val bgRolled = bgBefore.copy(rollsMade = bgBefore.rollsMade + 1, roll = listOf(3, 5))
        val bgMoved = bgBefore.copy(dice = emptyList())

        assertEquals(SoundCue.DICE_ROLL, transitionSoundCue(GameCatalog.BACKGAMMON, bgBefore, bgRolled))
        assertEquals(SoundCue.PIECE_PLACE, transitionSoundCue(GameCatalog.BACKGAMMON, bgBefore, bgMoved))
    }

    @Test
    fun `noOpSoundPlayer handles all cues safely`() {
        SoundCue.entries.forEach { cue -> NoOpSoundPlayer.play(cue) }
    }
}
