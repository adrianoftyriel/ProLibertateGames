package org.prolibertate.games.game.catan

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** Sentinel stored in [CatanState.roads] for an unclaimed road position. */
const val NO_PLAYER = -1

/** Road segments required to hold Longest Road. */
const val LONGEST_ROAD_MIN = 5

/** Knights required to take Largest Army. */
const val LARGEST_ARMY_MIN = 3

/** Pieces each player has: a player who has laid them all cannot build another. */
const val MAX_ROADS = 15
const val MAX_SETTLEMENTS = 5
const val MAX_CITIES = 4

/** Resource cards of each type the bank starts with. */
const val BANK_PER_RESOURCE = 19

/**
 * The five resources the island produces.
 *
 * Catan names two of them after the terrain rather than the commodity
 * (wood becomes lumber, sheep become wool); those names travel with the
 * trademark, so the engine speaks in resources only.
 */
@Serializable
enum class Resource { LUMBER, BRICK, WOOL, GRAIN, ORE }

/** One terrain type per hex; the desert produces nothing. */
@Serializable
enum class Terrain(val produces: Resource?) {
    FOREST(Resource.LUMBER),
    PASTURE(Resource.WOOL),
    FIELDS(Resource.GRAIN),
    HILLS(Resource.BRICK),
    MOUNTAINS(Resource.ORE),
    DESERT(null),

    /** Seafarers: open water. Ships sail on it; nothing is built on it and nothing produces. */
    SEA(null),

    /** Seafarers: a gold field. A settlement beside it takes any resource its owner likes when its number rolls. */
    GOLD(null),

    /**
     * Seafarers: land not yet found. It becomes a resource or gold when a road or ship first reaches it
     * (`SeaState.fogDeck`). Until then nothing is built on it, nothing produces, and the robber keeps off.
     */
    FOG(null),

    /** Seafarers, Cloth for Catan: a village. It pays cloth, not cards, to the settlements around it when its number rolls. */
    VILLAGE(null),

    /**
     * Seafarers, Pirate Islands: a pirate fortress. It stands until ships raid it (`SeaState.fortress`), and
     * nobody settles its island meanwhile. Once taken it becomes desert.
     */
    FORTRESS(null),

    /** Traders & Barbarians, Fishermen of Katan: the central lake. Produces fish tokens on 2, 3, 11, 12. */
    LAKE(null),

    /** Traders & Barbarians, Rivers of Catan: river estuary at the coast. Produces nothing and holds no number. */
    SWAMP(null),

    /** Traders & Barbarians, The Caravans: central oasis where the three camel caravans begin. */
    OASIS(null),

    /** Traders & Barbarians: the Council's castle (Barbarian Attack & flagship Traders & Barbarians). */
    CASTLE(null),

    /** Traders & Barbarians (flagship): the glassworks trade hex. */
    GLASSWORKS(null),

    /** Traders & Barbarians (flagship): the marble quarry trade hex. */
    QUARRY(null),
}

/** Base-island scenarios: the board and goals of a game without Seafarers. Seafarers games choose a [SeaScenario] instead. */
@Serializable
enum class BaseScenario(val title: String, val blurb: String) {
    RANDOM_MAP("Random map", "The usual island, its tiles and numbers shuffled for every game."),
    FIRST_ISLAND(
        "First Island",
        "The same fixed island every game, so the set-up is not a surprise: good for a first game or a rematch.",
    ),
    HARBORMASTER(
        "The Harbormaster",
        "Harbours matter. A settlement on a harbour counts a point and a city two; the first to three has the " +
            "Harbormaster title, worth 2 victory points, and whoever gets more takes it.",
    ),
}

/** Axial coordinate of one hex on the board. See [CatanBoard]. */
@Serializable
data class HexCoord(val q: Int, val r: Int)

@Serializable
enum class BuildingType { SETTLEMENT, CITY }

/** What stands on one vertex: a settlement or city owned by one seat. */
@Serializable
data class CatanBuilding(val type: BuildingType, val owner: Int)

/**
 * One harbour. A port sits on a coastal edge: a player who owns a
 * settlement or city on *either* endpoint vertex of [edge] may trade at
 * [ratio] (2 or 3) instead of the bank's 4:1. A resource port trades at 2:1
 * for its own resource only; [resource] is null for a generic 3:1 harbour.
 */
@Serializable
data class Port(val edge: Int, val resource: Resource?, val ratio: Int)

@Serializable
enum class DevCardType { KNIGHT, ROAD_BUILDING, MONOPOLY, YEAR_OF_PLENTY, VICTORY_POINT }

