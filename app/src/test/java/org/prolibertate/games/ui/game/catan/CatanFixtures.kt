package org.prolibertate.games.ui.game.catan

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.BuildingType
import org.prolibertate.games.game.catan.CatanBuilding
import org.prolibertate.games.game.catan.CatanOptions
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.Resource
import org.prolibertate.games.game.engine.PlayerKind
import org.prolibertate.games.game.engine.PlayerSlot
import org.prolibertate.games.game.engine.TableConfig

/** Shared fixtures for the Katan UI-logic tests: real islands, bent to taste. */
internal object CatanFixtures {

    private val json = Json { encodeDefaults = true }

    fun config(players: Int = 3, seed: Long = 7L) = TableConfig(
        gameId = GameCatalog.CATAN,
        seats = (0 until players).map { PlayerSlot(seat = it, name = "P$it", kind = PlayerKind.AI, team = it) },
        optionsJson = json.encodeToString(CatanOptions(playerCount = players)),
        seed = seed,
    )

    /** A fresh table, on the first setup placement. */
    fun start(players: Int = 3, seed: Long = 7L): CatanState =
        // These tests are about the screen, not who starts: pin seat 0 first.
        CatanRules.initialState(config(players, seed)).let { it.copy(firstSeat = 0, turn = 0) }

    /** A mid-game state on [turn]'s turn, then adjusted by [adjust]. */
    fun playing(
        turn: Int = 0,
        players: Int = 3,
        adjust: CatanState.() -> CatanState = { this },
    ): CatanState = start(players)
        .copy(phase = CatanPhase.PLAYING, turn = turn, turnNumber = 1)
        .adjust()

    fun hand(vararg cards: Pair<Resource, Int>): Map<Resource, Int> =
        Resource.entries.associateWith { cards.toMap()[it] ?: 0 }

    fun CatanState.withHand(seat: Int, hand: Map<Resource, Int>): CatanState =
        copy(resources = resources.toMutableList().also { it[seat] = hand })

    fun CatanState.withBuilding(vertex: Int, type: BuildingType, owner: Int): CatanState =
        copy(buildings = buildings.toMutableList().also { it[vertex] = CatanBuilding(type, owner) })

    fun CatanState.withRoad(edge: Int, owner: Int): CatanState =
        copy(roads = roads.toMutableList().also { it[edge] = owner })
}
