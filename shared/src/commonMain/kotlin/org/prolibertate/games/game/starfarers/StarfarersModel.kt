package org.prolibertate.games.game.starfarers

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

// ---------------------------------------------------------------------------
// Core constants (2019 revised edition — see docs/RULES-starfarers.md)
// ---------------------------------------------------------------------------

/** Sentinel stored when a site, marker, or owner slot is unclaimed. */
const val NO_PLAYER = -1

/** Sentinel stored for the blocked 4th home sites in 3-player mode. */
const val DUMMY_PLAYER = -2

/** Default victory points needed to win. */
const val SF_WIN_POINTS = 15

/** Per-player piece limits (92 pieces total across 4 colors). */
const val SF_MAX_COLONIES = 9
const val SF_MAX_SPACEPORTS = 3
const val SF_MAX_STATIONS = 7
const val SF_MAX_TRANSPORTERS = 3

/** Per-player Mothership upgrade caps. */
const val SF_MAX_BOOSTERS = 6
const val SF_MAX_CANNONS = 6
const val SF_MAX_FREIGHT_PODS = 5

/** Box supply totals for Mothership upgrades. */
const val SF_BOX_BOOSTERS = 24
const val SF_BOX_CANNONS = 24
const val SF_BOX_FREIGHT_PODS = 20

/** Resource card distribution: 20 per type (12 open Supply + 8 Reserve "?"). */
const val SF_TOTAL_PER_RESOURCE = 20
const val SF_SUPPLY_PER_RESOURCE = 12
const val SF_RESERVE_PER_RESOURCE = 8

/** Maximum cards before rolling a 7 triggers a discard. */
const val SF_HAND_DISCARD_LIMIT = 7

/** VP awarded for holding an Alien Friendship Marker. */
const val SF_FRIENDSHIP_MARKER_VP = 2

/** Loose Fame Medal pieces required to form 1 VP. */
const val SF_PIECES_PER_MEDAL = 2

/** Maximum trade stations per Alien Outpost. */
const val SF_MAX_STATIONS_PER_OUTPOST = 5

/** Total Encounter Cards in the deck. */
const val SF_ENCOUNTER_DECK_SIZE = 32

// ---------------------------------------------------------------------------
// Enums
// ---------------------------------------------------------------------------

/** The five resources of Starfarers of Katan (20 cards each = 100 total). */
@Serializable
enum class SfResource(val label: String) {
    FUEL("Fuel"),
    FOOD("Food"),
    ORE("Ore"),
    CARBON("Carbon"),
    GOODS("Trade Goods"),
}

/** The four base-game Alien Civilizations (3–4 players). */
@Serializable
enum class AlienCiv(val label: String) {
    GREEN_FOLK("Green Folk"),
    MERCHANTS("Merchants"),
    SCIENTISTS("Scientists"),
    DIPLOMATS("Diplomats"),
}

/** Active transporter ship configurations. */
@Serializable
enum class ShipKind(val label: String) {
    COLONY("Colony Ship"),
    TRADE("Trade Ship"),
}

/** Mothership module upgrades. */
@Serializable
enum class UpgradeKind(val label: String) {
    BOOSTER("Booster"),
    CANNON("Cannon"),
    FREIGHT_POD("Freight Pod"),
}

/**
 * The 5 balls inside each player's Mothership shaker:
 * 2 Yellow (2), 1 Red (3), 1 Blue (1), 1 Black (Encounter / 0 combat).
 */
@Serializable
enum class SfBall(val value: Int, val isEncounter: Boolean = false) {
    YELLOW(2),
    RED(3),
    BLUE(1),
    BLACK(0, isEncounter = true),
}

/** Classification of board intersections (nodes). */
@Serializable
enum class NodeKind {
    /** Building site on a Home System (Catanian Colony). */
    HOME_SITE,

    /** Building site on a Deep-Space Planetary System. */
    PLANET_SITE,

    /** Docking intersection at an Alien Civilization Outpost. */
    OUTPOST_DOCK,

    /** Empty space / flight lane junction. */
    SPACE,
}

/** Classification of planetary systems. */
@Serializable
enum class SystemKind {
    HOME,
    DEEP_SPACE,
}

/** State of a deep-space planet's token disc. */
@Serializable
enum class PlanetTokenKind {
    FACE_DOWN,
    NUMBER,
    PIRATE_BASE,
    ICE_PLANET,
    CLEARED_NUMBER,
}

