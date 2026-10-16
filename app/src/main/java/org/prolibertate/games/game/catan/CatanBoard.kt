package org.prolibertate.games.game.catan

import kotlinx.serialization.Serializable
import kotlin.math.atan2
import kotlin.random.Random

/**
 * The island as geometry: the 19 hexes, the 54 shared vertices, the 72
 * shared edges, the coast and the nine harbour positions.
 *
 * Everything is derived once, deterministically, from axial coordinates —
 * there is no randomness and no state here; the layout of a particular
 * game (which terrain and number sits on which hex) is [generate], and the
 * live state lives in [CatanState].
 *
 * Coordinates: hexes are addressed axially ((q, r), pointy-top). Every
 * position is kept on an exact integer lattice so vertices shared by
 * neighbouring hexes are recognised by position instead of by floating
 * point: the centre of hex (q, r) is at lattice point (2q + r, 3r), and its
 * six corners follow the offsets in [CORNER_OFFSETS]. Vertex positions are
 * in half-units of the hex grid; rendering scales and flips them (lattice
 * +Y is toward the top of the board).
 */
object CatanBoard {

    /** The 19 hexes: every (q, r) within distance 2 of the centre. */
    val HEXES: List<HexCoord> = buildList {
        for (r in -2..2) {
            for (q in -2..2) {
                if (hexDistance(q, r, 0, 0) <= 2) add(HexCoord(q, r))
            }
        }
    }

    val HEX_COUNT: Int = HEXES.size

    val hexIndex: Map<HexCoord, Int> = HEXES.withIndex().associate { (i, hex) -> hex to i }

    /**
     * Corner k of a hex, as a lattice offset from its centre. Pointy-top:
     * corner 0 is the top corner, then clockwise.
     */
    private val CORNER_OFFSETS = listOf(
        0 to 2, 1 to 1, 1 to -1, 0 to -2, -1 to -1, -1 to 1,
    )

    /** Unit steps to a hex's six neighbours, matching the corner order. */
    private val NEIGHBOR_STEPS = listOf(
        0 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to 0, -1 to 1,
    )

    /** The six board-corner hexes: pairwise non-adjacent by construction. */
    private val CORNER_HEXES = listOf(
        HexCoord(2, 0), HexCoord(0, 2), HexCoord(-2, 2),
        HexCoord(-2, 0), HexCoord(0, -2), HexCoord(2, -2),
    )

    // -----------------------------------------------------------------------
    // Vertices and edges
    // -----------------------------------------------------------------------

    /** Lattice position of each vertex, by vertex id. */
    val VERTEX_POS: List<Pair<Int, Int>>

    val VERTEX_COUNT: Int

    /** Vertex ids of hex h's six corners, corner 0 first (see [CORNER_OFFSETS]). */
    val HEX_CORNERS: List<List<Int>>

    /** Both endpoints of each edge, as vertex ids, low id first. */
    val EDGE_VERTICES: List<Pair<Int, Int>>

    val EDGE_COUNT: Int

    /** Edges touching each vertex. */
    val VERTEX_EDGES: List<List<Int>>

    /** Vertices one edge away from each vertex: the distance rule's horizon. */
    val VERTEX_NEIGHBORS: List<List<Int>>

    /** Hexes touching each vertex. */
    val VERTEX_HEXES: List<List<Int>>

    /** Hexes touching each edge: two for interior edges, one on the coast. */
    val EDGE_HEXES: List<List<Int>>

    /** Edges adjacent to each edge (sharing a vertex). */
    val EDGE_NEIGHBORS: List<List<Int>>

    /** Hexes adjacent to each hex, in [NEIGHBOR_STEPS] order. */
    val HEX_NEIGHBORS: List<List<Int>>

    /** The coastal edges (those with only one hex) in ring order. */
    val COASTAL: List<Int>

    /** The nine fixed harbour positions, spread around the coast. */
    val PORT_POSITIONS: List<Int>

