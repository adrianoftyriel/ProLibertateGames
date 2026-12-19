package org.prolibertate.games.game.catan

import kotlinx.serialization.Serializable
import kotlin.random.Random
import org.prolibertate.games.platform.PlatformLock
import org.prolibertate.games.platform.withLock

/** The Seafarers maps on offer. Each is a fixed arrangement of land and sea; the tiles and numbers on it are shuffled. */
@Serializable
enum class SeaScenario(val title: String, val blurb: String, val start: SeaStart = SeaStart.HOME_ONLY) {
    NEW_SHORES(
        "Heading for New Shores",
        "One large home island and three small ones to find by ship. Gold fields on two of the small islands.",
    ),
    FOUR_ISLANDS(
        "Four Islands",
        "Four equal islands, one start each, and two gold islets in the middle. Settle your own island, then sail.",
        SeaStart.MAIN_ISLANDS,
    ),
    THROUGH_THE_DESERT(
        "Through the Desert",
        "One island cut by a broad desert that yields nothing. Reach the far side by road, or sail round to the islets.",
    ),
    FOG_ISLANDS(
        "The Fog Islands",
        "A home island, an islet, and a bank of fog. Land in the fog is face down until a road or ship reaches it; " +
            "the finder takes a card of what lies there.",
    ),
    TREASURE_ISLANDS(
        "The Treasure Islands",
        "Chests lie hidden on the fog-covered isles beside a home island. Whoever uncovers one opens it: " +
            "cards, a resource of choice, a development card or a road's worth of materials.",
    ),
    OASES(
        "The Oases",
        "An enormous desert, with fertile oases hidden inside it. Roads that reach an oasis uncover it " +
            "and whatever treasure is buried there.",
    ),
    GREAT_CANAL(
        "The Great Canal",
        "A desert strip splits the island. Dig the canal tile by tile (a brick and an ore a unit) and each finished " +
            "tile becomes grain land; every two units dug are a victory point.",
    ),
    PIRATE_ISLANDS(
        "Pirate Islands",
        "Two isles are held by pirate fortresses. Sail ships beside one and raid it with ore, wool and grain; " +
            "nobody may settle the isle until the fortress falls, and the one who takes it earns two points.",
    ),
    WONDERS_OF_CATAN(
        "Wonders of Catan",
        "Two big islands and room to grow. Raise a city, then build a wonder in four stages; each stage is a " +
            "victory point and the first to finish all four wins.",
    ),
    CLOTH_FOR_CATAN(
        "Cloth for Catan",
        "Four villages weave cloth. Settle beside one and it pays you a cloth token whenever its number rolls; " +
            "every two tokens are a victory point.",
    ),
    FORGOTTEN_TRIBE(
        "The Forgotten Tribe",
        "Four small isles hold the chips of a lost tribe. The first to settle beside one takes it: " +
            "a victory point, a harbour, or gold.",
    ),
}

/** Where the starting settlements may go. */
enum class SeaStart {
    /** The largest island only. */
    HOME_ONLY,

    /** Any island big enough to live on (four hexes or more); the small ones are prizes to sail to. */
    MAIN_ISLANDS,
}

/**
 * The Seafarers maps as geometry plus a generator for one game's tiles.
 *
 * A map is drawn below as text: `.` is sea, `#` a land hex that gets a random resource,
 * `$` a gold field, `D` the desert. Odd rows are shifted half a hex to the right (the usual
 * "odd-r" offset layout). The outermost ring is always sea, so every coast is closed.
 */
object SeaBoards {

    private val NEW_SHORES_MAP = listOf(
        "..........",
        "...##.....",
        "..####.$#.",
        ".#####..#.",
        ".##D###...",
        "..####..#.",
        ".......##.",
        ".$#.......",
        "..........",
    )

    private val FOUR_ISLANDS_MAP = listOf(
        "............",
        "..###..###..",
        "..###..###..",
        "............",
        "..$.....$...",
        "............",
        "..###..###..",
        "..###..###..",
        "............",
    )

    private val THROUGH_THE_DESERT_MAP = listOf(
        "............",
        ".###DD###...",
        ".###DDD###..",
        "..###DD###..",
        "............",
        "..$.....$...",
        "............",
        "...##...#...",
        "............",
    )

