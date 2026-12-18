package org.prolibertate.games.game.catan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Data models and moves for Traders & Barbarians: all four variants
 * (Friendly Robber, Event Cards, Harbormaster, Katan for Two) and all five
 * scenarios (Fishermen, Rivers, Caravans, Barbarian Attack, Traders & Barbarians).
 *
 * State lives behind [CatanState.tb], which is null when the expansion is off.
 * See `docs/RULES-catan-tb.md`.
 */

/** Scenarios included in Traders & Barbarians. [NONE] plays variants only on the base island. */
@Serializable
enum class TbScenario(val title: String, val blurb: String, val defaultPoints: Int) {
    NONE(
        "Variants only",
        "Standard island with whichever Traders & Barbarians variants you switch on.",
        10,
    ),
    FISHERMEN(
        "The Fishermen of Katan",
        "A central lake and six coastal shoals yield fish tokens to spend on special actions. Beware the Old Boot!",
        10,
    ),
    RIVERS(
        "The Rivers of Katan",
        "Two rivers cross the island. Build bridges and riverside settlements for gold, and avoid being the Poor Settler.",
        10,
    ),
    CARAVANS(
        "The Caravans",
        "Camel caravans wind out from the central oasis. Bid wool and grain to steer them; camels double road lengths and boost nearby towns.",
        12,
    ),
    BARBARIAN_ATTACK(
        "Barbarian Attack",
        "Barbarians invade the coasts whenever anyone settles or raises a city. Recruit knights at the castle to liberate hexes and take prisoners.",
        12,
    ),
    TRADERS_AND_BARBARIANS(
        "Traders & Barbarians",
        "Drive and upgrade your baggage train between the Castle, Quarry, and Glassworks while clearing barbarians from the roads.",
        13,
    ),
}

/** Modular rule variants from Traders & Barbarians. */
@Serializable
enum class TbVariant(val title: String, val blurb: String) {
    FRIENDLY_ROBBER(
        "Friendly Robber",
        "The robber cannot be placed on a hex bordering a player with 2 or fewer victory points (unless no other hex is legal).",
    ),
    EVENT_CARDS(
        "Event Cards",
        "Replaces dice rolls with a 36-card probability deck that triggers island events before production.",
    ),
    HARBORMASTER(
        "The Harbormaster",
        "First player to 3 harbour points (1 per settlement, 2 per city on ports) takes the 2 VP Harbormaster title.",
    ),
    TWO_PLAYER(
        "Katan for Two",
        "Play with 2 players, neutral towns, double production rolls, and trade tokens for forced trades or moving the robber.",
    ),
}

// ---------------------------------------------------------------------------
// Event Cards
// ---------------------------------------------------------------------------

@Serializable
enum class EventCardType(val title: String, val summary: String) {
    NONE("Quiet Turn", "Standard production with no special event."),
    CALM_SEA("Calm Sea", "The player(s) with the most harbour points take 1 resource of choice from the bank."),
    ROBBER_FLEES("Robber Flees!", "The robber returns to the desert without stealing."),
    TRADE_ADVANTAGE("Trade Advantage", "The holder of Longest Road takes 1 resource of choice from the bank."),
    GOOD_NEIGHBORS("Good Neighbors", "Every player with cards gives 1 resource of choice to the next player."),
    EPIDEMIC("Epidemic", "Cities produce only 1 resource instead of 2 on this roll."),
    EARTHQUAKE("Earthquake", "Every player loses 1 open-end road (or pays 1 lumber + 1 brick if none can be removed)."),
    PLENTIFUL_YEAR("Plentiful Year", "Every player takes 1 resource of choice from the bank."),
    TOURNAMENT("Tournament", "The player(s) with the most played knights take 1 resource of choice from the bank."),
    NEIGHBORLY_ASSISTANCE("Neighborly Assistance", "The player(s) with the fewest victory points take 1 resource from a leader."),
    CONFLICT("Conflict", "The player with the most played knights steals 1 random card from another player."),
}

