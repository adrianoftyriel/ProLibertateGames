package org.prolibertate.games.ui.game.starfarers

import org.prolibertate.games.game.starfarers.AlienCiv
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.SfResource
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.game.starfarers.UpgradeKind

/**
 * Pure, engine-driven interaction layer for Starfarers of Katan.
 *
 * Every button, highlight ring, ship action, build option, and trade availability
 * is derived exclusively from the engine's [legal] list — never re-implementing rules.
 */
object StarfarersInteraction {

    /** High-level actions available from the Trade & Build / Flight HUD bar. */
    data class ActionAvailability(
        val canRoll: Boolean = false,
        val canBankTrade: Boolean = false,
        val canOfferDomesticTrade: Boolean = false,
        val canBuildAnything: Boolean = false,
        val canBuildColonyShip: Boolean = false,
        val canBuildTradeShip: Boolean = false,
        val canBuildSpaceport: Boolean = false,
        val availableUpgrades: Set<UpgradeKind> = emptySet(),
        val canStartFlight: Boolean = false,
        val canEndTurn: Boolean = false,
        val canDiscard: Boolean = false,
        val canSteal: Boolean = false,
        val canEncounter: Boolean = false,
        val canRespondTrade: Boolean = false,
        val canAcceptCounter: Boolean = false,
        val canCancelTrade: Boolean = false,
        val activeShipIds: Set<Int> = emptySet(),
    )

    /** Highlight sets projected onto the galaxy canvas. */
    data class BoardHighlights(
        val movableShipIds: Set<Int> = emptySet(),
        val actionableShipIds: Set<Int> = emptySet(),
        val selectedShipId: Int? = null,
        val moveTargetNodes: Set<Int> = emptySet(),
        val hazardPlanetNodes: Set<Int> = emptySet(),
        val hazardPlanetIds: Set<Int> = emptySet(),
        val landColonyNodes: Set<Int> = emptySet(),
        val landTradeNodes: Set<Int> = emptySet(),
        val spawnNodes: Set<Int> = emptySet(),
        val spaceportUpgradeNodes: Set<Int> = emptySet(),
    ) {
        val allTappableNodes: Set<Int>
            get() = moveTargetNodes + hazardPlanetNodes + landColonyNodes + landTradeNodes +
                spawnNodes + spaceportUpgradeNodes
    }

    /** Mode when choosing a board node to finish building a ship or upgrading a spaceport. */
    enum class BuildPlacementMode {
        COLONY_SHIP,
        TRADE_SHIP,
        SPACEPORT,
    }

    /** All direct actions a selected ship can take right now. */
    data class ShipActionSet(
        val shipId: Int,
        val moves: List<SfMove.MoveShip> = emptyList(),
        val hazards: List<SfMove.ResolveHazard> = emptyList(),
        val landColony: SfMove.LandColonyShip? = null,
        val landTrade: SfMove.LandTradeShip? = null,
    ) {
        val hasAnyAction: Boolean
            get() = moves.isNotEmpty() || hazards.isNotEmpty() || landColony != null || landTrade != null
        val hasImmediateAction: Boolean
            get() = hazards.isNotEmpty() || landColony != null || landTrade != null
    }

    /** Computes button availability from [legal] and [state]. */
    fun actions(state: StarfarersState, localSeat: Int, legal: List<SfMove>): ActionAvailability {
        val canColonyShip = legal.any { it is SfMove.BuildColonyShip }
        val canTradeShip = legal.any { it is SfMove.BuildTradeShip }
        val canSpaceport = legal.any { it is SfMove.BuildSpaceport }
        val upgrades = legal.filterIsInstance<SfMove.BuildUpgrade>().map { it.kind }.toSet()
        val canBank = legal.any { it is SfMove.BankTrade }
        val player = state.players.getOrNull(localSeat)
        val canOffer = state.turn == localSeat &&
            state.phase == org.prolibertate.games.game.starfarers.SfPhase.TRADE_BUILD &&
            legal.isNotEmpty() &&
            (player?.totalHand ?: 0) > 0
        val activeShips = buildSet {
            for (m in legal) {
                when (m) {
                    is SfMove.MoveShip -> add(m.shipId)
                    is SfMove.ResolveHazard -> add(m.shipId)
                    is SfMove.LandColonyShip -> add(m.shipId)
                    is SfMove.LandTradeShip -> add(m.shipId)
                    else -> Unit
                }
            }
        }
        return ActionAvailability(
            canRoll = legal.any { it is SfMove.RollProduction },
            canBankTrade = canBank,
            canOfferDomesticTrade = canOffer,
            canBuildAnything = canColonyShip || canTradeShip || canSpaceport || upgrades.isNotEmpty(),
            canBuildColonyShip = canColonyShip,
            canBuildTradeShip = canTradeShip,
            canBuildSpaceport = canSpaceport,
            availableUpgrades = upgrades,
            canStartFlight = legal.any { it is SfMove.StartFlight },
            canEndTurn = legal.any { it is SfMove.EndTurn },
            canDiscard = legal.any { it is SfMove.DiscardResources },
            canSteal = legal.any { it is SfMove.StealResource },
            canEncounter = legal.any { it is SfMove.EncounterChoice },
            canRespondTrade = legal.any { it is SfMove.AcceptTrade || it is SfMove.DeclineTrade },
            canAcceptCounter = legal.any { it is SfMove.AcceptCounter },
            canCancelTrade = legal.any { it is SfMove.CancelTrade },
            activeShipIds = activeShips,
        )
    }