/** Turn phases for Starfarers of Katan. */
@Serializable
enum class SfPhase {
    /** Active player rolls 2d6 (production or 7) + collects Supplies from Earth. */
    AWAIT_ROLL,

    /** After a 7, seats over their discard threshold drop half rounded down. */
    DISCARDING,

    /** After a 7 (and discards), active player steals 1 random card from an opponent. */
    STEAL,

    /** Active player trades (supply or domestic), builds ships/spaceports/upgrades, or launches Flight. */
    TRADE_BUILD,

    /** Opponents respond to the active player's domestic trade offer. */
    TRADE_PENDING,

    /** Active player accepts a counter-offer or cancels the trade. */
    TRADE_COUNTERS,

    /** Active player chooses an option on the drawn Encounter Card. */
    ENCOUNTER,

    /** Active player moves ships, resolves hazards, founds colonies/stations, and ends turn. */
    FLIGHT,

    /** A player has reached `options.pointsToWin` VP. */
    GAME_OVER,
}

/** Response status for a seat on a pending domestic trade offer. */
@Serializable
enum class SfTradeResponse {
    PENDING,
    ACCEPTED,
    DECLINED,
    COUNTERED,
}

/** Thematic category of an Encounter Card. */
@Serializable
enum class EncounterCategory {
    PIRATES,
    MERCHANTS,
    DISTRESS,
    COUNCIL,
    WORMHOLE,
    HAZARD,
}

// ---------------------------------------------------------------------------
// Options (with default-safe custom JSON serializer)
// ---------------------------------------------------------------------------

/** Table configuration options for Starfarers of Katan. */
@Serializable(with = StarfarersOptionsSerializer::class)
data class StarfarersOptions(
    val playerCount: Int = 3,
    val pointsToWin: Int = SF_WIN_POINTS,
    val variableBoard: Boolean = true,
    val tutorial: Boolean = false,
) {
    init {
        require(playerCount in 3..4) { "Starfarers seats 3 or 4 players (got $playerCount)" }
        require(pointsToWin in 5..25) { "pointsToWin must be between 5 and 25 (got $pointsToWin)" }
    }

    /** Per-system colony cap: 2 for 3-player games, 3 for 4-player games. */
    val maxColoniesPerSystem: Int get() = if (playerCount == 3) 2 else 3
}

@Serializable
private class StarfarersOptionsWire(
    val playerCount: Int = 3,
    val pointsToWin: Int = SF_WIN_POINTS,
    val variableBoard: Boolean = true,
    val tutorial: Boolean = false,
)

/** Reads legacy or partial JSON objects safely with defaults. */
object StarfarersOptionsSerializer : KSerializer<StarfarersOptions> {
    override val descriptor: SerialDescriptor = StarfarersOptionsWire.serializer().descriptor

    override fun serialize(encoder: Encoder, value: StarfarersOptions) =
        encoder.encodeSerializableValue(
            StarfarersOptionsWire.serializer(),
            StarfarersOptionsWire(value.playerCount, value.pointsToWin, value.variableBoard, value.tutorial),
        )

    override fun deserialize(decoder: Decoder): StarfarersOptions {
        val input = decoder as? JsonDecoder
            ?: return decoder.decodeSerializableValue(StarfarersOptionsWire.serializer()).let {
                StarfarersOptions(it.playerCount, it.pointsToWin, it.variableBoard, it.tutorial)
            }
        val obj = input.decodeJsonElement() as? JsonObject ?: return StarfarersOptions()
        fun intOf(key: String, default: Int): Int =
            (obj[key] as? JsonPrimitive)?.intOrNull ?: default
        fun boolOf(key: String, default: Boolean): Boolean =
            (obj[key] as? JsonPrimitive)?.booleanOrNull ?: default
        val pc = intOf("playerCount", 3).coerceIn(3, 4)
        val ptw = intOf("pointsToWin", SF_WIN_POINTS).coerceIn(5, 25)
        return StarfarersOptions(
            playerCount = pc,
            pointsToWin = ptw,
            variableBoard = boolOf("variableBoard", true),
            tutorial = boolOf("tutorial", false),
        )
    }
}

// ---------------------------------------------------------------------------
// Alien Friendship Cards (20 total: 5 per civilization)
// ---------------------------------------------------------------------------

