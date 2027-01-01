package org.prolibertate.games.mcp

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.catan.BuildingType
import org.prolibertate.games.game.catan.CatanPhase
import org.prolibertate.games.game.catan.CatanRules
import org.prolibertate.games.game.catan.CatanState
import org.prolibertate.games.game.catan.MAX_CITIES
import org.prolibertate.games.game.catan.MAX_ROADS
import org.prolibertate.games.game.catan.MAX_SETTLEMENTS
import org.prolibertate.games.game.catan.NO_PLAYER
import org.prolibertate.games.game.catan.Resource

/** Rich diagnostic explainer for Katan (base, C&K, Seafarers, and T&B). */
object CatanExplainer : GameExplainer {
    override val gameId: String = GameCatalog.CATAN

    override fun explain(session: InspectedSession, args: JsonObject): JsonObject {
        val state = session.state as CatanState
        val focusSeat = (args.int("seat") ?: session.localSeat ?: CatanRules.currentSeat(state) ?: state.turn)
            .coerceIn(0, state.playerCount - 1)
        val focusVertex = args.int("nodeId")
        val currentSeat = CatanRules.currentSeat(state)
        val legalForCurrent = if (currentSeat != null) CatanRules.legalMoves(state, currentSeat) else emptyList()
        val publicVps = CatanRules.publicVictoryPoints(state)

        return buildJsonObject {
            put("id", session.id)
            put("gameId", gameId)
            put("explainer", "catan")
            put("phase", state.phase.name)
            put("phaseMeaning", explainPhase(state))
            put("turnNumber", state.turnNumber)
            put("turnOwnerSeat", state.turn)
            put("turnOwnerName", seatName(session, state.turn))
            put("currentSeat", currentSeat ?: -1)
            put("pointsToWin", state.options.pointsToWin)
            put("expansions", state.options.expansions.joinToString(", ") { it.name }.ifEmpty { "BASE" })
            if (state.lastDice.isNotEmpty()) {
                put("lastDice", "${state.lastDice.joinToString(" + ")} = ${state.lastDice.sum()}")
            }
            put("robberHexIndex", state.robber)
            put("longestRoadOwner", state.longestRoadOwner?.let { seatName(session, it) } ?: "None")
            put("largestArmyOwner", state.largestArmyOwner?.let { seatName(session, it) } ?: "None")
            state.harbormaster?.let { put("harbormaster", seatName(session, it)) }
            state.pendingTrade?.let { tr ->
                putJsonObject("pendingTrade") {
                    put("by", seatName(session, tr.by))
                    put("to", tr.to?.let { seatName(session, it) } ?: "Everyone")
                    put("asking", if (tr.asking >= 0) seatName(session, tr.asking) else "None")
                    put("give", tr.give.groupingBy { it }.eachCount().entries.joinToString(", ") { "${it.key.name}: ${it.value}" })
                    put("get", tr.get.groupingBy { it }.eachCount().entries.joinToString(", ") { "${it.key.name}: ${it.value}" })
                    put("counters", tr.counters.size)
                }
            }

            putJsonArray("players") {
                for (seat in 0 until state.playerCount) {
                    val settlements = state.buildings.count { it?.owner == seat && it.type == BuildingType.SETTLEMENT }
                    val cities = state.buildings.count { it?.owner == seat && it.type == BuildingType.CITY }
                    val roads = state.roads.count { it == seat }
                    val resVisible = !session.authoritative || state.resources[seat].isNotEmpty()
                    add(buildJsonObject {
                        put("seat", seat)
                        put("name", seatName(session, seat))
                        put("publicVp", publicVps.getOrElse(seat) { 0 })
                        put("resourceCount", state.resourceCount(seat))
                        if (resVisible && seat == focusSeat) {
                            put("resources", formatRes(state.resources[seat]))
                        }
                        put("settlements", "$settlements/$MAX_SETTLEMENTS")
                        put("cities", "$cities/$MAX_CITIES")
                        put("roads", "$roads/$MAX_ROADS")
                        put("longestRoadLength", CatanRules.longestRoadFor(state, seat))
                        put("knightsPlayed", state.knightsPlayed.getOrElse(seat) { 0 })
                        put("devCardCount", state.devHandCounts.getOrElse(seat) { 0 })
                        if (CatanRules.harbormasterGame(state)) {
                            put("harbourPoints", CatanRules.harbourPoints(state, seat))
                        }
                    })
                }
            }

            // Build readiness for focus seat
            val settlementsBuilt = state.buildings.count { it?.owner == focusSeat && it.type == BuildingType.SETTLEMENT }
            val citiesBuilt = state.buildings.count { it?.owner == focusSeat && it.type == BuildingType.CITY }
            val roadsBuilt = state.roads.count { it == focusSeat }
            val openSettlements = CatanRules.settlementVertices(state, focusSeat).size
            val openCities = CatanRules.cityVertices(state, focusSeat).size
            val openRoads = CatanRules.roadMoves(state, focusSeat).size
            putJsonObject("buildReadiness") {
                put("seat", focusSeat)
                put("road", affordability(state, focusSeat, CatanRules.ROAD_COST, roadsBuilt < MAX_ROADS && openRoads > 0, "roadsBuilt=$roadsBuilt/$MAX_ROADS, openEdges=$openRoads"))
                put("settlement", affordability(state, focusSeat, CatanRules.SETTLEMENT_COST, settlementsBuilt < MAX_SETTLEMENTS && openSettlements > 0, "settlementsBuilt=$settlementsBuilt/$MAX_SETTLEMENTS, openVertices=$openSettlements"))
                put("city", affordability(state, focusSeat, CatanRules.CITY_COST, citiesBuilt < MAX_CITIES && openCities > 0, "citiesBuilt=$citiesBuilt/$MAX_CITIES, upgradeableSettlements=$openCities"))
                put("devCard", affordability(state, focusSeat, CatanRules.DEV_COST, state.devDeck.isNotEmpty(), "devDeck empty or unavailable"))
                putJsonObject("portTradeRatios") {
                    for (res in Resource.entries) {
                        put(res.name, "${CatanRules.bestPortRatio(state, focusSeat, res)}:1")
                    }
                }
            }

            if (focusVertex != null && focusVertex in 0 until state.topo.VERTEX_COUNT) {
                put("focusedVertex", explainVertex(state, session, focusSeat, focusVertex))
            }

            state.ck?.let { ck ->
                putJsonObject("citiesAndKnights") {
                    put("barbarianPosition", ck.barbarians)
                    put("choresPending", ck.chores.size)
                    put("resumePhase", ck.back.name)
                }
            }
            state.sea?.let { sea ->
                putJsonObject("seafarers") {
                    put("scenario", sea.scenario.name)
                    put("pirateHex", sea.pirate)
                    put("goldOwedCount", sea.gold.size)
                }
            }

            put("legalMoveCount", legalForCurrent.size)
            putJsonArray("legalMoveSummary") {
                val grouped = legalForCurrent.groupingBy { it::class.simpleName ?: "Move" }.eachCount()
                for ((k, v) in grouped) {
                    add(buildJsonObject {
                        put("type", k)
                        put("count", v)
                    })
                }
            }
            putJsonArray("recentGameLog") {
                for (line in state.log.takeLast(12)) {
                    add(JsonPrimitive(line))
                }
            }
            if (session.history.isNotEmpty()) {
                putJsonArray("recentEvents") {
                    for (ev in session.history.takeLast(10)) {
                        add(buildJsonObject {
                            put("seq", ev.seq)
                            put("actor", ev.actor)
                            ev.seat?.let { put("seat", it) }
                            put("summary", ev.summary)
                            if (ev.note.isNotBlank()) put("note", ev.note)
                        })
                    }
                }
            }
        }
    }