/**
 * One development card. [id] is stable for the life of the game (the deck
 * is built once from the seed), so moves can name a card by id even after
 * it moves from the deck into a hand. [boughtTurn] records when it was
 * drawn: a card cannot be played on the turn it was bought.
 */
@Serializable
data class DevCard(val id: Int, val type: DevCardType, val boughtTurn: Int = 0)

/**
 * A counter-proposal to a [TradeOffer]: seat [by] would [give] these cards to
 * the offerer if the offerer would hand over [get].
 */
@Serializable
data class TradeCounter(val by: Int, val give: List<Resource>, val get: List<Resource>)

/**
 * A domestic trade offer on the table. [by] is the offering seat. [to] is the
 * one seat it is addressed to, or null for an open offer to the whole table.
 * Seats are asked one at a time, in seat order after the offerer; [asking] is
 * the seat that may answer now. Each may accept (the trade happens at once),
 * decline, or counter; counters are kept in [counters] and, if nobody accepts,
 * the offerer chooses among them in [CatanPhase.TRADE_COUNTERS].
 */
@Serializable
data class TradeOffer(
    val by: Int,
    val to: Int?,
    val give: List<Resource>,
    val get: List<Resource>,
    val asking: Int = to ?: -1,
    val counters: List<TradeCounter> = emptyList(),
)

/**
 * Where the game stands. The phases that involve more than the player
 * whose turn it is carry their own bookkeeping: [discardSeat] during
 * [CatanPhase.DISCARDING], [pendingTrade] during [CatanPhase.TRADE_PENDING] and [CatanPhase.TRADE_COUNTERS].
 */
@Serializable
enum class CatanPhase {
    /** Snake order forward: settlement + road each, seats 0..n-1. */
    SETUP_FIRST,

    /** Snake order back: settlement + road each, seats n-1..0, plus income. */
    SETUP_SECOND,

    /** The player whose turn it is must roll the dice. */
    AWAIT_ROLL,

    /** Seafarers: the first seat in [SeaState.gold] is choosing the resources its gold fields paid. */
    GOLD,

    /** Players holding more than 7 resource cards discard half. */
    DISCARDING,

    /** The roller must move the robber and steal. */
    ROBBER,

    /** Build, trade, buy and play development cards, or end the turn. */
    PLAYING,

    /** A played Road Building card: up to two roads remain to be placed. */
    FREE_ROADS,

    /** The [TradeOffer.asking] seat must accept, decline or counter. */
    TRADE_PENDING,

    /** Nobody accepted but some seats countered: the offerer picks one or none. */
    TRADE_COUNTERS,

    GAME_OVER,

    /**
     * Cities & Knights only: the first seat in [CkState.chores] has something
     * to decide (a discard, a city to give up, a card to draw…) and the game
     * waits on it. Play resumes where [CkState.back] says.
     */
    CHORE,

    /** Traders & Barbarians, The Caravans: seats bid wool/grain to steer the next camel. */
    TB_CARAVAN_BID,

    /** Traders & Barbarians, The Caravans: the auction winner places the next camel on an open path. */
    TB_CARAVAN_PLACE,

    /** Traders & Barbarians, Katan for Two: active player places a free neutral road or settlement+road. */
    TB_NEUTRAL_PLACE,

    /** Traders & Barbarians, Katan for Two: active player returns cards after drawing for Forced Trade. */
    TB_FORCED_TRADE,

    /** Traders & Barbarians (flagship): active player moves their baggage train wagon after trading/building. */
    TB_WAGON_MOVE,

    /** Traders & Barbarians, Barbarian Attack: active player moves knights and resolves coastal battles. */
    TB_KNIGHT_MOVE,

    /** Traders & Barbarians, Event Cards: a seat must make a choice required by the drawn event card. */
    TB_EVENT_CHOICE,
}

/** An expansion a table can switch on. The base game is what is left with none selected. */
@Serializable
enum class CatanExpansion {
    /** Cities & Knights: commodities, knights, barbarians, city improvements. */
    CITIES_AND_KNIGHTS,

    /** Seafarers: ships, a pirate, gold fields and islands to settle (see `docs/RULES-catan-seafarers.md`). */
    SEAFARERS,

    /** Traders & Barbarians: 4 variants and 5 scenarios (see `docs/RULES-catan-tb.md`). */
    TRADERS_AND_BARBARIANS,
}