/** All 20 permanent Friendship Cards across the 4 Alien Civilizations. */
@Serializable
enum class FriendshipCard(
    val civ: AlienCiv,
    val title: String,
    val description: String,
    val prodBonus: SfResource? = null,
    val tradeRatioResource: SfResource? = null,
    val tradeRatio: Int = 0,
    val speedBonus: Int = 0,
    val combatBonus: Int = 0,
    val extraEarthSupply: Int = 0,
    val extraDiscardLimit: Int = 0,
    val tributeReduction: Int = 0,
    val instantFamePieces: Int = 0,
) {
    // Green Folk (5): +1 bonus resource whenever producing that resource
    GREEN_FUEL(AlienCiv.GREEN_FOLK, "Fuel Hydroponics", "+1 Fuel on any Fuel production.", prodBonus = SfResource.FUEL),
    GREEN_FOOD(AlienCiv.GREEN_FOLK, "Orbital Gardens", "+1 Food on any Food production.", prodBonus = SfResource.FOOD),
    GREEN_ORE(AlienCiv.GREEN_FOLK, "Deep Core Drills", "+1 Ore on any Ore production.", prodBonus = SfResource.ORE),
    GREEN_CARBON(AlienCiv.GREEN_FOLK, "Carbon Harvesters", "+1 Carbon on any Carbon production.", prodBonus = SfResource.CARBON),
    GREEN_GOODS(AlienCiv.GREEN_FOLK, "Bio-Artisans", "+1 Trade Goods on any Goods production.", prodBonus = SfResource.GOODS),

    // Merchants (5): improved Supply bank trade ratios
    MERCH_FUEL(AlienCiv.MERCHANTS, "Fuel Charter", "Trade Fuel 2:1 at the Supply.", tradeRatioResource = SfResource.FUEL, tradeRatio = 2),
    MERCH_FOOD(AlienCiv.MERCHANTS, "Provisions Guild", "Trade Food 2:1 at the Supply.", tradeRatioResource = SfResource.FOOD, tradeRatio = 2),
    MERCH_ORE(AlienCiv.MERCHANTS, "Ore Exchange", "Trade Ore 2:1 at the Supply.", tradeRatioResource = SfResource.ORE, tradeRatio = 2),
    MERCH_CARBON(AlienCiv.MERCHANTS, "Carbon Syndicate", "Trade Carbon 2:1 at the Supply.", tradeRatioResource = SfResource.CARBON, tradeRatio = 2),
    MERCH_GOODS(AlienCiv.MERCHANTS, "Luxury Tariff", "Trade Goods 1:1 at the Supply.", tradeRatioResource = SfResource.GOODS, tradeRatio = 1),

    // Scientists (5): virtual Speed / Combat bonuses bypassing module caps
    SCI_DRIVE_1(AlienCiv.SCIENTISTS, "Ion Drive Mk.I", "+1 permanent flight speed.", speedBonus = 1),
    SCI_DRIVE_2(AlienCiv.SCIENTISTS, "Flux Thruster", "+1 permanent flight speed.", speedBonus = 1),
    SCI_DRIVE_3(AlienCiv.SCIENTISTS, "Quantum Warp", "+1 permanent flight speed.", speedBonus = 1),
    SCI_WEAPON_1(AlienCiv.SCIENTISTS, "Plasma Lance", "+1 permanent combat strength.", combatBonus = 1),
    SCI_WEAPON_2(AlienCiv.SCIENTISTS, "Shield Matrix", "+1 permanent combat strength.", combatBonus = 1),

    // Diplomats (5): aid, protection on 7, tribute mitigation, prestige
    DIP_AID_1(AlienCiv.DIPLOMATS, "Council Charter", "+1 Reserve card on Supplies from Earth (if under 10 VP).", extraEarthSupply = 1),
    DIP_AID_2(AlienCiv.DIPLOMATS, "Relief Envoy", "+1 Reserve card on Supplies from Earth (if under 10 VP).", extraEarthSupply = 1),
    DIP_SHIELD(AlienCiv.DIPLOMATS, "Safe Passage", "+2 hand limit before discarding on a 7.", extraDiscardLimit = 2),
    DIP_TRIBUTE(AlienCiv.DIPLOMATS, "Diplomatic Immunity", "Reduce Encounter resource losses by 1.", tributeReduction = 1),
    DIP_PRESTIGE(AlienCiv.DIPLOMATS, "Honorary Envoy", "+1 loose Fame Medal piece immediately.", instantFamePieces = 1),
}

