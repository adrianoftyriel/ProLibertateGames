package org.prolibertate.games.game.catan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * The data of the Cities & Knights rule set. The rules themselves live in
 * [CatanCk]; docs/RULES-catan-ck.md describes them and the choices made.
 *
 * Everything here is reached through [CatanState.ck], which is null for the
 * base game, so a base game never sees any of it.
 */

/** Steps the barbarian ship must make before it lands. */
const val BARBARIAN_STEPS = 7

/** Commodity cards of each type the bank starts with (resources have 19). */
const val BANK_PER_COMMODITY = 12

/** Knights of each strength one player owns. */
const val KNIGHTS_PER_LEVEL = 2

/** City walls one player owns. */
const val MAX_WALLS = 3

/** Levels of city improvement in each track. */
const val IMPROVEMENT_MAX = 5

/** Progress cards a player may keep in hand. */
const val PROGRESS_HAND_MAX = 4

/** Cards a player may hold through a seven, before walls. */
const val BASE_HAND_LIMIT = 7

/** Longest Road is worth two points here; there is no Largest Army. */
const val CK_LONGEST_ROAD_VP = 2

/** Improvement level that unlocks the track's special power. */
const val IMPROVEMENT_POWER_LEVEL = 3

/** Level at which a track can claim its metropolis, and the level that can steal one. */
const val METROPOLIS_LEVEL = 4

/**
 * What the three cities-of-industry give in place of a second resource:
 * forest gives paper, pasture cloth and mountains coin.
 */
@Serializable
enum class Commodity { CLOTH, COIN, PAPER }

/**
 * Any card a player can hold in hand and trade: a resource or a commodity.
 * Progress cards are not goods.
 */
@Serializable
enum class Good {
    LUMBER, BRICK, WOOL, GRAIN, ORE, CLOTH, COIN, PAPER;

    val resource: Resource?
        get() = when (this) {
            LUMBER -> Resource.LUMBER
            BRICK -> Resource.BRICK
            WOOL -> Resource.WOOL
            GRAIN -> Resource.GRAIN
            ORE -> Resource.ORE
            else -> null
        }

    val commodity: Commodity?
        get() = when (this) {
            CLOTH -> Commodity.CLOTH
            COIN -> Commodity.COIN
            PAPER -> Commodity.PAPER
            else -> null
        }

    val isCommodity: Boolean get() = commodity != null

    companion object {
        fun of(resource: Resource): Good = when (resource) {
            Resource.LUMBER -> LUMBER
            Resource.BRICK -> BRICK
            Resource.WOOL -> WOOL
            Resource.GRAIN -> GRAIN
            Resource.ORE -> ORE
        }

        fun of(commodity: Commodity): Good = when (commodity) {
            Commodity.CLOTH -> CLOTH
            Commodity.COIN -> COIN
            Commodity.PAPER -> PAPER
        }

        val RESOURCES: List<Good> = Resource.entries.map { of(it) }
        val COMMODITIES: List<Good> = Commodity.entries.map { of(it) }
    }
}

/**
 * The three tracks of city improvement. Each is bought with one commodity, has
 * a colour of progress-card deck and a power that unlocks at level three.
 */
@Serializable
enum class Track(val commodity: Commodity) {
    /** Yellow, bought with cloth: trade commodities two for one. */
    TRADE(Commodity.CLOTH),

    /** Blue, bought with coin: knights may become mighty. */
    POLITICS(Commodity.COIN),

    /** Green, bought with paper: the aqueduct. */
    SCIENCE(Commodity.PAPER),
}

/**
 * One face of the event die: a ship, or a city gate of a track's colour.
 * Three faces are ships.
 */
@Serializable
enum class EventFace { SHIP, TRADE, POLITICS, SCIENCE }

/** The progress cards: [copies] of each in the deck of its [track]. */
@Serializable
enum class ProgressType(val track: Track, val copies: Int, val scoresAtOnce: Boolean = false) {
    // Science (green)
    ALCHEMIST(Track.SCIENCE, 2),
    CRANE(Track.SCIENCE, 2),
    ENGINEER(Track.SCIENCE, 1),
    INVENTOR(Track.SCIENCE, 2),
    IRRIGATION(Track.SCIENCE, 2),
    MEDICINE(Track.SCIENCE, 2),
    MINING(Track.SCIENCE, 2),
    PRINTER(Track.SCIENCE, 1, scoresAtOnce = true),
    ROAD_BUILDING(Track.SCIENCE, 2),
    SMITH(Track.SCIENCE, 2),