    init {
        // Vertices: assign ids in first-seen order over hexes then corners.
        val vertexIds = mutableMapOf<Pair<Int, Int>, Int>()
        val vertexPos = mutableListOf<Pair<Int, Int>>()
        val hexCorners = HEXES.map { hex ->
            val cx = 2 * hex.q + hex.r
            val cy = 3 * hex.r
            CORNER_OFFSETS.map { (dx, dy) ->
                val pos = (cx + dx) to (cy + dy)
                vertexIds.getOrPut(pos) {
                    vertexPos += pos
                    vertexPos.size - 1
                }
            }
        }
        VERTEX_POS = vertexPos
        VERTEX_COUNT = vertexPos.size
        HEX_CORNERS = hexCorners

        // Edges between a hex's consecutive corners, deduplicated by the
        // pair of vertex ids.
        val edgeIds = mutableMapOf<Pair<Int, Int>, Int>()
        val edgeVertices = mutableListOf<Pair<Int, Int>>()
        hexCorners.forEach { corners ->
            for (k in 0..5) {
                val a = corners[k]
                val b = corners[(k + 1) % 6]
                val key = minOf(a, b) to maxOf(a, b)
                edgeIds.getOrPut(key) {
                    edgeVertices += key
                    edgeVertices.size - 1
                }
            }
        }
        EDGE_VERTICES = edgeVertices
        EDGE_COUNT = edgeVertices.size

        val vertexEdges = List(VERTEX_COUNT) { mutableListOf<Int>() }
        val vertexHexes = List(VERTEX_COUNT) { mutableSetOf<Int>() }
        val edgeHexes = List(EDGE_COUNT) { mutableSetOf<Int>() }
        hexCorners.forEachIndexed { h, corners ->
            corners.forEach { v -> vertexHexes[v] += h }
            for (k in 0..5) {
                val a = corners[k]
                val b = corners[(k + 1) % 6]
                val key = minOf(a, b) to maxOf(a, b)
                val e = edgeIds.getValue(key)
                edgeHexes[e] += h
                vertexEdges[a] += e
                vertexEdges[b] += e
            }
        }
        // Distinct: an interior edge is walked once from each of the two hexes
        // it separates, so without this every shared edge would be counted
        // twice and an interior vertex would appear to have six edges.
        VERTEX_EDGES = vertexEdges.map { it.distinct() }
        VERTEX_HEXES = vertexHexes.map { it.sorted() }
        EDGE_HEXES = edgeHexes.map { it.sorted() }
        VERTEX_NEIGHBORS = List(VERTEX_COUNT) { v ->
            VERTEX_EDGES[v].map { otherEnd(it, v) }.distinct().sorted()
        }
        EDGE_NEIGHBORS = List(EDGE_COUNT) { e ->
            val (a, b) = EDGE_VERTICES[e]
            (VERTEX_EDGES[a] + VERTEX_EDGES[b]).distinct().filter { it != e }.sorted()
        }
        HEX_NEIGHBORS = HEXES.map { hex ->
            NEIGHBOR_STEPS.mapNotNull { (dq, dr) ->
                hexIndex[HexCoord(hex.q + dq, hex.r + dr)]
            }
        }

        // The coast in walking order: sort the coastal edges by the angle of
        // their midpoint around the board centre, which is the lattice
        // origin. The board is a hexagon, so this yields one closed ring.
        COASTAL = EDGE_HEXES.withIndex()
            .filter { it.value.size == 1 }
            .map { (e, _) -> e }
            .sortedBy { e -> angleOf(midpoint(e)) }
        // Harbours sit roughly every third or fourth coastal edge, like the
        // physical frame: nine positions, steps summing to the whole ring.
        PORT_POSITIONS = buildList {
            var at = 0
            for (step in listOf(3, 4, 3, 3, 4, 3, 3, 4, 3)) {
                add(COASTAL[at % COASTAL.size])
                at += step
            }
        }.distinct()

        check(HEX_COUNT == 19) { "A Catan island has 19 hexes, found $HEX_COUNT" }
        check(VERTEX_COUNT == 54) { "A Catan island has 54 vertices, found $VERTEX_COUNT" }
        check(EDGE_COUNT == 72) { "A Catan island has 72 edges, found $EDGE_COUNT" }
        check(COASTAL.size == 30) { "The coast has 30 edges, found ${COASTAL.size}" }
        check(PORT_POSITIONS.size == 9) { "Nine harbours, found ${PORT_POSITIONS.size}" }
        check(PORT_POSITIONS.all { EDGE_HEXES[it].size == 1 }) { "Harbours must be coastal" }
    }

    /** The other endpoint of [edge], given one [vertex] on it. */
    fun otherEnd(edge: Int, vertex: Int): Int {
        val (a, b) = EDGE_VERTICES[edge]
        return if (vertex == a) b else a
    }

    /** Lattice position of hex h's centre. */
    fun hexCenter(h: Int): Pair<Int, Int> {
        val hex = HEXES[h]
        return (2 * hex.q + hex.r) to (3 * hex.r)
    }

    /** Whether two hexes share an edge. */
    fun hexesAdjacent(a: Int, b: Int): Boolean = b in HEX_NEIGHBORS[a]

    /** Hex-grid distance between two axial positions. */
    fun hexDistance(q1: Int, r1: Int, q2: Int, r2: Int): Int {
        val dq = q1 - q2
        val dr = r1 - r2
        return maxOf(kotlin.math.abs(dq), kotlin.math.abs(dr), kotlin.math.abs(dq + dr))
    }