// ---------------------------------------------------------------------------
// Board & Entity data structures
// ---------------------------------------------------------------------------

/** One node (intersection) on the Starfarers galaxy graph. */
@Serializable
data class SfNode(
    val id: Int,
    /** Integer grid coordinate (for deterministic distance/layout). */
    val gx: Int,
    val gy: Int,
    /** Normalized 2D coordinate [0f..1f] for rendering. */
    val x: Float,
    val y: Float,
    val kind: NodeKind,
    val systemId: Int = -1,
    val outpostCiv: AlienCiv? = null,
    val label: String = "",
)

/** One planet belonging to a planetary system. */
@Serializable
data class SfPlanet(
    val id: Int,
    val systemId: Int,
    /** Primary adjacent building-site node ID (compat alias for first entry in [adjacentSiteNodeIds]). */
    val siteNodeId: Int,
    val resource: SfResource,
    /** Normalized 2D center coordinate [0f..1f] for rendering the planet disc. */
    val cx: Float,
    val cy: Float,
    /** True while the exploration disc has not yet been revealed. */
    val faceDown: Boolean,
    val tokenKind: PlanetTokenKind,
    /** Face-up number disc (2..12), or 0 when face-down/pirate/ice. */
    val number: Int = 0,
    /**
     * Hidden underlying trigger for face-down planets (cleared in [viewFor] while [faceDown] is true).
     */
    val hiddenTrigger: PlanetTokenKind = PlanetTokenKind.NUMBER,
    /** Hidden number (2..12) for face-down normal planets (0 in [viewFor] while [faceDown] is true). */
    val hiddenNumber: Int = 0,
    /** Requirement for Pirate Bases (Cannons) or Ice Planets (Freight Pods). */
    val challengeThreshold: Int = 0,
    /** Colony site node IDs sitting between this planet and its neighbors in the system. */
    val adjacentSiteNodeIds: List<Int> = emptyList(),
)

/** A cluster of planets sharing a system colony cap (2 in 3p, 3 in 4p). */
@Serializable
data class SfSystem(
    val id: Int,
    val kind: SystemKind,
    val name: String,
    /** Greek letter ("α", "β", "γ", "δ") for home systems. */
    val greek: String = "",
    val cx: Float,
    val cy: Float,
    val planetIds: List<Int>,
    /** Building-site nodes positioned between pairs of planets in this system. */
    val siteNodeIds: List<Int> = emptyList(),
)

/** One Alien Civilization outpost on the northern frontier. */
@Serializable
data class SfOutpost(
    val civ: AlienCiv,
    val dockNodeId: Int,
    val cx: Float,
    val cy: Float,
    val maxStations: Int = SF_MAX_STATIONS_PER_OUTPOST,
)