/**
 * What a table plays: the expansions switched on, and the Seafarers / T&B scenario when enabled.
 *
 * Saves written before expansions became toggles carry `"ruleSet"` instead of `"expansions"`;
 * [CatanOptionsSerializer] reads either.
 */
@Serializable(with = CatanOptionsSerializer::class)
data class CatanOptions(
    val playerCount: Int = 3,
    val pointsToWin: Int = 10,
    val expansions: Set<CatanExpansion> = emptySet(),
    val scenario: SeaScenario = SeaScenario.NEW_SHORES,
    val baseScenario: BaseScenario = BaseScenario.RANDOM_MAP,
    val tbScenario: TbScenario = TbScenario.FISHERMEN,
    val tbVariants: Set<TbVariant> = emptySet(),
    val tutorial: Boolean = false,
) {
    init {
        val twoP = CatanExpansion.TRADERS_AND_BARBARIANS in expansions && TbVariant.TWO_PLAYER in tbVariants
        if (twoP) {
            require(playerCount == 2) { "Katan for Two seats 2 players" }
        } else {
            require(playerCount in 3..4) { "The island seats three or four players" }
        }
        require(pointsToWin >= 2) { "pointsToWin must be at least 2" }
    }

    val seafarers: Boolean get() = CatanExpansion.SEAFARERS in expansions
    val citiesAndKnights: Boolean get() = CatanExpansion.CITIES_AND_KNIGHTS in expansions
    val tradersAndBarbarians: Boolean get() = CatanExpansion.TRADERS_AND_BARBARIANS in expansions
    val twoPlayer: Boolean get() = tradersAndBarbarians && TbVariant.TWO_PLAYER in tbVariants
}

/** The wire shape of [CatanOptions]. */
@Serializable
private class CatanOptionsWire(
    val playerCount: Int = 3,
    val pointsToWin: Int = 10,
    val expansions: Set<CatanExpansion> = emptySet(),
    val scenario: SeaScenario = SeaScenario.NEW_SHORES,
    val baseScenario: BaseScenario = BaseScenario.RANDOM_MAP,
    val tbScenario: TbScenario = TbScenario.FISHERMEN,
    val tbVariants: Set<TbVariant> = emptySet(),
    val tutorial: Boolean = false,
)

/** Reads the legacy single `ruleSet` field as an expansion set. */
object CatanOptionsSerializer : KSerializer<CatanOptions> {
    override val descriptor: SerialDescriptor = CatanOptionsWire.serializer().descriptor

    override fun serialize(encoder: Encoder, value: CatanOptions) = encoder.encodeSerializableValue(
        CatanOptionsWire.serializer(),
        CatanOptionsWire(
            value.playerCount,
            value.pointsToWin,
            value.expansions,
            value.scenario,
            value.baseScenario,
            value.tbScenario,
            value.tbVariants,
            value.tutorial,
        ),
    )

    override fun deserialize(decoder: Decoder): CatanOptions {
        val input = decoder as JsonDecoder
        var obj = input.decodeJsonElement().jsonObject
        val legacy = (obj["ruleSet"] as? JsonPrimitive)?.content
        if (legacy != null) {
            val expansions = if (legacy == "BASE") emptyList() else listOf(JsonPrimitive(legacy))
            obj = JsonObject(obj - "ruleSet" + ("expansions" to JsonArray(expansions)))
        }
        val wire = input.json.decodeFromJsonElement(CatanOptionsWire.serializer(), obj)
        return CatanOptions(
            wire.playerCount,
            wire.pointsToWin,
            wire.expansions,
            wire.scenario,
            wire.baseScenario,
            wire.tbScenario,
            wire.tbVariants,
            wire.tutorial,
        )
    }
}

/**
 * The whole game as one immutable value.
 *
 * Public information (terrain, numbers, ports, buildings, roads, resource
 * counts, dev-card counts, knights played) is stored directly. Hidden
 * information — the deck's order and every hand's development cards — is
 * here in full because the host owns the truth; [CatanRules.viewFor] is
 * what keeps it off the wire.
 */