    private fun explainVertex(state: CatanState, session: InspectedSession, seat: Int, v: Int): JsonObject {
        val building = state.buildings[v]
        val adjHexes = state.topo.VERTEX_HEXES[v]
        val adjNeighbors = state.topo.VERTEX_NEIGHBORS[v]
        val adjEdges = state.topo.VERTEX_EDGES[v]
        val blockers = mutableListOf<String>()
        if (building != null) blockers += "Occupied by ${seatName(session, building.owner)}'s ${building.type.name}."
        if (!state.topo.vertexLand[v]) blockers += "Vertex is in open sea."
        val tooClose = adjNeighbors.any { state.buildings[it] != null }
        if (tooClose) blockers += "Violates distance rule (adjacent vertex already has a building)."
        val connectedByRoad = adjEdges.any { state.roads[it] == seat }
        if (state.phase == CatanPhase.PLAYING && !connectedByRoad) {
            blockers += "No friendly road/ship connects to vertex $v."
        }
        return buildJsonObject {
            put("vertex", v)
            put("canBuildSettlementHere", blockers.isEmpty())
            putJsonArray("adjacentHexes") {
                for (h in adjHexes) {
                    add(buildJsonObject {
                        put("hexIndex", h)
                        put("terrain", state.terrains[h].name)
                        put("number", state.numbers[h])
                        put("hasRobber", state.robber == h)
                    })
                }
            }
            putJsonArray("blockers") {
                blockers.forEach { add(JsonPrimitive(it)) }
            }
        }
    }