/** Static + dynamic board data. */
@Serializable
data class SfBoardState(
    val nodes: List<SfNode>,
    val edges: List<Pair<Int, Int>>,
    val systems: List<SfSystem>,
    val planets: List<SfPlanet>,
    val outposts: List<SfOutpost>,
    val pirateBasesRemaining: Int = 3,
    val icePlanetsRemaining: Int = 2,
) {
    /** Undirected adjacency list derived from [edges]. */
    fun neighborsOf(nodeId: Int): List<Int> {
        val result = ArrayList<Int>(4)
        for ((a, b) in edges) {
            if (a == nodeId) result.add(b)
            else if (b == nodeId) result.add(a)
        }
        return result
    }

    /** Returns the [SfNode] by ID. */
    fun node(id: Int): SfNode = nodes[id]

    /** Returns the adjacent site node IDs for [planet], falling back to `siteNodeId` for older saves. */
    fun sitesForPlanet(planet: SfPlanet): List<Int> =
        planet.adjacentSiteNodeIds.ifEmpty { listOf(planet.siteNodeId) }

    /** Returns every [SfPlanet] adjacent to colony site [nodeId]. */
    fun planetsAdjacentToSite(nodeId: Int): List<SfPlanet> =
        planets.filter { nodeId in sitesForPlanet(it) }

    /** Returns the first [SfPlanet] adjacent to a building-site node, or null. */
    fun planetAtSite(nodeId: Int): SfPlanet? = planetsAdjacentToSite(nodeId).firstOrNull()

    /** Returns the building-site nodes belonging to [systemId]. */
    fun sitesOfSystem(systemId: Int): Set<Int> {
        val sys = systems.firstOrNull { it.id == systemId } ?: return emptySet()
        return if (sys.siteNodeIds.isNotEmpty()) sys.siteNodeIds.toSet()
        else sys.planetIds.flatMap { sitesForPlanet(planets[it]) }.toSet()
    }

    /** Returns the [SfSystem] containing [nodeId], or null. */
    fun systemOfNode(nodeId: Int): SfSystem? {
        val sysId = nodes[nodeId].systemId
        return if (sysId >= 0) systems.firstOrNull { it.id == sysId } else null
    }

    /** Returns the [SfOutpost] for [civ]. */
    fun outpost(civ: AlienCiv): SfOutpost = outposts.first { it.civ == civ }

    /** Shortest lane distance (edge count) from [start] to every reachable node. */
    fun bfsDistances(start: Int): Map<Int, Int> {
        val dist = HashMap<Int, Int>(nodes.size)
        val queue = ArrayDeque<Int>()
        dist[start] = 0
        queue.add(start)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val d = dist[cur]!!
            for (nb in neighborsOf(cur)) {
                if (nb !in dist) {
                    dist[nb] = d + 1
                    queue.add(nb)
                }
            }
        }
        return dist
    }

    /** Shortest path from [start] to [goal] inclusive, or empty list if unreachable. */
    fun shortestPath(start: Int, goal: Int): List<Int> {
        if (start == goal) return listOf(start)
        val parent = HashMap<Int, Int>()
        val queue = ArrayDeque<Int>()
        parent[start] = start
        queue.add(start)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for (nb in neighborsOf(cur)) {
                if (nb !in parent) {
                    parent[nb] = cur
                    if (nb == goal) {
                        val path = ArrayList<Int>()
                        var p = goal
                        while (p != start) {
                            path.add(p)
                            p = parent[p]!!
                        }
                        path.add(start)
                        path.reverse()
                        return path
                    }
                    queue.add(nb)
                }
            }
        }
        return emptyList()
    }
}

/** An active transporter ship moving through space. */
@Serializable
data class SfShip(
    val id: Int,
    val owner: Int,
    val kind: ShipKind,
    val nodeId: Int,
    val mpLeft: Int = 0,
)

/** Serializable pair of dice. */
@Serializable
data class DiceRoll(val die1: Int, val die2: Int) {
    val sum: Int get() = die1 + die2
}

/** A pending domestic player-to-player trade offer. */
@Serializable
data class SfTradeOffer(
    val fromSeat: Int,
    val give: Map<SfResource, Int>,
    val want: Map<SfResource, Int>,
    /** Specific target seat, or null to broadcast to all other players. */
    val targetSeat: Int? = null,
)

/** Currently active Encounter Card awaiting player choice. */
@Serializable
data class ActiveEncounter(
    val cardId: Int,
    val title: String,
    val prompt: String,
    val category: EncounterCategory,
    val choices: List<String>,
)

// ---------------------------------------------------------------------------
// Player & Match State
// ---------------------------------------------------------------------------