    /** `F` is fog: land that is face down until found. */
    private val FOG_ISLANDS_MAP = listOf(
        "............",
        ".###....FF..",
        ".####..FFF..",
        "..#D#..FFFF.",
        ".###...FFF..",
        ".......FF...",
        "...##.......",
        "............",
    )

    /** `V` is a village; `t` is a resource hex that carries a tribe chip. */
    private val CLOTH_FOR_CATAN_MAP = listOf(
        "............",
        "..V###..V##.",
        "..#####..##.",
        "..####V..#..",
        "...###......",
        ".......##V..",
        "............",
        "...##.......",
        "............",
    )

    private val FORGOTTEN_TRIBE_MAP = listOf(
        "............",
        "..###..t#...",
        "..#####..#t.",
        "..#####..#..",
        "..####......",
        "........t##.",
        ".#t.........",
        "............",
    )

    private val TREASURE_ISLANDS_MAP = listOf(
        "............",
        "..###..FF...",
        "..####..FF..",
        "..#####.....",
        "..###...F...",
        ".......FF...",
        "..F.........",
        "............",
    )

    private val OASES_MAP = listOf(
        "............",
        "..###DD###..",
        "..#DDFDD#...",
        "..#DDDFD#...",
        "..#DFDDD#...",
        "..###DD###..",
        "............",
    )

    /** `C` is a canal tile: desert with a number hidden under it until it is dug out. */
    private val GREAT_CANAL_MAP = listOf(
        "............",
        "..#####.....",
        "..#####.....",
        "..CCCCC.....",
        "..#####.....",
        "..#####.....",
        "........$$..",
        "............",
    )

    /** `P` is a pirate fortress. */
    private val PIRATE_ISLANDS_MAP = listOf(
        "............",
        "..####.P##..",
        "..####..##..",
        "..####......",
        "..####..P#..",
        "...##...##..",
        "............",
        "............",
    )

    private val WONDERS_OF_CATAN_MAP = listOf(
        "............",
        "..####.###..",
        ".#####.####.",
        "..###D.###..",
        ".......##...",
        "..$......$..",
        "...##.......",
        "............",
    )

    private fun rows(scenario: SeaScenario): List<String> = when (scenario) {
        SeaScenario.NEW_SHORES -> NEW_SHORES_MAP
        SeaScenario.FOUR_ISLANDS -> FOUR_ISLANDS_MAP
        SeaScenario.THROUGH_THE_DESERT -> THROUGH_THE_DESERT_MAP
        SeaScenario.FOG_ISLANDS -> FOG_ISLANDS_MAP
        SeaScenario.TREASURE_ISLANDS -> TREASURE_ISLANDS_MAP
        SeaScenario.OASES -> OASES_MAP
        SeaScenario.GREAT_CANAL -> GREAT_CANAL_MAP
        SeaScenario.PIRATE_ISLANDS -> PIRATE_ISLANDS_MAP
        SeaScenario.WONDERS_OF_CATAN -> WONDERS_OF_CATAN_MAP
        SeaScenario.CLOTH_FOR_CATAN -> CLOTH_FOR_CATAN_MAP
        SeaScenario.FORGOTTEN_TRIBE -> FORGOTTEN_TRIBE_MAP
    }

    private val topologies = HashMap<SeaScenario, Topology>()
    private val topologiesLock = PlatformLock()

    /** The frame of [scenario]: every hex, with its land mask. Built once and shared. */
    fun topology(scenario: SeaScenario): Topology = topologiesLock.withLock {
        topologies.getOrPut(scenario) { build(scenario) }
    }

    /** Hex (row, col) of the text map as an axial coordinate (odd-r offset). */
    private fun coord(row: Int, col: Int): HexCoord = HexCoord(col - (row - (row and 1)) / 2, row)

    private fun build(scenario: SeaScenario): Topology {
        val map = rows(scenario)
        val hexes = mutableListOf<HexCoord>()
        val land = mutableListOf<Boolean>()
        map.forEachIndexed { row, text ->
            text.forEachIndexed { col, ch ->
                hexes += coord(row, col)
                land += ch != '.'
            }
        }
        return Topology(hexes, land, standardFrame = false, harbours = 9)
    }

    /** Terrain kind the map asks of each hex: sea, gold, desert, or "pick a resource". */
    private fun kinds(scenario: SeaScenario): List<Char> = rows(scenario).flatMap { it.toList() }

