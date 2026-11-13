package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/**
 * Engines playing Cities & Knights against each other. These are the
 * playtests: every move is checked for legality, the state is round-tripped
 * through its wire format as it goes, nothing may leave a seat without a move,
 * and the game has to reach a result.
 */
class CatanCkSelfPlayTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: CatanOptions, seed: Long) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    /** What one game looked like, for the summary printed at the end. */
    private data class Report(
        val seed: Long,
        val moves: Int,
        val turns: Int,
        val attacks: Int,
        val progressPlayed: Int,
        val metropolises: Int,
        val winner: Int?,
        val points: List<Int>,
    )

    private fun playOut(options: CatanOptions, seed: Long, cap: Int = 30_000): Pair<CatanState, Report> {
        val ai = CatanAi()
        var state = CatanRules.initialState(config(options, seed))
        var moves = 0
        var attacks = 0
        var progress = 0
        while (!CatanRules.isFinished(state)) {
            assertTrue("seed $seed ran past $cap moves; log tail: ${state.log.takeLast(8)}", moves++ < cap)
            val seat = CatanRules.currentSeat(state)
                ?: error("seed $seed: nobody on the clock in ${state.phase}; log tail: ${state.log.takeLast(8)}")
            val legal = CatanRules.legalMoves(state, seat)
            assertTrue("seed $seed: seat $seat has no legal move in ${state.phase}", legal.isNotEmpty())
            val move = ai.chooseMove(state, seat, legal)
            assertTrue(
                "seed $seed: seat $seat chose the illegal move $move in ${state.phase}; " +
                    "log tail: ${state.log.takeLast(5)}",
                CatanRules.isLegalMove(state, seat, move),
            )
            val before = state.ck!!.attacked
            val wasAttacks = state.log.count { it.contains("The barbarians land") }
            state = CatanRules.applyMove(state, seat, move)
            attacks += state.log.count { it.contains("The barbarians land") } - wasAttacks
            if (move is PlayProgress) progress++
            if (!before && state.ck!!.attacked) Unit

            if (moves % 97 == 0) {
                val back = CatanRules.decodeState(CatanRules.encodeState(state))
                assertEquals("seed $seed: the state did not survive its wire format", state, back)
                // A seat's view never carries another seat's progress cards or the decks.
                for (viewer in 0 until options.playerCount) {
                    val view = CatanRules.viewFor(state, viewer)
                    assertTrue(view.ck!!.decks.values.all { it.isEmpty() })
                    for (other in 0 until options.playerCount) {
                        if (other != viewer) {
                            val spied = (state.ck!!.chores.firstOrNull() as? SpyChore)
                            val allowed = spied != null && spied.seat == viewer && spied.target == other
                            if (!allowed) assertTrue(view.ck!!.progressHands[other].isEmpty())
                        }
                    }
                }
            }
            checkInvariants(state, seed)
        }
        val ck = state.ck!!
        return state to Report(
            seed = seed,
            moves = moves,
            turns = state.turnNumber,
            attacks = attacks,
            progressPlayed = progress,
            metropolises = ck.metropolises.size,
            winner = state.winner,
            points = CatanRules.publicVictoryPoints(state),
        )
    }

    /** Things that must hold in every state of every game. */
    private fun checkInvariants(state: CatanState, seed: Long) {
        val ck = state.ck!!
        val tag = "seed $seed turn ${state.turnNumber}"
        // Cards are conserved: no good is held in more copies than the bank started with.
        for (good in Good.entries) {
            val held = (0 until state.playerCount).sumOf { CatanCk.goodsOf(state, it)[good] ?: 0 }
            val cap = if (good.isCommodity) BANK_PER_COMMODITY else BANK_PER_RESOURCE
            assertTrue("$tag: $held ${good} cards exist, the bank only had $cap", held in 0..cap)
        }
        for (seat in 0 until state.playerCount) {
            assertTrue(
                "$tag: seat $seat holds negative cards",
                CatanCk.goodsOf(state, seat).values.all { it >= 0 },
            )
            for (level in 1..3) {
                assertTrue(
                    "$tag: seat $seat has more than two level-$level knights",
                    ck.knights.count { it.owner == seat && it.level == level } <= KNIGHTS_PER_LEVEL,
                )
            }
            assertTrue("$tag: too many progress cards in seat $seat's hand", ck.progressHands[seat].size <= PROGRESS_HAND_MAX + 1)
            assertTrue("$tag: seat $seat has more than three walls", CatanCk.wallsOf(state, seat) <= MAX_WALLS)
            assertTrue(
                "$tag: seat $seat has more than five settlements",
                state.buildings.count { it == CatanBuilding(BuildingType.SETTLEMENT, seat) } <= MAX_SETTLEMENTS,
            )
            assertTrue(
                "$tag: seat $seat has more than four cities",
                state.buildings.count { it == CatanBuilding(BuildingType.CITY, seat) } <= MAX_CITIES,
            )
        }
        // A knight stands on a crossing nothing else stands on, and no two share one.
        assertEquals("$tag: two knights share a crossing", ck.knights.size, ck.knights.map { it.vertex }.toSet().size)
        for (k in ck.knights) {
            assertTrue("$tag: a knight stands on a building at ${k.vertex}", state.buildings[k.vertex] == null)
        }
        // Metropolises stand on cities of their owners.
        for ((_, m) in ck.metropolises) {
            assertEquals(
                "$tag: a metropolis is not on its owner's city",
                CatanBuilding(BuildingType.CITY, m.seat),
                state.buildings[m.vertex],
            )
        }
        // Every progress card exists exactly once, in a deck or a hand, or was played face up.
        val cards = ck.decks.values.sumOf { it.size } + ck.progressHands.sumOf { it.size } + ck.progressVp.sum()
        assertEquals("$tag: progress cards were lost or duplicated", 54, cards)
        assertTrue("$tag: barbarians out of range", ck.barbarians in 1..BARBARIAN_STEPS)
    }

    @Test
    fun `three engines play Cities and Knights to a finish`() {
        val reports = (1L..12L).map { seed ->
            val (state, report) = playOut(
                CatanOptions(playerCount = 3, pointsToWin = 13, expansions = setOf(CatanExpansion.CITIES_AND_KNIGHTS)),
                seed,
            )
            assertEquals("seed $seed", CatanPhase.GAME_OVER, state.phase)
            val winner = state.winner
            assertTrue("seed $seed finished without a winner", winner != null)
            assertTrue(
                "seed $seed: the winner fell short of the target",
                CatanRules.victoryPoints(state, winner!!) >= 13,
            )
            report
        }
        reports.forEach { println("CK3 $it") }
    }

    @Test
    fun `four engines play Cities and Knights to a finish`() {
        val reports = (101L..108L).map { seed ->
            val (state, report) = playOut(
                CatanOptions(playerCount = 4, pointsToWin = 13, expansions = setOf(CatanExpansion.CITIES_AND_KNIGHTS)),
                seed,
            )
            assertEquals("seed $seed", CatanPhase.GAME_OVER, state.phase)
            report
        }
        reports.forEach { println("CK4 $it") }
    }
}
