package org.prolibertate.games.ui.game.catan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.CatanAi
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/*
 * Android Studio previews for the Katan UI. They exist so the look can be
 * iterated on without starting a match: open this file, open the Preview pane,
 * and edit CatanStyle / CatanText / the panels. Each preview draws a real
 * position (the computer plays itself for a while), not a mock.
 *
 * Nothing here ships in a behaviour sense: previews are only compiled for tooling.
 */

private val previewJson = Json { encodeDefaults = true }

/** A real game, played forward by the computer for [moves] moves, for previewing. */
private fun sampleState(players: Int = 4, moves: Int = 90, seed: Long = 11L): CatanState {
    val config = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until players).map { PlayerSlot(it, "P$it", PlayerKind.AI, it) },
        optionsJson = previewJson.encodeToString(CatanOptions(playerCount = players)),
        seed = seed,
    )
    val ai = CatanAi()
    var state = CatanRules.initialState(config)
    repeat(moves) {
        if (state.phase == CatanPhase.GAME_OVER) return state
        val seat = CatanRules.currentSeat(state) ?: return state
        val legal = CatanRules.legalMoves(state, seat)
        if (legal.isEmpty()) return state
        state = CatanRules.applyMove(state, seat, ai.chooseMove(state, seat, legal))
    }
    return state
}

@Preview(showBackground = true, widthDp = 360, heightDp = 360)
@Composable
private fun BoardPreview() {
    val state = remember { sampleState() }
    CompositionLocalProvider(LocalCatanStyle provides catanStyle(dark = false)) {
        CatanBoardView(
            state = state,
            targets = BoardTargets(),
            selectedVertex = null,
            onVertexTap = {},
            onEdgeTap = {},
            onHexTap = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 360)
@Composable
private fun BoardDarkPreview() {
    val state = remember { sampleState() }
    CompositionLocalProvider(LocalCatanStyle provides catanStyle(dark = true)) {
        CatanBoardView(
            state = state,
            targets = BoardTargets(),
            selectedVertex = null,
            onVertexTap = {},
            onEdgeTap = {},
            onHexTap = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 360)
@Composable
private fun BoardWithTargetsPreview() {
    val state = remember { sampleState(moves = 6) }
    val legal = remember(state) { CatanRules.currentSeat(state)?.let { CatanRules.legalMoves(state, it) }.orEmpty() }
    CompositionLocalProvider(LocalCatanStyle provides catanStyle(dark = false)) {
        CatanBoardView(
            state = state,
            targets = CatanInteraction.targets(state, legal, building = null, setupVertex = null),
            selectedVertex = null,
            onVertexTap = {},
            onEdgeTap = {},
            onHexTap = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 560)
@Composable
private fun PanelsPreview() {
    val state = remember { sampleState() }
    val seats = CatanSeats(me = 0, names = listOf("You", "Ann", "Bo", "Cy"))
    val points = remember(state) { CatanRules.publicVictoryPoints(state) }
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (0 until state.playerCount).forEach { seat ->
                CatanPlayerCard(state, seat, seats, points[seat], Modifier.weight(1f))
            }
        }
        CatanHand(state, seat = 0)
        CatanDice(state.lastDice)
        CatanActionBar(
            actions = CatanActions(
                showTurnActions = true,
                canBuild = setOf(BuildKind.ROAD, BuildKind.CITY),
                building = BuildKind.ROAD,
                canBuyCard = true,
                canTrade = true,
                canEndTurn = true,
            ),
            onRoll = {}, onBuild = {}, onBuyCard = {}, onPlayCard = {}, onTrade = {},
            onEndTurn = {}, onEndFreeRoads = {}, onRepickSetup = {},
        )
    }
}