@Serializable
data class EventCard(
    val id: Int,
    val number: Int,
    val type: EventCardType,
    val isNewYear: Boolean = false,
)

/** A pending player choice triggered by an Event Card before production resolves. */
@Serializable
data class PendingEventChoice(
    val card: EventCard,
    val type: EventCardType,
    /** Ordered list of seats that must still submit a [ResolveEventChoice]. */
    val seatsPending: List<Int>,
    /** Whether the choice requires naming a target seat (e.g. Conflict) instead of/with a resource. */
    val needsTargetSeat: Boolean = false,
    val needsResource: Boolean = true,
)

// ---------------------------------------------------------------------------
// Fishermen of Katan
// ---------------------------------------------------------------------------

@Serializable
data class FishToken(
    val id: Int,
    val value: Int,
    val isBoot: Boolean = false,
)

/** A coastal fishing ground covering two adjacent coastal edges and producing on [number]. */
@Serializable
data class FishingGround(
    val edges: List<Int>,
    val number: Int,
)

@Serializable
enum class FishAction(val cost: Int, val title: String) {
    MOVE_ROBBER(2, "Move robber off island (2 fish)"),
    STEAL_CARD(3, "Steal random card (3 fish)"),
    TAKE_RESOURCE(4, "Take any resource (4 fish)"),
    FREE_ROAD(5, "Build 1 free road (5 fish)"),
    BUY_DEV_CARD(7, "Draw 1 development card (7 fish)"),
}

// ---------------------------------------------------------------------------
// Barbarian Attack
// ---------------------------------------------------------------------------

@Serializable
data class TbKnight(
    val id: Int,
    val owner: Int,
    val edge: Int,
    val movedThisTurn: Boolean = false,
    val builtThisTurn: Boolean = false,
)

@Serializable
enum class TbDevCardType(val title: String) {
    KNIGHTHOOD("Knighthood"),
    SWIFT_KNIGHT("Swift Knight"),
    TREASON("Treason"),
    VICTORY_POINT("Victory Point"),
}

@Serializable
data class TbDevCard(
    val id: Int,
    val type: TbDevCardType,
    val boughtTurn: Int = 0,
)

// ---------------------------------------------------------------------------
// Traders & Barbarians (flagship scenario)
// ---------------------------------------------------------------------------

@Serializable
enum class TbCommodity(val title: String, val destination: Terrain) {
    GLASS("Glass", Terrain.CASTLE),
    MARBLE("Marble", Terrain.CASTLE),
    TOOLS("Tools", Terrain.QUARRY),
    SAND("Sand", Terrain.GLASSWORKS),
}

@Serializable
data class WagonState(
    val vertex: Int,
    val level: Int = 1,
    val cargo: TbCommodity? = null,
    val destination: Terrain? = null,
    val mpLeft: Int = 0,
    val grainBoostUsed: Boolean = false,
    val driveOffUsed: Boolean = false,
    val deliveries: Int = 0,
)

@Serializable
enum class NeutralPlaceKind { ROAD, SETTLEMENT_AND_ROAD }

// ---------------------------------------------------------------------------
// Combined Traders & Barbarians state
// ---------------------------------------------------------------------------