    // Politics (blue)
    BISHOP(Track.POLITICS, 2),
    CONSTITUTION(Track.POLITICS, 1, scoresAtOnce = true),
    DESERTER(Track.POLITICS, 2),
    DIPLOMAT(Track.POLITICS, 2),
    INTRIGUE(Track.POLITICS, 2),
    SABOTEUR(Track.POLITICS, 2),
    SPY(Track.POLITICS, 3),
    WARLORD(Track.POLITICS, 2),
    WEDDING(Track.POLITICS, 2),

    // Trade (yellow)
    COMMERCIAL_HARBOR(Track.TRADE, 2),
    MASTER_MERCHANT(Track.TRADE, 2),
    MERCHANT(Track.TRADE, 6),
    MERCHANT_FLEET(Track.TRADE, 2),
    RESOURCE_MONOPOLY(Track.TRADE, 4),
    TRADE_MONOPOLY(Track.TRADE, 2),
}

/** One progress card; [id] is stable for the life of the game. */
@Serializable
data class ProgressCard(val id: Int, val kind: ProgressType)

/**
 * A knight on the board. [level] is its strength: 1 basic, 2 strong, 3 mighty.
 *
 * [activatedTurn] and [promotedTurn] record the turn number each happened on:
 * a knight cannot act on the turn it was activated, and cannot be promoted twice
 * in one turn.
 */
@Serializable
data class Knight(
    val vertex: Int,
    val owner: Int,
    val level: Int,
    val active: Boolean = false,
    val activatedTurn: Int = 0,
    val promotedTurn: Int = 0,
)

/** A metropolis stands on one city: [vertex] of seat [seat]. */
@Serializable
data class MetropolisAt(val seat: Int, val vertex: Int)

/** The merchant sits on a hex, controlled by [seat] (who holds its point). */
@Serializable
data class MerchantAt(val seat: Int, val hex: Int)

/** A counter-proposal to a [GoodsOffer]: seat [by] would [give] these if the offerer handed over [get]. */
@Serializable
data class GoodsCounter(val by: Int, val give: List<Good>, val get: List<Good>)

/**
 * A domestic trade offer in goods, which may include commodities. It is the
 * base game's [TradeOffer] in cards of any kind, and works the same way: [to] is
 * the one seat it is addressed to or null for the whole table, [asking] is the
 * seat that may answer now, and [counters] collect for the offerer to choose from.
 */
@Serializable
data class GoodsOffer(
    val by: Int,
    val to: Int?,
    val give: List<Good>,
    val get: List<Good>,
    val asking: Int = to ?: -1,
    val counters: List<GoodsCounter> = emptyList(),
)

/** Where play goes when the queue of [Chore]s runs out. */
@Serializable
enum class Back { PLAYING, AWAIT_ROLL, AFTER_EVENT, AFTER_DISCARDS, AFTER_PRODUCTION }

/**
 * Something one seat must decide before the game can go on. A chore is queued
 * when a roll, an attack or a card needs an answer from somebody (possibly not
 * the player whose turn it is); the first in [CkState.chores] is the one being
 * asked.
 */
@Serializable
sealed interface Chore {
    val seat: Int
}

/** Give [count] cards to the bank, of the seat's choosing (a seven, a saboteur). */
@Serializable
@SerialName("c_discard")
data class DiscardChore(override val seat: Int, val count: Int) : Chore

/**
 * Hand [count] cards of the seat's choosing to seat [to] (a wedding, a
 * commercial harbour). [commoditiesOnly] restricts them to commodities, and
 * [reward] is the resource [to] gives back for each.
 */
@Serializable
@SerialName("c_give")
data class GiveChore(
    override val seat: Int,
    val count: Int,
    val to: Int,
    val commoditiesOnly: Boolean = false,
    val reward: Good? = null,
) : Chore

/** The barbarians won and this seat lost the contest: pick a city to fall. */
@Serializable
@SerialName("c_pillage")
data class PillageChore(override val seat: Int) : Chore

/** Choose a colour of progress deck to draw from. */
@Serializable
@SerialName("c_pickDeck")
data class PickDeckChore(override val seat: Int) : Chore