@Serializable
data class CatanState(
    val options: CatanOptions,
    val seed: Long,
    val phase: CatanPhase,
    /**
     * The seat whose turn it is — not always the seat expected to move:
     * during [CatanPhase.DISCARDING] and [CatanPhase.TRADE_PENDING] another
     * seat acts on the turn owner's behalf.
     */
    val turn: Int,
    /** How many setup placements are done, 0 until 2 * playerCount. */
    val setupIndex: Int,
    /** The seat that places first and takes the first turn; drawn from the table seed. */
    val firstSeat: Int = 0,
    /** Monotonic turn counter, 0 during setup, 1 from the first real turn. */
    val turnNumber: Int,
    /** Terrain per hex, indexed like [CatanBoard.HEXES]. */
    val terrains: List<Terrain>,
    /** Number token per hex, 0 where there is none (the desert). */
    val numbers: List<Int>,
    /** Hex the robber currently occupies. */
    val robber: Int,
    val ports: List<Port>,
    /** What stands on each vertex, or null. */
    val buildings: List<CatanBuilding?>,
    /** Owning seat per edge, or [NO_PLAYER]. */
    val roads: List<Int>,
    /** Resource cards per seat. Card counts are public in Catan. */
    val resources: List<Map<Resource, Int>>,
    /** The bank's development cards, top first. Order is hidden. */
    val devDeck: List<DevCard>,
    /** Development cards per seat. Hidden from everyone but the holder. */
    val devHands: List<List<DevCard>>,
    /** Public mirror of the dev-hand sizes, for views and scoreboards. */
    val devHandCounts: List<Int>,
    /** Knights played (not merely held) per seat. */
    val knightsPlayed: List<Int>,
    /** Whether the turn owner has already played a development card. */
    val devCardPlayedThisTurn: Boolean,
    val pendingTrade: TradeOffer?,
    /** Roads still owed on a played Road Building card. */
    val pendingFreeRoads: Int,
    /** Seat due to discard during [CatanPhase.DISCARDING]. */
    val discardSeat: Int?,
    val longestRoadOwner: Int?,
    val largestArmyOwner: Int?,
    /** The dice as last rolled, for the table display. */
    val lastDice: List<Int>,
    /**
     * How many dice rolls and steals have happened so far. Random events are
     * derived from the seed and this counter, so the same game replays
     * identically without storing a random generator in the state.
     */
    val rngStep: Int,
    val winner: Int?,
    val log: List<String>,
    /** Everything Cities & Knights adds; null in the base game. */
    val ck: CkState? = null,
    /** The Harbormaster scenario: the seat holding the title, or null. */
    val harbormaster: Int? = null,
    /** Everything Seafarers adds (ships, the pirate, islands); null in the other rule sets. */
    val sea: SeaState? = null,
    /** Everything Traders & Barbarians adds (scenarios and variants); null when not enabled. */
    val tb: TbState? = null,
) {
    val playerCount: Int get() = options.playerCount

    /** The geometry this game is played on: the standard island, or a Seafarers map. */
    val topo: Topology get() = sea?.let { SeaBoards.topology(it.scenario) } ?: CatanBoard.base

    /** Whether this table plays Seafarers. */
    val isSea: Boolean get() = sea != null

    /** Whether this table plays Cities & Knights. */
    val isCk: Boolean get() = ck != null

    /** Whether this table plays Traders & Barbarians. */
    val isTb: Boolean get() = tb != null

    /** Total resource cards held by [seat]. */
    fun resourceCount(seat: Int): Int = resources[seat].values.sum()

    /** [seat]'s resource cards as a flat list, one entry per card. */
    fun handOf(seat: Int): List<Resource> =
        Resource.entries.flatMap { res -> List(resources[seat][res] ?: 0) { res } }

    /** Whether [seat] holds every card in [cards], counting duplicates. */
    fun holdsAll(seat: Int, cards: List<Resource>): Boolean {
        val need = cards.groupingBy { it }.eachCount()
        return need.all { (res, n) -> (resources[seat][res] ?: 0) >= n }
    }
}

@Serializable
sealed interface CatanMove

/** Setup placement: a settlement on [vertex] plus a road on [edge]. */
@Serializable
@SerialName("setup")
data class SetupPlace(val vertex: Int, val edge: Int) : CatanMove

/**
 * Roll the dice.
 *
 * With [forced] null the roll is derived from the game seed, which is what
 * the AI, the UI and the network always send. [forced] exists so tests and
 * offline reviews can stage a specific number; it is not part of the
 * enumerated move list, so the network driver's "is this move in the legal
 * list" check rejects any forced roll a client tries to sneak through —
 * only code holding the state directly (the host's own tests) can use it.
 */
@Serializable
@SerialName("roll")
data class RollDice(
    val forced: List<Int>? = null,
    /** Test-only, like [forced]: the event die of a Cities & Knights roll. */
    val event: EventFace? = null,
) : CatanMove

/** Discard exactly these cards. */
@Serializable
@SerialName("discard")
data class Discard(val cards: List<Resource>) : CatanMove