@Serializable
data class TbState(
    val scenario: TbScenario = TbScenario.NONE,
    val variants: Set<TbVariant> = emptySet(),

    // Gold economy (Rivers, Barbarian Attack, Flagship)
    val gold: List<Int> = emptyList(),
    val goldTradesThisTurn: Int = 0,

    // Event Cards variant
    val eventDeck: List<EventCard> = emptyList(),
    val eventDiscard: List<EventCard> = emptyList(),
    val lastEvent: EventCard? = null,
    val pendingEventChoice: PendingEventChoice? = null,

    // Katan for Two variant
    val twoPlayerRollsLeft: Int = 0,
    val firstRollNumber: Int? = null,
    val tradeTokens: List<Int> = emptyList(),
    val neutralBuildings: List<Int?> = emptyList(), // vertex -> neutral seat (100/101) or null
    val neutralRoads: List<Int> = emptyList(), // edge -> neutral seat (100/101) or NO_PLAYER
    val pendingNeutralKind: NeutralPlaceKind? = null,
    val forcedTradeGiveCount: Int = 0,
    val knightDiscardedThisTurn: Boolean = false,

    // Fishermen of Katan
    val fishingGrounds: List<FishingGround> = emptyList(),
    val fishPool: List<FishToken> = emptyList(),
    val fishHands: List<List<FishToken>> = emptyList(),
    val fishHandCounts: List<Int> = emptyList(),
    val oldBootOwner: Int? = null,

    // Rivers of Katan
    val riverHexes: List<Int> = emptyList(),
    val riverEdges: Set<Int> = emptySet(),
    val bridgeEdges: Set<Int> = emptySet(),
    val bridges: List<Int> = emptyList(), // edge -> owner or NO_PLAYER
    val wealthiestSettler: Int? = null,
    val poorSettlers: Set<Int> = emptySet(),

    // The Caravans
    val caravans: List<List<Int>> = emptyList(), // 3 trails of edge IDs
    val caravanBids: Map<Int, List<Resource>> = emptyMap(),
    val caravanBidOrder: List<Int> = emptyList(),
    val caravanWinner: Int? = null,
    val caravanPendingCount: Int = 0,

    // Barbarian Attack
    val barbariansOnHex: Map<Int, Int> = emptyMap(), // hex index -> count (0..3)
    val conqueredHexes: Set<Int> = emptySet(),
    val tbKnights: List<TbKnight> = emptyList(),
    val prisoners: List<Int> = emptyList(), // per seat
    val tbDevDeck: List<TbDevCard> = emptyList(),
    val tbDevHands: List<List<TbDevCard>> = emptyList(),
    val tbDevHandCounts: List<Int> = emptyList(),
    val knightGrainUsed: Set<Int> = emptySet(), // knight ids boosted with grain this turn
    val knightMovedThisTurn: Set<Int> = emptySet(),

    // Flagship Traders & Barbarians
    val barbariansOnEdge: Set<Int> = emptySet(),
    val wagons: List<WagonState> = emptyList(),
    val tradeStacks: Map<Terrain, List<TbCommodity>> = emptyMap(),
    val pendingBarbarianRobber: Boolean = false,
) {
    /** Total fish count held by [seat], excluding the Old Boot. */
    fun fishTotal(seat: Int): Int = fishHands.getOrNull(seat)?.sumOf { it.value } ?: 0
}

// ---------------------------------------------------------------------------
// Moves
// ---------------------------------------------------------------------------

/** Fishermen: spend fish tokens on one of the five actions. */
@Serializable
@SerialName("tb_spendFish")
data class SpendFish(
    val action: FishAction,
    val targetSeat: Int? = null,
    val resource: Resource? = null,
    val edge: Int? = null,
) : CatanMove

/** Fishermen: pass the Old Boot to a seat with at least as many visible VP. */
@Serializable
@SerialName("tb_passBoot")
data class PassOldBoot(val toSeat: Int) : CatanMove

/** Rivers: build a bridge across a river crossing edge (1 lumber + 2 brick). */
@Serializable
@SerialName("tb_bridge")
data class BuildBridge(val edge: Int) : CatanMove

/** Rivers / Gold: exchange 2 gold coins for 1 resource of choice (max twice/turn). */
@Serializable
@SerialName("tb_goldTrade")
data class TradeGoldForResource(val resource: Resource) : CatanMove