/** More progress cards than the hand holds: give one back. */
@Serializable
@SerialName("c_dropProgress")
data class DropProgressChore(override val seat: Int) : Chore

/** Choose the city that will bear the [track] metropolis. */
@Serializable
@SerialName("c_metropolis")
data class MetropolisChore(override val seat: Int, val track: Track) : Chore

/** The aqueduct pays out: take any one resource. */
@Serializable
@SerialName("c_aqueduct")
data class AqueductChore(override val seat: Int) : Chore

/** A knight was driven from its place; move it, or lose it. [knight] stood on [Knight.vertex]. */
@Serializable
@SerialName("c_relocate")
data class RelocateChore(override val seat: Int, val knight: Knight) : Chore

/** A deserter was played against this seat: remove one of your knights. */
@Serializable
@SerialName("c_removeKnight")
data class RemoveKnightChore(override val seat: Int, val by: Int) : Chore

/** Place a knight of [level] on the board for free, active or not as given. */
@Serializable
@SerialName("c_placeKnight")
data class PlaceKnightChore(override val seat: Int, val level: Int, val active: Boolean) : Chore

/** Choose one of [target]'s progress cards to take. */
@Serializable
@SerialName("c_spy")
data class SpyChore(override val seat: Int, val target: Int) : Chore

/** Promote up to [left] more knights for free. */
@Serializable
@SerialName("c_smith")
data class SmithChore(override val seat: Int, val left: Int) : Chore

/**
 * Everything Cities & Knights adds to the table.
 *
 * Counts that are public ([progressCounts], the knights, the improvement
 * levels) are stored directly; the decks and the other seats' progress hands are
 * here in full because the host owns the truth, and [CatanRules.viewFor] keeps
 * them off the wire.
 */
@Serializable
data class CkState(
    /** Commodity cards per seat. */
    val commodities: List<Map<Commodity, Int>>,
    /** Improvement level (0..5) per seat and track. */
    val improvements: List<Map<Track, Int>>,
    /** The metropolis of each track that has one. */
    val metropolises: Map<Track, MetropolisAt> = emptyMap(),
    val knights: List<Knight> = emptyList(),
    /** Vertices whose city has a wall. */
    val walls: List<Int> = emptyList(),
    /** Steps left before the barbarians land, [BARBARIAN_STEPS] at the start. */
    val barbarians: Int = BARBARIAN_STEPS,
    /** Whether the barbarians have landed once: until then the robber sleeps. */
    val attacked: Boolean = false,
    val eventDie: EventFace? = null,
    /** Progress decks, top first. Order is hidden. */
    val decks: Map<Track, List<ProgressCard>>,
    val progressHands: List<List<ProgressCard>>,
    /** Public mirror of the progress-hand sizes. */
    val progressCounts: List<Int>,
    /** Victory points from Constitution and Printer, played face up at once. */
    val progressVp: List<Int>,
    /** Defender of Catan cards won, one point each. */
    val defenderVp: List<Int>,
    val merchant: MerchantAt? = null,
    /** A crane was played this turn and its discount is unspent. */
    val crane: Boolean = false,
    /** A merchant fleet was played this turn for this good. */
    val fleet: Good? = null,
    /** Dice named by an alchemist, used by the next roll. */
    val alchemist: List<Int>? = null,
    /** The robber is being moved by a bishop, which robs everyone nearby. */
    val bishop: Boolean = false,
    val chores: List<Chore> = emptyList(),
    val back: Back = Back.PLAYING,
    val goodsOffer: GoodsOffer? = null,
    /** Seats that have already drawn a defender or winners' card this attack, for the log only. */
    val lastAttack: String? = null,
)

// ---------------------------------------------------------------------------
// Moves
// ---------------------------------------------------------------------------

/** Buy the next level of improvement in [track]. */
@Serializable
@SerialName("buyImprovement")
data class BuyImprovement(val track: Track) : CatanMove

/** Hire a basic knight onto [vertex], an empty crossing at the end of one of your roads. */
@Serializable
@SerialName("hireKnight")
data class HireKnight(val vertex: Int) : CatanMove

/** Pay a grain to activate the knight on [vertex]. */
@Serializable
@SerialName("activateKnight")
data class ActivateKnight(val vertex: Int) : CatanMove

