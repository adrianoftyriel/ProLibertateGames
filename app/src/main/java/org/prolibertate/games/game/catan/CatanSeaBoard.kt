package org.prolibertate.games.game.catan

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** The Seafarers maps on offer. Each is a fixed arrangement of land and sea; the tiles and numbers on it are shuffled. */
@Serializable
enum class SeaScenario(val title: String, val blurb: String) {
    NEW_SHORES(
        "Heading for New Shores",
        "One large home island and three small ones to find by ship. Gold fields on two of the small islands.",
    ),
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

    private fun rows(scenario: SeaScenario): List<String> = when (scenario) {
        SeaScenario.NEW_SHORES -> NEW_SHORES_MAP
    }

    private val topologies = HashMap<SeaScenario, Topology>()

    /** The frame of [scenario]: every hex, with its land mask. Built once and shared. */
    fun topology(scenario: SeaScenario): Topology = synchronized(topologies) {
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
    )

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
        val plain = kinds.indices.filter { kinds[it] == '#' }
        val pool = List(plain.size) { RESOURCE_TILES[it % RESOURCE_TILES.size] }.shuffled(random)
        val terrains = MutableList(kinds.size) { Terrain.SEA }
        kinds.forEachIndexed { h, ch ->
            terrains[h] = when (ch) {
                '$' -> Terrain.GOLD
                'D' -> Terrain.DESERT
                '#' -> pool[plain.indexOf(h)]
                else -> Terrain.SEA
            }
        }

        val numbered = terrains.indices.filter { terrains[it] != Terrain.SEA && terrains[it] != Terrain.DESERT }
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

        val portTypes = (
            listOf(Resource.LUMBER, Resource.BRICK, Resource.WOOL, Resource.GRAIN, Resource.ORE) + List(4) { null }
            ).shuffled(random)
        val ports = topo.PORT_POSITIONS.mapIndexed { i, edge ->
            val resource = portTypes[i % portTypes.size]
            if (resource == null) Port(edge, null, 3) else Port(edge, resource, 2)
        }

        val desert = terrains.indexOf(Terrain.DESERT).takeIf { it >= 0 }
            ?: numbered.first()
        val home = (0 until topo.islandCount).maxByOrNull { island -> topo.islandOf.count { it == island } } ?: 0
        // The pirate starts in the open sea: the sea hex farthest from every shore.
        val sea = terrains.indices.filter { terrains[it] == Terrain.SEA }
        val pirate = sea.maxByOrNull { h ->
            val c = topo.HEXES[h]
            terrains.indices.filter { terrains[it] != Terrain.SEA }.minOfOrNull {
                Topology.hexDistance(c.q, c.r, topo.HEXES[it].q, topo.HEXES[it].r)
            } ?: 0
        } ?: sea.first()

        return Generated(terrains, numbers.toList(), desert, pirate, ports, home)
    }
}