    /** Returns every action currently legal for [shipId]. */
    fun shipActions(legal: List<SfMove>, shipId: Int): ShipActionSet = ShipActionSet(
        shipId = shipId,
        moves = legal.filterIsInstance<SfMove.MoveShip>().filter { it.shipId == shipId },
        hazards = legal.filterIsInstance<SfMove.ResolveHazard>().filter { it.shipId == shipId },
        landColony = legal.filterIsInstance<SfMove.LandColonyShip>().firstOrNull { it.shipId == shipId },
        landTrade = legal.filterIsInstance<SfMove.LandTradeShip>().firstOrNull { it.shipId == shipId },
    )

    /** Derives board highlights from [legal], optional [selectedShipId], and [placementMode]. */
    fun highlights(
        state: StarfarersState,
        legal: List<SfMove>,
        selectedShipId: Int?,
        placementMode: BuildPlacementMode?,
    ): BoardHighlights {
        val spawn = when (placementMode) {
            BuildPlacementMode.COLONY_SHIP ->
                legal.filterIsInstance<SfMove.BuildColonyShip>().map { it.spawnNode }.toSet()
            BuildPlacementMode.TRADE_SHIP ->
                legal.filterIsInstance<SfMove.BuildTradeShip>().map { it.spawnNode }.toSet()
            else -> emptySet()
        }
        val spaceports = if (placementMode == BuildPlacementMode.SPACEPORT) {
            legal.filterIsInstance<SfMove.BuildSpaceport>().map { it.colonyNode }.toSet()
        } else {
            emptySet()
        }

        val movable = legal.filterIsInstance<SfMove.MoveShip>().map { it.shipId }.toSet()
        val actionable = buildSet {
            addAll(movable)
            legal.filterIsInstance<SfMove.ResolveHazard>().forEach { add(it.shipId) }
            legal.filterIsInstance<SfMove.LandColonyShip>().forEach { add(it.shipId) }
            legal.filterIsInstance<SfMove.LandTradeShip>().forEach { add(it.shipId) }
        }

        val activeShip = selectedShipId?.takeIf { it in actionable }
        val moveTargets = if (activeShip != null) {
            legal.filterIsInstance<SfMove.MoveShip>()
                .filter { it.shipId == activeShip }
                .map { it.toNode }
                .toSet()
        } else {
            emptySet()
        }
        val hazardPlanetIds = if (activeShip != null) {
            legal.filterIsInstance<SfMove.ResolveHazard>()
                .filter { it.shipId == activeShip }
                .map { it.planetId }
                .toSet()
        } else {
            emptySet()
        }
        val hazardNodes = hazardPlanetIds
            .flatMap { pid ->
                val pl = state.board.planets.getOrNull(pid) ?: return@flatMap emptyList()
                state.board.sitesForPlanet(pl)
            }
            .toSet()
        val colonyNodes = if (activeShip != null) {
            legal.filterIsInstance<SfMove.LandColonyShip>()
                .filter { it.shipId == activeShip }
                .map { it.siteNode }
                .toSet()
        } else {
            emptySet()
        }
        val tradeNodes = if (activeShip != null) {
            legal.filterIsInstance<SfMove.LandTradeShip>()
                .filter { it.shipId == activeShip }
                .map { state.board.outpost(it.outpostCiv).dockNodeId }
                .toSet()
        } else {
            emptySet()
        }

        return BoardHighlights(
            movableShipIds = movable,
            actionableShipIds = actionable,
            selectedShipId = activeShip,
            moveTargetNodes = moveTargets,
            hazardPlanetNodes = hazardNodes,
            hazardPlanetIds = hazardPlanetIds,
            landColonyNodes = colonyNodes,
            landTradeNodes = tradeNodes,
            spawnNodes = spawn,
            spaceportUpgradeNodes = spaceports,
        )
    }

    /** Outcome of tapping a node or ship on the galaxy canvas. */
    sealed interface TapResult {
        data object Ignored : TapResult
        data class Submit(val move: SfMove) : TapResult
        data class SelectShip(val shipId: Int, val openSheet: Boolean) : TapResult
        data object ClearSelection : TapResult
    }