/** One player's pieces, hand, upgrades, and honors. */
@Serializable
data class SfPlayerState(
    val seat: Int,
    /** Hand cards (cleared to empty map for other seats in [StarfarersRules.viewFor]). */
    val hand: Map<SfResource, Int> = emptyMap(),
    /** Always-public total resource cards held. */
    val handCount: Int = 0,
    /** Building-site node IDs holding a Colony (1 VP each). */
    val colonies: List<Int> = emptyList(),
    /** Building-site node IDs holding a Spaceport (2 VP each). */
    val spaceports: List<Int> = emptyList(),
    /** Trade Stations docked per Alien Civilization. */
    val stations: Map<AlienCiv, Int> = emptyMap(),
    val boosters: Int = 0,
    val cannons: Int = 0,
    val freightPods: Int = 0,
    /** Permanent 1 VP Fame Medals (cleared Pirate Bases & Ice Planets). */
    val fameMedals: Int = 0,
    /** Loose Fame Medal pieces from Encounters (2 pieces = 1 VP). */
    val famePieces: Int = 0,
    /** Permanent Friendship Cards earned from docking Trade Stations. */
    val friendshipCards: List<FriendshipCard> = emptyList(),
) {
    fun countOf(res: SfResource): Int = hand[res] ?: 0
    val totalHand: Int get() = hand.values.sum()
    val totalStations: Int get() = stations.values.sum()
    val speedBonusFromCards: Int get() = friendshipCards.sumOf { it.speedBonus }
    val combatBonusFromCards: Int get() = friendshipCards.sumOf { it.combatBonus }
    val effectiveCombat: Int get() = cannons + combatBonusFromCards
    val effectiveSpeedBonus: Int get() = boosters + speedBonusFromCards
    val extraEarthSupply: Int get() = friendshipCards.sumOf { it.extraEarthSupply }
    val extraDiscardLimit: Int get() = friendshipCards.sumOf { it.extraDiscardLimit }
    val tributeReduction: Int get() = friendshipCards.sumOf { it.tributeReduction }
    val freeSpaceports: Int get() = (SF_MAX_SPACEPORTS - spaceports.size).coerceAtLeast(0)
    val freeStations: Int get() = (SF_MAX_STATIONS - totalStations).coerceAtLeast(0)

    /** Supply bank trade ratio for [res] considering Merchant Friendship Cards. */
    fun bankTradeRatio(res: SfResource): Int {
        val defaultRatio = if (res == SfResource.GOODS) 2 else 3
        val bestCard = friendshipCards
            .filter { it.tradeRatioResource == res && it.tradeRatio > 0 }
            .minOfOrNull { it.tradeRatio }
        return if (bestCard != null) minOf(defaultRatio, bestCard) else defaultRatio
    }

    /** Bonus production amount from Green Folk Friendship Cards for [res]. */
    fun productionBonus(res: SfResource): Int =
        friendshipCards.count { it.prodBonus == res }
}

