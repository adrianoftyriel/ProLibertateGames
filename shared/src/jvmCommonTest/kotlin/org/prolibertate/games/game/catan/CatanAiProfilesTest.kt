package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.AiDifficulty
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.AiStyle
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** Computer seats at every level and style play legal, forward-moving games in each Katan rule set. */
class CatanAiProfilesTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: CatanOptions, seed: Long) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    /** Plays up to [cap] moves, checking every one; returns the last state. */
    private fun play(options: CatanOptions, seed: Long, profiles: AiProfiles, cap: Int): CatanState {
        val ai = CatanAi(profiles)
        var state = CatanRules.initialState(config(options, seed))
        var moves = 0
        while (!CatanRules.isFinished(state) && moves++ < cap) {
            val seat = CatanRules.currentSeat(state)
                ?: error("seed $seed: nobody on the clock in ${state.phase}; log tail: ${state.log.takeLast(8)}")
            val legal = CatanRules.legalMoves(state, seat)
            assertTrue("seed $seed: seat $seat has no legal move in ${state.phase}", legal.isNotEmpty())
            val move = ai.chooseMove(state, seat, legal)
            assertTrue("seed $seed: chose $move outside the legal list in ${state.phase}", move in legal || CatanRules.isLegalMove(state, seat, move))
            assertTrue(
                "seed $seed: seat $seat chose the illegal move $move in ${state.phase}",
                CatanRules.isLegalMove(state, seat, move),
            )
            state = CatanRules.applyMove(state, seat, move)
        }
        return state
    }

    /** A table seed on which some seat among the first three has [style] at [difficulty]. */
    private fun tableSeedFor(difficulty: AiDifficulty, style: AiStyle): Long =
        (1L..2_000L).first { s ->
            val p = AiProfiles(difficulty, s)
            (0 until 3).any { p.of(it).style == style }
        }

    private fun forEveryProfile(rules: Set<CatanExpansion>, cap: Int) {
        val options = CatanOptions(
            playerCount = 3,
            pointsToWin = when {
                CatanExpansion.CITIES_AND_KNIGHTS in rules -> 13
                CatanExpansion.SEAFARERS in rules -> 12
                else -> 10
            },
            expansions = rules,
        )
        for (difficulty in listOf(AiDifficulty.EASY, AiDifficulty.HARD)) {
            for (style in AiStyle.entries) {
                val tableSeed = tableSeedFor(difficulty, style)
                val state = play(options, 40L + style.ordinal, AiProfiles(difficulty, tableSeed), cap)
                assertTrue(
                    "$rules $difficulty $style: the game never got past setup",
                    state.turnNumber > 3 || CatanRules.isFinished(state),
                )
            }
        }
    }

    @Test
    fun `easy and hard seats of every style play the base game`() = forEveryProfile(emptySet(), 1_500)

    @Test
    fun `easy and hard seats of every style play Cities and Knights`() =
        forEveryProfile(setOf(CatanExpansion.CITIES_AND_KNIGHTS), 1_500)

    @Test
    fun `easy and hard seats of every style play Seafarers`() = forEveryProfile(setOf(CatanExpansion.SEAFARERS), 1_500)

    @Test
    fun `a mixed table of four finishes a base game`() {
        val state = play(CatanOptions(playerCount = 4), 77L, AiProfiles(AiDifficulty.MIXED, 5L), 12_000)
        assertEquals(CatanPhase.GAME_OVER, state.phase)
    }

    @Test
    fun `the default profile plays exactly as an explicit medium table does`() {
        for (rules in listOf(emptySet(), setOf(CatanExpansion.CITIES_AND_KNIGHTS))) {
            val options = CatanOptions(playerCount = 3, pointsToWin = 10, expansions = rules)
            val plain = play(options, 9L, AiProfiles.DEFAULT, 600)
            val medium = play(options, 9L, AiProfiles(AiDifficulty.MEDIUM, 1234L), 600)
            assertEquals("$rules", plain, medium)
        }
    }
}