    private fun explainPhase(state: CatanState): String = when (state.phase) {
        CatanPhase.SETUP_FIRST -> "Initial setup (round 1): place a settlement and adjacent road."
        CatanPhase.SETUP_SECOND -> "Initial setup (round 2, reverse order): place second settlement (collects starting resources) and road."
        CatanPhase.AWAIT_ROLL -> "Active player must roll the dice."
        CatanPhase.GOLD -> "Seafarers: waiting for a player to choose resource(s) earned from a gold field."
        CatanPhase.DISCARDING -> "A 7 was rolled; ${state.discardSeat?.let { "seat $it" } ?: "a player"} with >7 cards must discard half."
        CatanPhase.ROBBER -> "Active player must move the robber to another hex and optionally steal."
        CatanPhase.PLAYING -> "Main turn: build, buy/play dev cards, trade with bank or players, or end turn."
        CatanPhase.FREE_ROADS -> "Road Building card active: ${state.pendingFreeRoads} free road(s) left to place."
        CatanPhase.TRADE_PENDING -> "Waiting for the asked player to accept, decline, or counter the trade offer."
        CatanPhase.TRADE_COUNTERS -> "Waiting for the offerer to accept a counter-offer or cancel."
        CatanPhase.CHORE -> "Cities & Knights chore pending (${state.ck?.chores?.size ?: 0} remaining)."
        CatanPhase.GAME_OVER -> "Game finished."
        else -> "Expansion phase: ${state.phase.name}"
    }

    private fun affordability(
        state: CatanState,
        seat: Int,
        cost: Map<Resource, Int>,
        extraOk: Boolean,
        extraBlocker: String,
    ): String {
        val hand = state.resources[seat]
        val missing = cost.entries.mapNotNull { (r, need) ->
            val have = hand[r] ?: 0
            if (have < need) "${need - have} ${r.name}" else null
        }
        return when {
            missing.isEmpty() && extraOk -> "Ready"
            missing.isNotEmpty() && !extraOk -> "Missing ${missing.joinToString(", ")}; also $extraBlocker"
            missing.isNotEmpty() -> "Missing ${missing.joinToString(", ")}"
            else -> "Blocked: $extraBlocker"
        }
    }

    private fun formatRes(hand: Map<Resource, Int>): String =
        if (hand.isEmpty()) "none"
        else hand.entries.filter { it.value > 0 }.joinToString(", ") { "${it.key.name}: ${it.value}" }.ifEmpty { "none" }

    private fun seatName(session: InspectedSession, seat: Int): String =
        session.config.seats.firstOrNull { it.seat == seat }?.name ?: "Seat $seat"
}