    /** One game's tiles on a Seafarers map. */
    @Serializable
    data class Generated(
        val terrains: List<Terrain>,
        val numbers: List<Int>,
        val robber: Int,
        val pirate: Int,
        val ports: List<Port>,
        val home: Int,
        /** The islands the starting settlements may go on; always includes [home]. */
        val starts: List<Int> = listOf(home),
        /** The tiles under the fog, in the order they will be found. */
        val fogDeck: List<FogTile> = emptyList(),
        /** The tribe chip on each hex, or [TribeChip.NONE]; empty when the map has none. */
        val chips: List<TribeChip> = emptyList(),
        /** Cloth waiting on each village, by hex; empty when the map has none. */
        val villageCloth: List<Int> = emptyList(),
        /** Strength of the fortress on each hex, by hex; empty when the map has none. */
        val fortress: List<Int> = emptyList(),
        /** The chest under each hex, by hex; empty when the map has none. */
        val treasures: List<Treasure> = emptyList(),
        /** The number under each canal tile, by hex; empty when the map has none. */
        val canalNumbers: List<Int> = emptyList(),
    )

    /** An island of this many land hexes or more can be started on. */
    private const val MAIN_ISLAND_HEXES = 4

    /** Cloth each village starts with. */
    const val VILLAGE_CLOTH = 6

    /** Ships' raids a pirate fortress takes to fall. */
    const val FORTRESS_STRENGTH = 3

    /** Chests dealt to the fog, at most. */
    private const val CHESTS = 5

    private val RESOURCE_TILES = listOf(
        Terrain.FOREST, Terrain.PASTURE, Terrain.FIELDS, Terrain.HILLS, Terrain.MOUNTAINS,
    )

    /** Number tokens: the standard 18 plus ten more, so every land hex but the desert has one. */
    private val TOKENS = listOf(2, 3, 3, 4, 4, 5, 5, 6, 6, 8, 8, 9, 9, 10, 10, 11, 11, 12) +
        listOf(3, 4, 5, 6, 8, 9, 10, 11, 5, 9)

