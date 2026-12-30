package org.prolibertate.games.mcp

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.prolibertate.games.game.GameCatalog
import org.prolibertate.games.game.starfarers.AlienCiv
import org.prolibertate.games.game.starfarers.DUMMY_PLAYER
import org.prolibertate.games.game.starfarers.NO_PLAYER
import org.prolibertate.games.game.starfarers.NodeKind
import org.prolibertate.games.game.starfarers.PlanetTokenKind
import org.prolibertate.games.game.starfarers.SF_MAX_STATIONS_PER_OUTPOST
import org.prolibertate.games.game.starfarers.SF_PIECES_PER_MEDAL
import org.prolibertate.games.game.starfarers.SF_FRIENDSHIP_MARKER_VP
import org.prolibertate.games.game.starfarers.SfMove
import org.prolibertate.games.game.starfarers.SfPhase
import org.prolibertate.games.game.starfarers.SfPlayerState
import org.prolibertate.games.game.starfarers.SfResource
import org.prolibertate.games.game.starfarers.StarfarersRules
import org.prolibertate.games.game.starfarers.StarfarersState
import org.prolibertate.games.game.starfarers.UpgradeKind

/** Rich diagnostic explainer for Starfarers of Katan. */
object StarfarersExplainer : GameExplainer {
    override val gameId: String = GameCatalog.STARFARERS