/** Promote the knight on [vertex] one level (paid, or free under a Smith). */
@Serializable
@SerialName("promoteKnight")
data class PromoteKnight(val vertex: Int) : CatanMove

/** Move the active knight on [from] along your roads to [to], driving off a weaker knight there. */
@Serializable
@SerialName("moveKnight")
data class MoveKnight(val from: Int, val to: Int) : CatanMove

/** The active knight on [vertex] chases the robber; the robber move follows. */
@Serializable
@SerialName("chaseRobber")
data class ChaseRobber(val vertex: Int) : CatanMove

/** Raise a wall around the city on [vertex]. */
@Serializable
@SerialName("buildWall")
data class BuildWall(val vertex: Int) : CatanMove

/**
 * Play a progress card. Which of the optional arguments are used depends on
 * the card (see [CatanCk]); the engine's legal list names every combination it
 * accepts, so a client only ever chooses among them.
 */
@Serializable
@SerialName("progress")
data class PlayProgress(
    val card: Int,
    val target: Int? = null,
    val vertex: Int? = null,
    val edge: Int? = null,
    val hexA: Int? = null,
    val hexB: Int? = null,
    val good: Good? = null,
    val dice: List<Int>? = null,
    val goods: List<Good>? = null,
) : CatanMove

/**
 * Trade [give] to the bank for [get], at the best ratio this seat has for the
 * card it gives. Replaces [MaritimeTrade] in Cities & Knights, where
 * commodities trade too.
 */
@Serializable
@SerialName("goodsBank")
data class GoodsBankTrade(val give: Good, val get: Good) : CatanMove

/**
 * Offer a trade in goods to seat [to], or to the whole table when [to] is null.
 * Free-form like [OfferTrade], so it is checked structurally and is not in the
 * enumerated move list.
 */
@Serializable
@SerialName("offerGoods")
data class OfferGoods(val to: Int?, val give: List<Good>, val get: List<Good>) : CatanMove

/**
 * Answer the goods offer on the table with different terms. Structural, like
 * [OfferGoods]; the answers to the counters are the shared [AcceptCounter] and
 * [DismissCounters].
 */
@Serializable
@SerialName("counterGoods")
data class CounterGoods(val give: List<Good>, val get: List<Good>) : CatanMove

/**
 * Give up exactly the cards named, to a [DiscardChore]. Structural, not
 * enumerated; the legal list carries one example so a seat is never without a move.
 */
@Serializable
@SerialName("discardGoods")
data class DiscardGoods(val cards: List<Good>) : CatanMove

/** Hand over the cards named to a [GiveChore]. Structural, like [DiscardGoods]. */
@Serializable
@SerialName("giveGoods")
data class GiveGoods(val cards: List<Good>) : CatanMove

/** Let the city on [vertex] fall to the barbarians. */
@Serializable
@SerialName("pillageCity")
data class PillageCity(val vertex: Int) : CatanMove

/** Draw from the deck of this track's colour. */
@Serializable
@SerialName("pickDeck")
data class PickDeck(val track: Track) : CatanMove

/** Give up one progress card from a hand that is over the limit. */
@Serializable
@SerialName("dropProgress")
data class DropProgress(val card: Int) : CatanMove

/** Put the metropolis on the city at [vertex]. */
@Serializable
@SerialName("placeMetropolis")
data class PlaceMetropolis(val vertex: Int) : CatanMove

/** Take one [resource] from the bank for an aqueduct. */
@Serializable
@SerialName("aqueduct")
data class TakeAqueduct(val resource: Resource) : CatanMove

/** Move the knight that was driven off to [to]. */
@Serializable
@SerialName("relocateKnight")
data class RelocateKnight(val to: Int) : CatanMove

/** Take the knight on [vertex] off the board, for a deserter. */
@Serializable
@SerialName("removeKnight")
data class RemoveKnight(val vertex: Int) : CatanMove

/** Place the free knight from a deserter on [vertex]. */
@Serializable
@SerialName("placeKnight")
data class PlaceKnight(val vertex: Int) : CatanMove

/** Take the spied progress card with this id. */
@Serializable
@SerialName("spyTake")
data class SpyTake(val card: Int) : CatanMove

/** Stop promoting knights under a Smith. */
@Serializable
@SerialName("endSmith")
data object EndSmith : CatanMove