    fun generate(scenario: SeaScenario, seed: Long): Generated {
        val topo = topology(scenario)
        val kinds = kinds(scenario)
        val random = Random(seed)

        // Resources fill the '#' hexes as evenly as the count allows, in shuffled order.
        val plain = kinds.indices.filter { kinds[it] == '#' || kinds[it] == 't' }
        val pool = List(plain.size) { RESOURCE_TILES[it % RESOURCE_TILES.size] }.shuffled(random)
        val terrains = MutableList(kinds.size) { Terrain.SEA }
        kinds.forEachIndexed { h, ch ->
            terrains[h] = when (ch) {
                '$' -> Terrain.GOLD
                'D' -> Terrain.DESERT
                '#', 't' -> pool[plain.indexOf(h)]
                'V' -> Terrain.VILLAGE
                'P' -> Terrain.FORTRESS
                'C' -> Terrain.DESERT
                'F' -> Terrain.FOG
                else -> Terrain.SEA
            }
        }

        // The fog hexes take part as slots, so the tokens they hide are dealt from the same pile.
        val numbered = terrains.indices.filter { terrains[it] != Terrain.SEA && (terrains[it] != Terrain.DESERT && terrains[it] != Terrain.FORTRESS || kinds[it] == 'C') }
        check(numbered.size <= TOKENS.size) { "Not enough number tokens for ${numbered.size} hexes" }
        val tokens = TOKENS.take(numbered.size).shuffled(random)
        val numbers = IntArray(terrains.size)
        var placed = false
        var attempt = 0
        while (!placed && attempt < 200) {
            val order = numbered.shuffled(random)
            val assigned = IntArray(terrains.size)
            order.forEachIndexed { i, h -> assigned[h] = tokens[i] }
            val reds = numbered.filter { assigned[it] == 6 || assigned[it] == 8 }
            val clash = reds.any { a -> reds.any { b -> a < b && topo.hexesAdjacent(a, b) } }
            if (!clash || attempt == 199) {
                assigned.copyInto(numbers)
                placed = true
            }
            attempt++
        }

        // What lies under the fog: mostly resources, one gold field in five, drawn from the same tokens.
        val fogHexes = terrains.indices.filter { terrains[it] == Terrain.FOG }
        val fogKinds = List(fogHexes.size) { i ->
            if (i % 5 == 4) Terrain.GOLD else RESOURCE_TILES[i % RESOURCE_TILES.size]
        }.shuffled(random)
        val fogDeck = fogHexes.mapIndexed { i, h -> FogTile(fogKinds[i], numbers[h]) }.shuffled(random)
        fogHexes.forEach { numbers[it] = 0 }

        val portTypes = (
            listOf(Resource.LUMBER, Resource.BRICK, Resource.WOOL, Resource.GRAIN, Resource.ORE) + List(4) { null }
            ).shuffled(random)
        val ports = topo.PORT_POSITIONS.mapIndexed { i, edge ->
            val resource = portTypes[i % portTypes.size]
            if (resource == null) Port(edge, null, 3) else Port(edge, resource, 2)
        }

        val desert = terrains.indexOf(Terrain.DESERT).takeIf { it >= 0 }
            ?: numbered.first()
        // Home is the largest island that is not under the fog: nobody starts on land they cannot see.
        val fogged = (0 until topo.islandCount).filter { island ->
            topo.islandOf.indices.filter { topo.islandOf[it] == island }.all { terrains[it] == Terrain.FOG }
        }.toSet()
        val home = (0 until topo.islandCount).filter { it !in fogged }
            .maxByOrNull { island -> topo.islandOf.count { it == island } } ?: 0
        // The pirate starts in the open sea: the sea hex farthest from every shore.
        val sea = terrains.indices.filter { terrains[it] == Terrain.SEA }
        val pirate = sea.maxByOrNull { h ->
            val c = topo.HEXES[h]
            terrains.indices.filter { terrains[it] != Terrain.SEA }.minOfOrNull {
                Topology.hexDistance(c.q, c.r, topo.HEXES[it].q, topo.HEXES[it].r)
            } ?: 0
        } ?: sea.first()

        val starts = when (scenario.start) {
            SeaStart.HOME_ONLY -> listOf(home)
            SeaStart.MAIN_ISLANDS -> (0 until topo.islandCount).filter { island ->
                topo.islandOf.count { it == island } >= MAIN_ISLAND_HEXES
            }.ifEmpty { listOf(home) }
        }

        // Tribe chips: one of each kind in turn, dealt to the marked hexes in random order.
        val chipHexes = kinds.indices.filter { kinds[it] == 't' }
        val chips = if (chipHexes.isEmpty()) {
            emptyList()
        } else {
            val kindsOfChip = listOf(TribeChip.POINT, TribeChip.HARBOUR, TribeChip.GOLD)
            val dealt = List(chipHexes.size) { kindsOfChip[it % kindsOfChip.size] }.shuffled(random)
            List(terrains.size) { h -> chipHexes.indexOf(h).let { if (it < 0) TribeChip.NONE else dealt[it] } }
        }
        val villages = if (kinds.none { it == 'V' }) {
            emptyList()
        } else {
            List(terrains.size) { h -> if (terrains[h] == Terrain.VILLAGE) VILLAGE_CLOTH else 0 }
        }

        val fortress = if (kinds.none { it == 'P' }) {
            emptyList()
        } else {
            List(terrains.size) { h -> if (terrains[h] == Terrain.FORTRESS) FORTRESS_STRENGTH else 0 }
        }

        // Chests under the fog: the four rewards in turn, on hexes picked at random.
        val chestKinds = listOf(Treasure.BRICK_WOOL_GRAIN, Treasure.CHOICE, Treasure.DEV_CARD, Treasure.ROADS)
        val chestHexes = if (scenario == SeaScenario.TREASURE_ISLANDS || scenario == SeaScenario.OASES) {
            fogHexes.shuffled(random).take(CHESTS)
        } else {
            emptyList()
        }
        val treasures = if (chestHexes.isEmpty()) {
            emptyList()
        } else {
            List(terrains.size) { h -> chestHexes.indexOf(h).let { if (it < 0) Treasure.NONE else chestKinds[it % chestKinds.size] } }
        }

        // Canal tiles keep their number under the tile until it is dug out.
        val canalHexes = kinds.indices.filter { kinds[it] == 'C' }
        val canalNumbers = if (canalHexes.isEmpty()) emptyList() else List(terrains.size) { h -> if (h in canalHexes) numbers[h] else 0 }
        canalHexes.forEach { numbers[it] = 0 }

        return Generated(terrains, numbers.toList(), desert, pirate, ports, home, starts, fogDeck, chips, villages, fortress, treasures, canalNumbers)
    }
}