    override fun explain(session: InspectedSession, args: JsonObject): JsonObject {
        val state = session.state as StarfarersState
        val focusSeat = (args.int("seat") ?: session.localSeat ?: StarfarersRules.currentSeat(state) ?: state.turn)
            .coerceIn(0, state.players.lastIndex)
        val focusNode = args.int("nodeId")
        val focusPlanet = args.int("planetId")
        val topic = args.str("topic")?.lowercase()?.trim().orEmpty()
        val currentSeat = StarfarersRules.currentSeat(state)
        val legalForCurrent = if (currentSeat != null) StarfarersRules.legalMoves(state, currentSeat) else emptyList()

        return buildJsonObject {
            put("id", session.id)
            put("gameId", gameId)
            put("explainer", "starfarers")
            put("phase", state.phase.name)
            put("phaseMeaning", explainPhase(state))
            put("turnNumber", state.turnNumber)
            put("turnOwnerSeat", state.turn)
            put("turnOwnerName", state.seatNames.getOrElse(state.turn) { "Seat ${state.turn}" })
            put("currentSeat", currentSeat ?: -1)
            put("pointsToWin", state.options.pointsToWin)
            put("maxColoniesPerSystem", state.options.maxColoniesPerSystem)
            put("lastEvent", state.lastEvent)
            state.lastDice?.let {
                put("lastDice", "${it.die1} + ${it.die2} = ${it.sum}")
            }
            if (state.lastBalls.isNotEmpty()) {
                put("lastMothershipShake", "${state.lastBalls.joinToString(", ") { it.name }} (baseSpeed=${state.lastBaseSpeed}, totalSpeed=${state.lastTotalSpeed})")
            }
            if (state.pendingDiscards.isNotEmpty()) {
                putJsonObject("pendingDiscards") {
                    for ((seat, count) in state.pendingDiscards) {
                        put(state.seatNames.getOrElse(seat) { "Seat $seat" }, count)
                    }
                }
            }
            state.activeEncounter?.let { enc ->
                putJsonObject("activeEncounter") {
                    put("cardId", enc.cardId)
                    put("title", enc.title)
                    put("category", enc.category.name)
                    put("prompt", enc.prompt)
                    putJsonArray("choices") {
                        enc.choices.forEachIndexed { idx, label ->
                            add(buildJsonObject {
                                put("index", idx)
                                put("label", label)
                            })
                        }
                    }
                }
            }
            state.tradeOffer?.let { offer ->
                putJsonObject("activeTradeOffer") {
                    put("fromSeat", offer.fromSeat)
                    put("targetSeat", offer.targetSeat ?: -1)
                    put("give", formatResMap(offer.give))
                    put("want", formatResMap(offer.want))
                }
            }

            // Players summary & VP breakdown
            putJsonArray("players") {
                for (p in state.players) {
                    val markers = state.friendshipMarkers.entries.filter { it.value == p.seat }.map { it.key.label }
                    val colonyVp = p.colonies.size
                    val spaceportVp = p.spaceports.size * 2
                    val markerVp = markers.size * SF_FRIENDSHIP_MARKER_VP
                    val medalVp = p.fameMedals + (p.famePieces / SF_PIECES_PER_MEDAL)
                    val handVisible = !state.redacted || p.seat == focusSeat
                    add(buildJsonObject {
                        put("seat", p.seat)
                        put("name", state.seatNames.getOrElse(p.seat) { "Seat ${p.seat}" })
                        put("vp", state.victoryPoints(p.seat))
                        putJsonObject("vpBreakdown") {
                            put("colonies", colonyVp)
                            put("spaceports", spaceportVp)
                            put("friendshipMarkers", markerVp)
                            put("fameMedalsAndPieces", medalVp)
                            put("looseFamePieces", p.famePieces)
                        }
                        put("handCount", p.handCount)
                        if (handVisible) put("hand", formatResMap(p.hand))
                        put("boosters", p.boosters)
                        put("cannons", p.cannons)
                        put("freightPods", p.freightPods)
                        put("effectiveCombat", p.effectiveCombat)
                        put("effectiveSpeedBonus", p.effectiveSpeedBonus)
                        put("earthSupplyAtCurrentVp", state.earthSupplyCount(p.seat))
                        put("freeColonies", state.freeColonies(p.seat))
                        put("freeStations", state.freeStations(p.seat))
                        put("freeTransporters", state.freeTransporters(p.seat))
                        put("shipsInSpace", state.shipsOf(p.seat).size)
                        if (markers.isNotEmpty()) {
                            putJsonArray("friendshipMarkersHeld") { markers.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                        }
                    })
                }
            }

            // Focus player's build affordability / blockers
            val fp = state.players[focusSeat]
            if (!state.redacted || focusSeat == session.localSeat || !session.authoritative) {
                putJsonObject("buildReadiness") {
                    put("seat", focusSeat)
                    put("colonyShip", affordabilityNote(fp, StarfarersRules.COLONY_SHIP_COST, state.freeColonies(focusSeat) > 0 && state.freeTransporters(focusSeat) > 0 && fp.spaceports.isNotEmpty(), "needs free colony, free transporter hull, and a spaceport"))
                    put("tradeShip", affordabilityNote(fp, StarfarersRules.TRADE_SHIP_COST, state.freeStations(focusSeat) > 0 && state.freeTransporters(focusSeat) > 0 && fp.spaceports.isNotEmpty(), "needs free trade station, free transporter hull, and a spaceport"))
                    put("spaceport", affordabilityNote(fp, StarfarersRules.SPACEPORT_COST, fp.colonies.isNotEmpty() && fp.freeSpaceports > 0, "needs an existing colony to upgrade and a free spaceport piece"))
                    put("booster", affordabilityNote(fp, StarfarersRules.upgradeCost(UpgradeKind.BOOSTER), state.boxBoostersLeft > 0 && fp.boosters < 6, "box supply or cap reached"))
                    put("cannon", affordabilityNote(fp, StarfarersRules.upgradeCost(UpgradeKind.CANNON), state.boxCannonsLeft > 0 && fp.cannons < 6, "box supply or cap reached"))
                    put("freightPod", affordabilityNote(fp, StarfarersRules.upgradeCost(UpgradeKind.FREIGHT_POD), state.boxFreightPodsLeft > 0 && fp.freightPods < 5, "box supply or cap reached"))
                    putJsonObject("bankTradeRatios") {
                        for (res in SfResource.entries) {
                            put(res.label, "${fp.bankTradeRatio(res)}:1")
                        }
                    }
                }
            }

            // Active ships
            putJsonArray("ships") {
                for (s in state.ships) {
                    val node = state.board.node(s.nodeId)
                    val sys = state.board.systemOfNode(s.nodeId)
                    add(buildJsonObject {
                        put("id", s.id)
                        put("owner", s.owner)
                        put("ownerName", state.seatNames.getOrElse(s.owner) { "Seat ${s.owner}" })
                        put("kind", s.kind.label)
                        put("nodeId", s.nodeId)
                        put("nodeKind", node.kind.name)
                        put("system", sys?.name ?: "")
                        put("mpLeft", s.mpLeft)
                    })
                }
            }

            // Colony-site blockers (always included if topic is colonies/hazards or a node/planet is focused)
            if (focusNode != null && focusNode in state.board.nodes.indices) {
                put("focusedNode", explainNode(state, focusSeat, focusNode))
            }
            if (focusPlanet != null && focusPlanet in state.board.planets.indices) {
                put("focusedPlanet", explainPlanet(state, focusSeat, focusPlanet))
            }
            if (topic == "hazards" || topic == "colonies" || topic == "overview" || topic.isEmpty()) {
                putJsonArray("activeHazards") {
                    for (pl in state.board.planets) {
                        if (pl.faceDown) continue
                        if (pl.tokenKind == PlanetTokenKind.PIRATE_BASE || pl.tokenKind == PlanetTokenKind.ICE_PLANET) {
                            add(explainPlanet(state, focusSeat, pl.id))
                        }
                    }
                }
            }
            if (topic == "outposts" || topic == "trades" || topic.isEmpty()) {
                putJsonArray("outposts") {
                    for (civ in AlienCiv.entries) {
                        val total = state.totalStationsAt(civ)
                        val fpStations = fp.stations[civ] ?: 0
                        val canDock = total < SF_MAX_STATIONS_PER_OUTPOST && fp.freightPods > total
                        add(buildJsonObject {
                            put("civ", civ.label)
                            put("totalStations", "$total/$SF_MAX_STATIONS_PER_OUTPOST")
                            put("focusSeatStations", fpStations)
                            put("markerHolder", state.friendshipMarkers[civ]?.takeIf { it >= 0 }?.let { state.seatNames.getOrElse(it) { "Seat $it" } } ?: "None")
                            put("canFocusSeatDock", canDock)
                            if (!canDock) {
                                put("blocker", if (total >= SF_MAX_STATIONS_PER_OUTPOST) "Outpost is full ($SF_MAX_STATIONS_PER_OUTPOST/$SF_MAX_STATIONS_PER_OUTPOST)." else "Need > $total Freight Pods (currently ${fp.freightPods}).")
                            }
                        })
                    }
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
                    add(kotlinx.serialization.json.JsonPrimitive(line))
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

    private fun explainPhase(state: StarfarersState): String = when (state.phase) {
        SfPhase.AWAIT_ROLL -> "Waiting for active player to roll 2d6 for planetary production (or 7) and collect Supplies from Earth."
        SfPhase.DISCARDING -> "A 7 was rolled; players exceeding their discard threshold (7 + Diplomat Shield bonus) must discard half rounded down."
        SfPhase.STEAL -> "After a 7 and discards, the active player must steal 1 random card from an opponent holding cards."
        SfPhase.TRADE_BUILD -> "Active player may trade with the Supply bank or other players, build ships/spaceports/Mothership upgrades, or launch Flight."
        SfPhase.TRADE_PENDING -> "Waiting for opponents to accept, decline, or counter the active domestic trade offer."
        SfPhase.TRADE_COUNTERS -> "Active player must accept a counter-offer or cancel the trade."
        SfPhase.ENCOUNTER -> "A black ball came out during Mothership shake; active player must choose an option on the Encounter Card before Flight begins."
        SfPhase.FLIGHT -> "Active player moves ships using remaining MP, resolves adjacent hazards (Pirate Bases / Ice Planets), lands colonies/trade stations, or ends turn."
        SfPhase.GAME_OVER -> "Game finished."
    }

    private fun explainNode(state: StarfarersState, seat: Int, nodeId: Int): JsonObject {
        val node = state.board.node(nodeId)
        val sys = state.board.systemOfNode(nodeId)
        val owner = state.siteOwner(nodeId)
        val adjPlanets = state.board.planetsAdjacentToSite(nodeId)
        val blockers = mutableListOf<String>()
        if (node.kind != NodeKind.HOME_SITE && node.kind != NodeKind.PLANET_SITE) {
            blockers += "Node kind is ${node.kind.name}, not a colony site."
        }
        if (owner == DUMMY_PLAYER) blockers += "Occupied by the dummy 4th-player block (3-player setup)."
        else if (owner != NO_PLAYER) blockers += "Already occupied by ${state.seatNames.getOrElse(owner) { "Seat $owner" }}."
        for (pl in adjPlanets) {
            if (pl.faceDown) blockers += "Adjacent planet #${pl.id} (${pl.resource.label}) is still face-down; fly a ship adjacent to reveal it first."
            else if (pl.tokenKind == PlanetTokenKind.PIRATE_BASE) blockers += "Blocked by Pirate Base on planet #${pl.id} (requires ${pl.challengeThreshold} Cannons or combat roll)."
            else if (pl.tokenKind == PlanetTokenKind.ICE_PLANET) blockers += "Blocked by Ice Planet on planet #${pl.id} (requires ${pl.challengeThreshold} Freight Pods)."
        }
        if (sys != null) {
            val count = state.coloniesInSystem(sys.id)
            if (count >= state.options.maxColoniesPerSystem) {
                blockers += "System ${sys.name} is at its colony cap ($count/${state.options.maxColoniesPerSystem})."
            }
        }
        return buildJsonObject {
            put("nodeId", nodeId)
            put("kind", node.kind.name)
            put("system", sys?.name ?: "")
            put("owner", when (owner) {
                NO_PLAYER -> "Unoccupied"
                DUMMY_PLAYER -> "Dummy block"
                else -> state.seatNames.getOrElse(owner) { "Seat $owner" }
            })
            put("canLandColony", blockers.isEmpty())
            putJsonArray("adjacentPlanets") {
                for (pl in adjPlanets) {
                    add(explainPlanet(state, seat, pl.id))
                }
            }
            putJsonArray("blockers") {
                blockers.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            }
        }
    }

    private fun explainPlanet(state: StarfarersState, seat: Int, planetId: Int): JsonObject {
        val pl = state.board.planets[planetId]
        val sys = state.board.systems.firstOrNull { it.id == pl.systemId }
        val p = state.players[seat]
        return buildJsonObject {
            put("planetId", pl.id)
            put("system", sys?.name ?: "")
            put("resource", pl.resource.label)
            put("faceDown", pl.faceDown)
            put("tokenKind", pl.tokenKind.name)
            if (pl.number > 0) put("number", pl.number)
            if (pl.challengeThreshold > 0) put("challengeThreshold", pl.challengeThreshold)
            when (pl.tokenKind) {
                PlanetTokenKind.PIRATE_BASE -> {
                    val autoWin = p.effectiveCombat >= pl.challengeThreshold
                    val rollWin = p.effectiveCombat + 5 >= pl.challengeThreshold
                    put("resolutionNote", "Needs ${pl.challengeThreshold} combat. Seat $seat has ${p.effectiveCombat} effective combat (${p.cannons} Cannons + ${p.combatBonusFromCards} card bonus). Auto-win=$autoWin, reachable with shake=$rollWin.")
                }
                PlanetTokenKind.ICE_PLANET -> {
                    put("resolutionNote", "Needs ${pl.challengeThreshold} Freight Pods. Seat $seat has ${p.freightPods}. Can clear=${p.freightPods >= pl.challengeThreshold}.")
                }
                else -> Unit
            }
            putJsonArray("adjacentSites") {
                state.board.sitesForPlanet(pl).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            }
        }
    }

    private fun affordabilityNote(
        p: SfPlayerState,
        cost: Map<SfResource, Int>,
        extraOk: Boolean,
        extraBlocker: String,
    ): String {
        val missing = cost.entries.mapNotNull { (res, need) ->
            val have = p.countOf(res)
            if (have < need) "${need - have} ${res.label}" else null
        }
        return when {
            missing.isEmpty() && extraOk -> "Ready"
            missing.isNotEmpty() && !extraOk -> "Missing ${missing.joinToString(", ")}; also $extraBlocker"
            missing.isNotEmpty() -> "Missing ${missing.joinToString(", ")}"
            else -> "Blocked: $extraBlocker"
        }
    }

    private fun formatResMap(map: Map<SfResource, Int>): String =
        if (map.isEmpty()) "none"
        else map.entries.filter { it.value > 0 }.joinToString(", ") { "${it.key.label}: ${it.value}" }.ifEmpty { "none" }
}