/** Caravans: bid 0 or more Wool/Grain cards in the camel auction. */
@Serializable
@SerialName("tb_caravanBid")
data class CaravanBid(val cards: List<Resource>) : CatanMove

/** Caravans: place a camel extending caravan [caravanIndex] onto [edge]. */
@Serializable
@SerialName("tb_placeCamel")
data class PlaceCamel(val caravanIndex: Int, val edge: Int) : CatanMove

/** Katan for Two: place a free neutral road on [edge]. */
@Serializable
@SerialName("tb_neutralRoad")
data class PlaceNeutralRoad(val edge: Int) : CatanMove

/** Katan for Two: place a free neutral settlement on [vertex] and road on [edge]. */
@Serializable
@SerialName("tb_neutralSettlement")
data class PlaceNeutralSettlement(val vertex: Int, val edge: Int) : CatanMove

/** Katan for Two: spend trade tokens to draw up to 2 random cards from opponent. */
@Serializable
@SerialName("tb_forcedTrade")
data object UseTradeTokenForcedTrade : CatanMove

/** Katan for Two: give back [cards] to complete Forced Trade. */
@Serializable
@SerialName("tb_forcedTradeGive")
data class GiveForcedTradeCards(val cards: List<Resource>) : CatanMove

/** Katan for Two: spend trade tokens to return the robber to the desert. */
@Serializable
@SerialName("tb_tokenRobber")
data object UseTradeTokenRobber : CatanMove

/** Katan for Two: discard 1 played knight card to gain 2 trade tokens (once/turn). */
@Serializable
@SerialName("tb_discardKnight")
data object DiscardKnightForTokens : CatanMove

/** Event Cards: submit a player choice required by the active event card. */
@Serializable
@SerialName("tb_eventChoice")
data class ResolveEventChoice(
    val resource: Resource? = null,
    val targetSeat: Int? = null,
) : CatanMove

/** Barbarian Attack: play a scenario development card. */
@Serializable
@SerialName("tb_playDev")
data class PlayTbDevCard(
    val cardId: Int,
    val edge: Int? = null,
    val removeHexes: List<Int> = emptyList(),
    val placeHexes: List<Int> = emptyList(),
) : CatanMove

/** Barbarian Attack: move a knight to an adjacent edge (up to 3 edges, or 5 with 1 grain). */
@Serializable
@SerialName("tb_moveKnight")
data class MoveTbKnight(
    val knightId: Int,
    val toEdge: Int,
    val useGrain: Boolean = false,
) : CatanMove

/** Barbarian Attack: finish moving knights and resolve coastal battles. */
@Serializable
@SerialName("tb_endKnightPhase")
data object EndTbKnightPhase : CatanMove

/** Flagship T&B: upgrade baggage train to the next level. */
@Serializable
@SerialName("tb_upgradeWagon")
data object UpgradeBaggageTrain : CatanMove

/** Flagship T&B: move wagon along an edge to [toVertex]. */
@Serializable
@SerialName("tb_moveWagon")
data class MoveWagon(val toVertex: Int) : CatanMove

/** Flagship T&B: spend 1 grain for +2 wagon movement points (once/turn). */
@Serializable
@SerialName("tb_boostWagon")
data object BoostWagonWithGrain : CatanMove

/** Flagship T&B: attempt to drive off a barbarian on an adjacent [edge]. */
@Serializable
@SerialName("tb_driveBarbarian")
data class DriveOffBarbarian(val edge: Int) : CatanMove

/** Flagship T&B: end wagon movement phase and pass the turn. */
@Serializable
@SerialName("tb_endWagonPhase")
data object EndWagonPhase : CatanMove

/** Flagship T&B: on a 7, move a barbarian from [fromEdge] to [toEdge] and steal from [victim]. */
@Serializable
@SerialName("tb_moveBarbarian7")
data class MoveBarbarianSeven(
    val fromEdge: Int,
    val toEdge: Int,
    val victim: Int? = null,
) : CatanMove