    /** Resolves a tap on [nodeId] given the active selection and placement mode. */
    fun onNodeTap(
        state: StarfarersState,
        legal: List<SfMove>,
        nodeId: Int,
        selectedShipId: Int?,
        placementMode: BuildPlacementMode?,
    ): TapResult {
        // 1. Placement mode takes priority (building ship or upgrading colony to spaceport).
        // Ignore stray off-target taps so a slightly missed tap doesn't silently cancel placement.
        when (placementMode) {
            BuildPlacementMode.COLONY_SHIP -> {
                legal.filterIsInstance<SfMove.BuildColonyShip>()
                    .firstOrNull { it.spawnNode == nodeId }
                    ?.let { return TapResult.Submit(it) }
                return TapResult.Ignored
            }
            BuildPlacementMode.TRADE_SHIP -> {
                legal.filterIsInstance<SfMove.BuildTradeShip>()
                    .firstOrNull { it.spawnNode == nodeId }
                    ?.let { return TapResult.Submit(it) }
                return TapResult.Ignored
            }
            BuildPlacementMode.SPACEPORT -> {
                legal.filterIsInstance<SfMove.BuildSpaceport>()
                    .firstOrNull { it.colonyNode == nodeId }
                    ?.let { return TapResult.Submit(it) }
                return TapResult.Ignored
            }
            null -> Unit
        }

        // 2. If a ship is already selected, resolve actions on the tapped node.
        if (selectedShipId != null) {
            val actions = shipActions(legal, selectedShipId)
            val ship = state.ships.firstOrNull { it.id == selectedShipId }

            // Direct landing on the ship's current node opens/submits landing or hazard.
            if (ship != null && ship.nodeId == nodeId && actions.hasImmediateAction) {
                return TapResult.SelectShip(selectedShipId, openSheet = true)
            }
            // Landing Colony Ship at tapped site node
            actions.landColony?.takeIf { it.siteNode == nodeId }?.let {
                return TapResult.Submit(it)
            }
            // Docking Trade Ship at tapped outpost dock node
            actions.landTrade?.takeIf { state.board.outpost(it.outpostCiv).dockNodeId == nodeId }?.let {
                return TapResult.Submit(it)
            }
            // Resolving hazard at tapped planet node
            actions.hazards.firstOrNull { hazard ->
                val pl = state.board.planets.getOrNull(hazard.planetId) ?: return@firstOrNull false
                nodeId in state.board.sitesForPlanet(pl)
            }?.let {
                return TapResult.Submit(it)
            }
            // Moving ship along flight lanes
            actions.moves.firstOrNull { it.toNode == nodeId }?.let {
                return TapResult.Submit(it)
            }
        }

        // 3. Tapping a node containing an actionable friendly ship selects it.
        val actionable = highlights(state, legal, null, null).actionableShipIds
        val tappedShip = state.ships.firstOrNull { it.nodeId == nodeId && it.id in actionable }
        if (tappedShip != null) {
            val sa = shipActions(legal, tappedShip.id)
            return TapResult.SelectShip(
                shipId = tappedShip.id,
                openSheet = sa.hasImmediateAction && sa.moves.isEmpty(),
            )
        }

        return if (selectedShipId != null) TapResult.ClearSelection else TapResult.Ignored
    }

    /** Bank trade options grouped by the resource given away. */
    fun bankTradesFrom(legal: List<SfMove>, give: SfResource): List<SfMove.BankTrade> =
        legal.filterIsInstance<SfMove.BankTrade>().filter { it.give == give }

    fun legalBankGives(legal: List<SfMove>): Set<SfResource> =
        legal.filterIsInstance<SfMove.BankTrade>().map { it.give }.toSet()

    fun legalSpawnNodes(legal: List<SfMove>, mode: BuildPlacementMode): List<Int> = when (mode) {
        BuildPlacementMode.COLONY_SHIP ->
            legal.filterIsInstance<SfMove.BuildColonyShip>().map { it.spawnNode }
        BuildPlacementMode.TRADE_SHIP ->
            legal.filterIsInstance<SfMove.BuildTradeShip>().map { it.spawnNode }
        BuildPlacementMode.SPACEPORT ->
            legal.filterIsInstance<SfMove.BuildSpaceport>().map { it.colonyNode }
    }

    /** Stations currently built at [civ] across all players and Freight Pods needed to dock next. */
    fun requiredPodsToDock(state: StarfarersState, civ: AlienCiv): Int =
        state.totalStationsAt(civ) + 1

    /** Available Steal targets directly from [legal]. */
    fun stealTargets(legal: List<SfMove>): List<SfMove.StealResource> =
        legal.filterIsInstance<SfMove.StealResource>()

    /** Available Counter accepts directly from [legal]. */
    fun acceptCounters(legal: List<SfMove>): List<SfMove.AcceptCounter> =
        legal.filterIsInstance<SfMove.AcceptCounter>()

    /** Available Encounter choices directly from [legal]. */
    fun encounterChoices(legal: List<SfMove>): List<SfMove.EncounterChoice> =
        legal.filterIsInstance<SfMove.EncounterChoice>().sortedBy { it.choiceIndex }
}