    /**
     * How often a number is expected to come up, in thirty-sixths. A 6 or an
     * 8 comes up five times in thirty-six, a 2 or a 12 once.
     */
    fun numberOdds(number: Int): Int = 6 - kotlin.math.abs(7 - number)

    private fun midpoint(edge: Int): Pair<Double, Double> {
        val (a, b) = EDGE_VERTICES[edge]
        val pa = VERTEX_POS[a]
        val pb = VERTEX_POS[b]
        return ((pa.first + pb.first) / 2.0) to ((pa.second + pb.second) / 2.0)
    }

    private fun angleOf(point: Pair<Double, Double>): Double =
        atan2(point.second, point.first)

    // -----------------------------------------------------------------------
    // Island generation
    // -----------------------------------------------------------------------

    /**
     * The island layout for one game: terrain and number per hex, the robber
     * on the desert, and the nine harbours.
     */
    @Serializable
    data class Generated(
        val terrains: List<Terrain>,
        /** 0 where there is no token (the desert). */
        val numbers: List<Int>,
        val robber: Int,
        val ports: List<Port>,
    )

    /** The terrain tile mix: four forests, four pastures, four fields, three hills, three mountains, one desert. */
    private val TERRAIN_TILES: List<Terrain> = listOf(
        Terrain.FOREST, Terrain.FOREST, Terrain.FOREST, Terrain.FOREST,
        Terrain.PASTURE, Terrain.PASTURE, Terrain.PASTURE, Terrain.PASTURE,
        Terrain.FIELDS, Terrain.FIELDS, Terrain.FIELDS, Terrain.FIELDS,
        Terrain.HILLS, Terrain.HILLS, Terrain.HILLS,
        Terrain.MOUNTAINS, Terrain.MOUNTAINS, Terrain.MOUNTAINS,
        Terrain.DESERT,
    )

    /** The 18 number tokens, the two hardest numbers withheld: 7 never appears. */
    private val RED_TOKENS = listOf(6, 6, 8, 8)
    private val OTHER_TOKENS = listOf(2, 3, 3, 4, 4, 5, 5, 9, 9, 10, 10, 11, 11, 12)

    /** Shuffle attempts before falling back to the corner placement for 6s and 8s. */
    private const val RED_ATTEMPTS = 60

    /**
     * Generates the island from [seed].
     *
     * Terrain is shuffled over the hexes, exactly as shuffling the land
     * tiles face down does. Number tokens are shuffled over the land hexes
     * with one repair rule: no two of the red tokens (6 and 8) may sit on
     * adjacent hexes, the balance convention the published game asks for.
     * The robber starts on the desert. Harbour *positions* are fixed (the
     * physical frame is not shuffled); the nine harbour *types* — five
     * 2:1 resource ports and four 3:1 ports — are shuffled onto them.
     *
     * The 6/8 separation is guaranteed, not merely probable: if no shuffled
     * placement separates them (about one shuffle in five does), the red
     * tokens go to four of the six board-corner hexes, which are pairwise
     * non-adjacent, and at most one corner can be desert.
     */
    fun generate(seed: Long): Generated {
        val random = Random(seed)
        val terrains = TERRAIN_TILES.shuffled(random)
        val desert = terrains.indexOf(Terrain.DESERT)
        val land = terrains.indices.filter { it != desert }

        var redHexes: List<Int>? = null
        var attempt = 0
        while (redHexes == null && attempt < RED_ATTEMPTS) {
            val candidate = land.shuffled(random).take(4)
            val separated = candidate.withIndex().all { (i, a) ->
                candidate.drop(i + 1).none { hexesAdjacent(a, it) }
            }
            if (separated) redHexes = candidate
            attempt++
        }
        val reds = redHexes ?: CORNER_HEXES
            .mapNotNull { hexIndex[it] }
            .filter { it != desert }
            .shuffled(random)
            .take(4)

        val numbers = IntArray(HEX_COUNT)
        RED_TOKENS.forEachIndexed { i, token -> numbers[reds[i]] = token }
        val rest = land.filter { it !in reds }.shuffled(random)
        OTHER_TOKENS.forEachIndexed { i, token -> numbers[rest[i]] = token }

        val portTypes = (
            listOf(
                Resource.LUMBER, Resource.BRICK, Resource.WOOL, Resource.GRAIN, Resource.ORE,
            ) + List(4) { null }
            ).shuffled(random)
        val ports = PORT_POSITIONS.mapIndexed { i, edge ->
            val resource = portTypes[i]
            if (resource == null) Port(edge, null, 3) else Port(edge, resource, 2)
        }

        return Generated(terrains, numbers.toList(), desert, ports)
    }
}
