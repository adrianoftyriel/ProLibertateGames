package org.prolibertate.games.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

class CatanAiTest {

    private val json = Json { encodeDefaults = true }

    private fun config(options: CatanOptions, seed: Long) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until options.playerCount).map {
            PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it)
        },
        optionsJson = json.encodeToString(options),
        seed = seed,
    )

    /** Plays one table of engines out to a result, refusing every illegal move. */
    private fun playOut(options: CatanOptions, seed: Long, cap: Int = 4_000): CatanState {
        val ai = CatanAi()
        var state = CatanRules.initialState(config(options, seed))
        var moves = 0
        while (!CatanRules.isFinished(state)) {
            assertTrue("seed $seed ran past $cap moves", moves++ < cap)
            val seat = CatanRules.currentSeat(state) ?: break
            val move = ai.chooseMove(state, seat, CatanRules.legalMoves(state, seat))
            assertTrue(
                "seed $seed: seat $seat chose the illegal move $move",
                CatanRules.isLegalMove(state, seat, move),
            )
            state = CatanRules.applyMove(state, seat, move)
        }
        return state
    }

    @Test
    fun `three engines finish a game at ten points`() {
        listOf(11L, 22L, 33L).forEach { seed ->
            val state = playOut(CatanOptions(), seed)
            assertEquals("seed $seed", CatanPhase.GAME_OVER, state.phase)
            val winner = state.winner
            assertTrue("seed $seed finished without a winner", winner != null)
            assertTrue(
                "seed $seed: the winner fell short of the target",
                CatanRules.victoryPoints(state, winner!!) >= state.options.pointsToWin,
            )
        }
    }

    @Test
    fun `four engines finish a game at ten points`() {
        listOf(44L, 55L).forEach { seed ->
            val state = playOut(CatanOptions(playerCount = 4), seed)
            assertEquals("seed $seed", CatanPhase.GAME_OVER, state.phase)
            val winner = state.winner
            assertTrue("seed $seed finished without a winner", winner != null)
            assertTrue(
                "seed $seed: the winner fell short of the target",
                CatanRules.victoryPoints(state, winner!!) >= state.options.pointsToWin,
            )
        }
    }

    /** A mid-game state on seat 0's turn, one card short of a settlement. */
    private fun offeringState(): CatanState =
        CatanRules.initialState(config(CatanOptions(), seed = 7L))
            .copy(
                phase = CatanPhase.PLAYING,
                turn = 0,
                turnNumber = 1,
                // Lumber to spare, brick missing, and a neighbour visibly
                // holding brick. No roads or buildings, so no build is legal
                // and no port is open — the offer is the only move forward.
                resources = listOf(
                    hand(Resource.LUMBER to 4, Resource.WOOL to 1, Resource.GRAIN to 1),
                    hand(Resource.BRICK to 2),
                    hand(),
                ),
            )

    private fun hand(vararg cards: Pair<Resource, Int>): Map<Resource, Int> =
        Resource.entries.associateWith { cards.toMap()[it] ?: 0 }

    @Test
    fun `the AI offers the trade that closes its build`() {
        val state = offeringState()
        val move = CatanAi().chooseMove(state, 0, CatanRules.legalMoves(state, 0))
        assertEquals(
            OfferTrade(to = 1, give = listOf(Resource.LUMBER, Resource.LUMBER), get = listOf(Resource.BRICK)),
            move,
        )
    }

    @Test
    fun `the AI offers at most one trade a turn`() {
        // The same table, but the offer was already made and refused once.
        val state = offeringState().copy(
            log = listOf(
                "Seat 0 rolls 3 + 2.",
                "Seat 0 offers 2 lumber for a brick to seat 1.",
                "Seat 1 declines the offer.",
            ),
        )
        val move = CatanAi().chooseMove(state, 0, CatanRules.legalMoves(state, 0))
        assertTrue("the AI re-offered within one turn: $move", move !is OfferTrade)
        assertEquals(EndTurn, move)
    }

    @Test
    fun `the AI answers a pending offer with accept or decline`() {
        val state = CatanRules.initialState(config(CatanOptions(), seed = 7L))
            .copy(
                phase = CatanPhase.TRADE_PENDING,
                turn = 0,
                turnNumber = 1,
                pendingTrade = TradeOffer(
                    by = 0, to = 1,
                    give = listOf(Resource.LUMBER, Resource.LUMBER),
                    get = listOf(Resource.BRICK),
                ),
                resources = listOf(
                    hand(Resource.LUMBER to 3),
                    hand(Resource.BRICK to 2, Resource.WOOL to 1),
                    hand(),
                ),
            )
        val legal = CatanRules.legalMoves(state, 1)
        val move = CatanAi().chooseMove(state, 1, legal)
        assertTrue("neither accept nor decline: $move", move == AcceptTrade || move == DeclineTrade)
        assertTrue(move in legal)

        val after = CatanRules.applyMove(state, 1, move)
        assertEquals(CatanPhase.PLAYING, after.phase)
        assertNull(after.pendingTrade)
    }

    private fun tradeTable(offer: TradeOffer, vararg hands: Map<Resource, Int>): CatanState =
        CatanRules.initialState(config(CatanOptions(), seed = 7L)).copy(
            phase = CatanPhase.TRADE_PENDING,
            turn = 0,
            turnNumber = 1,
            pendingTrade = offer,
            resources = hands.toList(),
        )

    @Test
    fun `the AI accepts an offer that gives it more than it costs, and declines the reverse`() {
        val generous = tradeTable(
            TradeOffer(by = 0, to = null, give = listOf(Resource.ORE, Resource.ORE), get = listOf(Resource.WOOL), asking = 1),
            hand(Resource.ORE to 2), hand(Resource.WOOL to 2), hand(),
        )
        assertEquals(AcceptTrade, CatanAi().chooseMove(generous, 1, CatanRules.legalMoves(generous, 1)))

        val stingy = tradeTable(
            TradeOffer(by = 0, to = null, give = listOf(Resource.WOOL), get = listOf(Resource.ORE), asking = 1),
            hand(Resource.WOOL to 1), hand(Resource.ORE to 2), hand(),
        )
        assertEquals(DeclineTrade, CatanAi().chooseMove(stingy, 1, CatanRules.legalMoves(stingy, 1)))
    }

    @Test
    fun `an AI offerer takes the best counter and refuses a losing one`() {
        val counters = listOf(
            TradeCounter(by = 1, give = listOf(Resource.ORE), get = listOf(Resource.LUMBER)),
            TradeCounter(by = 2, give = listOf(Resource.ORE, Resource.GRAIN), get = listOf(Resource.WOOL)),
        )
        val state = tradeTable(
            TradeOffer(by = 0, to = null, give = listOf(Resource.WOOL), get = listOf(Resource.ORE), asking = -1, counters = counters),
            hand(Resource.LUMBER to 1, Resource.WOOL to 1), hand(Resource.ORE to 1), hand(Resource.ORE to 1, Resource.GRAIN to 1),
        ).copy(phase = CatanPhase.TRADE_COUNTERS)
        val legal = CatanRules.legalMoves(state, 0)
        assertEquals(AcceptCounter(2), CatanAi().chooseMove(state, 0, legal))

        val bad = state.copy(
            pendingTrade = state.pendingTrade!!.copy(
                counters = listOf(TradeCounter(by = 1, give = listOf(Resource.WOOL), get = listOf(Resource.LUMBER))),
            ),
            resources = listOf(hand(Resource.LUMBER to 1), hand(Resource.WOOL to 1), hand()),
        )
        assertEquals(DismissCounters, CatanAi().chooseMove(bad, 0, CatanRules.legalMoves(bad, 0)))
    }
}
