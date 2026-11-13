package org.prolibertate.games.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiProfilesTest {

    @Test
    fun `fixed difficulties give every seat that level`() {
        for ((difficulty, level) in listOf(
            AiDifficulty.EASY to AiLevel.EASY,
            AiDifficulty.MEDIUM to AiLevel.MEDIUM,
            AiDifficulty.HARD to AiLevel.HARD,
        )) {
            val profiles = AiProfiles(difficulty, seed = 42)
            for (seat in 0..5) assertEquals(level, profiles.of(seat).level)
        }
    }

    @Test
    fun `medium is the balanced standard opponent and never slips`() {
        val profiles = AiProfiles(AiDifficulty.MEDIUM, seed = 7)
        for (seat in 0..5) {
            val profile = profiles.of(seat)
            assertEquals(AiStyle.BALANCED, profile.style)
            repeat(200) { assertFalse(profile.slips()) }
        }
    }

    @Test
    fun `the same table always gives a seat the same personality`() {
        val a = AiProfiles(AiDifficulty.MIXED, seed = 1234)
        val b = AiProfiles(AiDifficulty.MIXED, seed = 1234)
        for (seat in 0..6) {
            assertEquals(a.of(seat).level, b.of(seat).level)
            assertEquals(a.of(seat).style, b.of(seat).style)
        }
    }

    @Test
    fun `mixed tables vary by seat and across seeds`() {
        val seen = (0L..200L).flatMap { seed ->
            val profiles = AiProfiles(AiDifficulty.MIXED, seed)
            (0..3).map { profiles.of(it).level to profiles.of(it).style }
        }.toSet()
        assertTrue(seen.map { it.first }.toSet() == AiLevel.entries.toSet())
        assertTrue(seen.map { it.second }.toSet() == AiStyle.entries.toSet())
    }

    @Test
    fun `only easy slips, and not every time`() {
        val easy = AiProfiles(AiDifficulty.EASY, 1).of(0)
        val slips = (1..1000).count { easy.slips() }
        assertTrue("slipped $slips of 1000", slips in 200..400)
        val hard = AiProfiles(AiDifficulty.HARD, 1).of(0)
        repeat(200) { assertFalse(hard.slips()) }
    }

    @Test
    fun `pick takes the best unless easy slips and then stays in the better half`() {
        val ranked = (1..10).toList()
        assertEquals(1, AiProfiles(AiDifficulty.HARD, 3).of(0).pick(ranked))
        val easy = AiProfiles(AiDifficulty.EASY, 3).of(0)
        val picks = (1..500).map { easy.pick(ranked) }
        assertTrue(picks.all { it <= 5 })
        assertTrue(picks.toSet().size > 1)
    }

    @Test
    fun `a config without a difficulty reads as medium`() {
        val config = TableConfig("chess", emptyList(), "{}", 1L)
        assertEquals(AiDifficulty.MEDIUM, config.aiDifficulty)
        assertEquals(AiLevel.MEDIUM, AiProfiles(config).of(0).level)
    }
}