/** Complete authoritative (or redacted per-seat view) state for Starfarers of Katan. */
@Serializable
data class StarfarersState(
    val options: StarfarersOptions,
    val seed: Long,
    val phase: SfPhase,
    val turn: Int,
    val turnNumber: Int,
    val seatNames: List<String>,
    val players: List<SfPlayerState>,
    /** Home building-site node IDs occupied by the dummy 4th player in 3-player games. */
    val dummySites: Set<Int> = emptySet(),
    val board: SfBoardState,
    /** Open Supply tray counts per resource. */
    val supply: Map<SfResource, Int>,
    /** Hidden Reserve Pile ("?"); empty when redacted. */
    val reserveDeck: List<SfResource>,
    val reserveCount: Int,
    /** Hidden 5 reserve number discs for cleared Pirates/Ice Planets; empty when redacted. */
    val reserveDiscs: List<Int>,
    val reserveDiscCount: Int,
    /** Hidden Encounter deck order (card IDs 1..32); empty when redacted. */
    val encounterDeck: List<Int>,
    val encounterDiscard: List<Int>,
    val encounterDeckCount: Int,
    val activeEncounter: ActiveEncounter? = null,
    /** Available Friendship Cards at each outpost; order/contents redacted in [viewFor]. */
    val friendshipDecks: Map<AlienCiv, List<FriendshipCard>>,
    /** Public counts of remaining Friendship Cards at each outpost. */
    val friendshipDeckCounts: Map<AlienCiv, Int>,
    /** Current holder seat of each civilization's 2 VP Friendship Marker (or [NO_PLAYER]). */
    val friendshipMarkers: Map<AlienCiv, Int>,
    val ships: List<SfShip> = emptyList(),
    val nextShipId: Int = 1,
    val boxBoostersLeft: Int = SF_BOX_BOOSTERS,
    val boxCannonsLeft: Int = SF_BOX_CANNONS,
    val boxFreightPodsLeft: Int = SF_BOX_FREIGHT_PODS,
    val lastDice: DiceRoll? = null,
    val lastBalls: List<SfBall> = emptyList(),
    val lastBaseSpeed: Int = 0,
    val lastTotalSpeed: Int = 0,
    val pendingDiscards: Map<Int, Int> = emptyMap(),
    /** True while a 7-roll's Supplies from Earth draw is waiting for discards & steal to finish. */
    val pendingEarthSupply: Boolean = false,
    val tradeOffer: SfTradeOffer? = null,
    val tradeResponses: Map<Int, SfTradeResponse> = emptyMap(),
    val tradeCounters: Map<Int, SfTradeOffer> = emptyMap(),
    val lastEvent: String = "",
    val log: List<String> = emptyList(),
    val winner: Int? = null,
    val rngStep: Long = 0L,
    val redacted: Boolean = false,
) {
    /** Computes total Victory Points for [seat]. */
    fun victoryPoints(seat: Int): Int {
        val p = players[seat]
        val colonyVp = p.colonies.size
        val spaceportVp = p.spaceports.size * 2
        val markerVp = friendshipMarkers.values.count { it == seat } * SF_FRIENDSHIP_MARKER_VP
        val medalVp = p.fameMedals + (p.famePieces / SF_PIECES_PER_MEDAL)
        return colonyVp + spaceportVp + markerVp + medalVp
    }

    /** Total Trade Stations docked at [civ]'s outpost across all players. */
    fun totalStationsAt(civ: AlienCiv): Int =
        players.sumOf { it.stations[civ] ?: 0 }

    /** Count of colonies + spaceports (including dummy 4th player sites) in [systemId]. */
    fun coloniesInSystem(systemId: Int): Int {
        val sites = board.sitesOfSystem(systemId)
        if (sites.isEmpty()) return 0
        var count = dummySites.count { it in sites }
        for (p in players) {
            count += p.colonies.count { it in sites }
            count += p.spaceports.count { it in sites }
        }
        return count
    }

    /** Returns owning seat (or [DUMMY_PLAYER] / [NO_PLAYER]) of a building site. */
    fun siteOwner(nodeId: Int): Int {
        if (nodeId in dummySites) return DUMMY_PLAYER
        for (p in players) {
            if (nodeId in p.colonies || nodeId in p.spaceports) return p.seat
        }
        return NO_PLAYER
    }

    /** Active ships owned by [seat]. */
    fun shipsOf(seat: Int): List<SfShip> = ships.filter { it.owner == seat }

    /** Free colonies remaining for [seat] (accounting for colonies built + colony ships in space). */
    fun freeColonies(seat: Int): Int {
        val p = players[seat]
        val inSpace = ships.count { it.owner == seat && it.kind == ShipKind.COLONY }
        return (SF_MAX_COLONIES - p.colonies.size - p.spaceports.size - inSpace).coerceAtLeast(0)
    }

    /** Free trade stations remaining for [seat] (accounting for stations docked + trade ships in space). */
    fun freeStations(seat: Int): Int {
        val p = players[seat]
        val inSpace = ships.count { it.owner == seat && it.kind == ShipKind.TRADE }
        return (SF_MAX_STATIONS - p.totalStations - inSpace).coerceAtLeast(0)
    }

    /** Free reusable transporter hulls remaining for [seat]. */
    fun freeTransporters(seat: Int): Int =
        (SF_MAX_TRANSPORTERS - ships.count { it.owner == seat }).coerceAtLeast(0)

    /** True if a ship of any player currently occupies [nodeId]. */
    fun hasShipAt(nodeId: Int): Boolean = ships.any { it.nodeId == nodeId }

    /** True if [nodeId] is adjacent to a spaceport owned by [seat]. */
    fun isAdjacentToSpaceport(seat: Int, nodeId: Int): Boolean {
        val ports = players[seat].spaceports
        return board.neighborsOf(nodeId).any { it in ports }
    }

    /** True if an uncleared Pirate Base or Ice Planet is adjacent to [siteNodeId]. */
    fun isBlockedByHazard(siteNodeId: Int): Boolean =
        board.planetsAdjacentToSite(siteNodeId).any {
            it.tokenKind == PlanetTokenKind.PIRATE_BASE ||
                it.tokenKind == PlanetTokenKind.ICE_PLANET
        }

    /** True if [seat] can build a ship at [spawnNode]. */
    fun isValidSpawnNode(seat: Int, spawnNode: Int): Boolean {
        if (spawnNode !in board.nodes.indices) return false
        if (hasShipAt(spawnNode)) return false
        val ports = players[seat].spaceports
        if (isAdjacentToSpaceport(seat, spawnNode)) return true
        // Fallback if every adjacent intersection is occupied by another ship.
        if (spawnNode in ports && board.neighborsOf(spawnNode).all { hasShipAt(it) }) return true
        return false
    }

    /** Number of Supplies from Earth reserve cards [seat] draws this turn (4–7 -> 2, 8–9 -> 1, 10+ -> 0). */
    fun earthSupplyCount(seat: Int): Int {
        val vp = victoryPoints(seat)
        val base = when {
            vp <= 7 -> 2
            vp <= 9 -> 1
            else -> 0
        }
        return if (base > 0) base + players[seat].extraEarthSupply else 0
    }
}