/** Move the robber to [hex] and steal from [victim], if anyone can be robbed. */
@Serializable
@SerialName("robber")
data class MoveRobber(val hex: HexCoord, val victim: Int? = null) : CatanMove

/** Build a road on [edge] — paid normally, or free during FREE_ROADS. */
@Serializable
@SerialName("road")
data class BuildRoad(val edge: Int) : CatanMove

@Serializable
@SerialName("settlement")
data class BuildSettlement(val vertex: Int) : CatanMove

@Serializable
@SerialName("city")
data class BuildCity(val vertex: Int) : CatanMove

@Serializable
@SerialName("buyCard")
data object BuyDevCard : CatanMove

/**
 * Play a knight. The card is named by [card] id; the robber move follows as
 * its own move once the phase has advanced.
 */
@Serializable
@SerialName("knight")
data class PlayKnight(val card: Int) : CatanMove

@Serializable
@SerialName("roadBuilding")
data class PlayRoadBuilding(val card: Int) : CatanMove

@Serializable
@SerialName("monopoly")
data class PlayMonopoly(val card: Int, val resource: Resource) : CatanMove

/** Take [take] (up to two cards) from the bank. */
@Serializable
@SerialName("plenty")
data class PlayYearOfPlenty(val card: Int, val take: List<Resource>) : CatanMove

/**
 * Offer a domestic trade to [to] (null: everyone, asked in turn): [give] of
 * ours for [get] of theirs.
 *
 * Like a forced dice roll this is a free-form intent rather than an
 * enumerated move — the space of two card multisets is combinatorial — so
 * it is validated structurally by [CatanRules.isLegalMove] instead of
 * appearing in [CatanRules.legalMoves].
 */
@Serializable
@SerialName("offer")
data class OfferTrade(val to: Int?, val give: List<Resource>, val get: List<Resource>) : CatanMove

@Serializable
@SerialName("accept")
data object AcceptTrade : CatanMove

@Serializable
@SerialName("decline")
data object DeclineTrade : CatanMove

/**
 * Answer the offer on the table with different terms: we would [give] these
 * cards if the offerer handed over [get]. Free-form like [OfferTrade], so
 * validated by [CatanRules.isLegalMove] rather than listed.
 */
@Serializable
@SerialName("counter")
data class CounterTrade(val give: List<Resource>, val get: List<Resource>) : CatanMove

/** The offerer takes the counter-proposal made by [seat]. */
@Serializable
@SerialName("acceptCounter")
data class AcceptCounter(val seat: Int) : CatanMove

/** The offerer takes none of the counter-proposals. */
@Serializable
@SerialName("dismissCounters")
data object DismissCounters : CatanMove

/** Bank trade: [give] at the best ratio this seat can trade at for [get]. */
@Serializable
@SerialName("bank")
data class MaritimeTrade(val give: Resource, val get: Resource) : CatanMove

@Serializable
@SerialName("endTurn")
data object EndTurn : CatanMove

/** Forfeit any remaining free roads from a played Road Building card. */
@Serializable
@SerialName("endFreeRoads")
data object EndFreeRoads : CatanMove

/**
 * Seafarers state: the ships, the pirate and the islands, alongside the base game's
 * roads, robber and buildings (which keep working exactly as before).
 */