// ---------------------------------------------------------------------------
// Moves
// ---------------------------------------------------------------------------

/** Every legal player intent in Starfarers of Katan. */
@Serializable
sealed interface SfMove {
    /** Roll 2d6 for production (or 7) and collect Supplies from Earth. */
    @Serializable
    data object RollProduction : SfMove

    /** Discard `cards` when a 7 is rolled and player exceeds discard limit. */
    @Serializable
    data class DiscardResources(val cards: Map<SfResource, Int>) : SfMove

    /** Steal 1 random card from [targetSeat] after rolling a 7. */
    @Serializable
    data class StealResource(val targetSeat: Int) : SfMove

    /** Trade at the Supply bank (3:1 standard, 2:1 Goods, or better via Merchants). */
    @Serializable
    data class BankTrade(val give: SfResource, val receive: SfResource) : SfMove

    /** Propose a domestic player-to-player resource trade. */
    @Serializable
    data class OfferTrade(
        val give: Map<SfResource, Int>,
        val want: Map<SfResource, Int>,
        val targetSeat: Int? = null,
    ) : SfMove

    /** Accept the pending domestic trade offer. */
    @Serializable
    data object AcceptTrade : SfMove

    /** Decline the pending domestic trade offer. */
    @Serializable
    data object DeclineTrade : SfMove

    /** Submit a counter-offer to the active player's domestic trade offer. */
    @Serializable
    data class CounterTrade(
        val give: Map<SfResource, Int>,
        val want: Map<SfResource, Int>,
    ) : SfMove

    /** Active player accepts a counter-offer from [fromSeat]. */
    @Serializable
    data class AcceptCounter(val fromSeat: Int) : SfMove

    /** Active player cancels the pending trade offer or counter phase. */
    @Serializable
    data object CancelTrade : SfMove

    /** Build a Colony Ship (1O+1F+1C+1Fd) adjacent to a friendly Spaceport. */
    @Serializable
    data class BuildColonyShip(val spawnNode: Int) : SfMove

    /** Build a Trade Ship (1O+1F+2G) adjacent to a friendly Spaceport. */
    @Serializable
    data class BuildTradeShip(val spawnNode: Int) : SfMove

    /** Upgrade an existing Colony at [colonyNode] into a Spaceport (3C+2Fd). */
    @Serializable
    data class BuildSpaceport(val colonyNode: Int) : SfMove

    /** Attach a Mothership upgrade (Booster 2F, Cannon 2C, or Freight Pod 2O). */
    @Serializable
    data class BuildUpgrade(val kind: UpgradeKind) : SfMove

    /** End Trade & Build and shake the Mothership (draws 2 of 5 balls). */
    @Serializable
    data object StartFlight : SfMove

    /** Pick an option index on the active Encounter Card. */
    @Serializable
    data class EncounterChoice(val choiceIndex: Int) : SfMove

    /** Move [shipId] along space lanes to [toNode] within remaining movement points. */
    @Serializable
    data class MoveShip(val shipId: Int, val toNode: Int) : SfMove

    /** Clear a revealed Pirate Base or Ice Planet adjacent to (or at) [shipId]. */
    @Serializable
    data class ResolveHazard(val shipId: Int, val planetId: Int) : SfMove

    /** Land Colony Ship [shipId] at [siteNode] to found a Colony (+1 VP). */
    @Serializable
    data class LandColonyShip(val shipId: Int, val siteNode: Int) : SfMove

    /** Dock Trade Ship [shipId] at [outpostCiv]'s outpost to place a Trade Station. */
    @Serializable
    data class LandTradeShip(val shipId: Int, val outpostCiv: AlienCiv) : SfMove

    /** End the Flight Phase and pass the turn to the next player. */
    @Serializable
    data object EndTurn : SfMove
}