@Serializable
data class SeaState(
    val scenario: SeaScenario,
    /** Owning seat per edge, or [NO_PLAYER]: a ship on that edge. Roads stay in [CatanState.roads]. */
    val ships: List<Int>,
    /** The hex the pirate occupies: always a sea hex. */
    val pirate: Int,
    /** Ships built this turn (they may not sail until the next) and whether a ship has sailed this turn. */
    val builtThisTurn: List<Int> = emptyList(),
    val shipMoved: Boolean = false,
    /** Who holds the "new island" bonus for each island, or [NO_PLAYER]. The home island's is never awarded. */
    val islandBonus: List<Int>,
    /** The island that counts as home: the largest, and the pirate-free start of the original map. */
    val home: Int,
    /** The islands the starting settlements may go on. Empty in a save from before there were several: just [home]. */
    val starts: List<Int> = emptyList(),
    /** Gold owed after a roll, front first: each seat chooses [GoldOwed.count] cards. */
    val gold: List<GoldOwed> = emptyList(),
    /**
     * The tiles still face down, next to be found first. Hidden from every view but the host's, like the
     * development deck.
     */
    val fogDeck: List<FogTile> = emptyList(),
    /** Where the game goes when the gold queue empties: [CatanPhase.PLAYING] unless a find interrupted something else. */
    val afterGold: CatanPhase? = null,
    /** Cloth tokens each seat holds (Cloth for Catan); empty when the scenario has none. Two make a victory point. */
    val cloth: List<Int> = emptyList(),
    /** Cloth still on each hex's village, by hex (Cloth for Catan); empty when the scenario has none. */
    val villageCloth: List<Int> = emptyList(),
    /** The tribe chip waiting on each hex (Forgotten Tribe), by hex; empty when the scenario has none. */
    val chips: List<TribeChip> = emptyList(),
    /** Seats that took a harbour chip and so trade 3:1 anywhere. */
    val harbourSeats: List<Int> = emptyList(),
    /** Victory points each seat holds from tribe chips; empty until one is taken. */
    val chipPoints: List<Int> = emptyList(),
    /** Strength still left in each hex's pirate fortress, by hex (Pirate Islands); empty when the map has none. */
    val fortress: List<Int> = emptyList(),
    /** Victory points each seat holds for taking fortresses; empty until one falls. */
    val raidPoints: List<Int> = emptyList(),
    /** Wonder stages each seat has built (Wonders of Catan), by seat; empty when the scenario has none. */
    val wonders: List<Int> = emptyList(),
    /** The chest under each hex of fog, by hex (Treasure Islands, Oases); found when the hex is. Hidden from other views. */
    val treasures: List<Treasure> = emptyList(),
    /** Units dug so far into each canal tile, by hex (Great Canal); empty when the map has none. */
    val canalUnits: List<Int> = emptyList(),
    /** The number token waiting under each canal tile, by hex; it shows when the tile is finished. */
    val canalNumbers: List<Int> = emptyList(),
    /** Canal units each seat has dug; every two are a victory point. */
    val canalDug: List<Int> = emptyList(),
)

/** What a treasure chest holds (Treasure Islands). */
@Serializable
enum class Treasure {
    NONE,

    /** One brick, one wool and one grain. */
    BRICK_WOOL_GRAIN,

    /** One resource of the finder's choice. */
    CHOICE,

    /** A development card (a resource of choice in Cities & Knights, which has none). */
    DEV_CARD,

    /** Two roads' worth of cards: two lumber and two brick. */
    ROADS,
}

/** What the first settler beside a tribe hex takes (Forgotten Tribe). */
@Serializable
enum class TribeChip {
    NONE,

    /** One victory point. */
    POINT,

    /** A 3:1 harbour, good wherever the seat trades. */
    HARBOUR,

    /** Two resources of the seat's choice. */
    GOLD,
}

/** One tile of the fog: what the hex turns out to be and the number token that comes with it. */
@Serializable
data class FogTile(val terrain: Terrain, val number: Int)

/** Whether [island] is one the game starts on, and so never earns the new-island bonus. */
fun SeaState.isStart(island: Int): Boolean = island == home || island in starts

@Serializable
data class GoldOwed(val seat: Int, val count: Int)

/** Build a ship on [edge]: 1 lumber and 1 wool, on a sea edge joined to your fleet or a harbour town. */
@Serializable
@SerialName("ship")
data class BuildShip(val edge: Int) : CatanMove

/** Sail the ship on [from] to [to]: once a turn, never the turn it was built, only from the open end of a route. */
@Serializable
@SerialName("moveShip")
data class MoveShip(val from: Int, val to: Int) : CatanMove

/** Move the pirate to the sea hex [hex] and rob [victim], a seat with a ship beside it, if there is one. */
@Serializable
@SerialName("pirate")
data class MovePirate(val hex: HexCoord, val victim: Int? = null) : CatanMove

/** Choose the [cards] a gold field paid. */
@Serializable
@SerialName("gold")
data class PickGold(val cards: List<Resource>) : CatanMove

/** Raid the pirate fortress on [hex] from a ship beside it: 1 ore, 1 wool and 1 grain take one point of its strength. */
@Serializable
@SerialName("raid")
data class RaidFortress(val hex: HexCoord) : CatanMove

/** Build the next stage of your wonder, which needs a city of yours; the stage's cost is in `SeaRules.WONDER_STAGES`. */
@Serializable
@SerialName("wonder")
data object BuildWonder : CatanMove

/** Dig one unit of the canal tile on [hex]: 1 brick and 1 ore, from a seat with a settlement or city beside it. */
@Serializable
@SerialName("dig")
data class DigCanal(val hex: HexCoord) : CatanMove
