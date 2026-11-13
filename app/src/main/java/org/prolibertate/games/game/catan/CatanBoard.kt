package org.prolibertate.games.game.catan

import kotlinx.serialization.Serializable
import kotlin.math.atan2
import kotlin.random.Random

/**
 * The geometry of one board: its hexes, the shared vertices and edges between
 * them, and which hexes are land.
 *
 * Everything is derived once, deterministically, from axial coordinates —
 * there is no randomness and no state here; the layout of a particular
 * game (which terrain and number sits on which hex) is generated elsewhere
 * ([CatanBoard.generate], [SeaBoards.generate]), and the live state lives in
 * [CatanState].
 *
 * Coordinates: hexes are addressed axially ((q, r), pointy-top). Every
 * position is kept on an exact integer lattice so vertices shared by
 * neighbouring hexes are recognised by position instead of by floating
 * point: the centre of hex (q, r) is at lattice point (2q + r, 3r), and its
 * six corners follow the offsets in [CORNER_OFFSETS]. Vertex positions are
 * in half-units of the hex grid; rendering scales and flips them (lattice
 * +Y is toward the top of the board).
 *
 * The standard island ([CatanBoard.base]) is the 19-hex hexagon. A Seafarers
 * map is a larger frame whose hexes are mostly sea; [land] says which.
 */
class Topology(
    /** Every hex of the frame, land and sea alike. */
    val HEXES: List<HexCoord>,
    /** Whether each hex is land. The base island is all land; Seafarers maps are mostly sea. */
    val land: List<Boolean> = List(HEXES.size) { true },
    /** The standard 19-hex island: checks its counts and uses the fixed nine-harbour frame. */
    private val standardFrame: Boolean = false,
    /** Harbours wanted on a non-standard map. */
    harbours: Int = 0,
) {

    val HEX_COUNT: Int = HEXES.size

    val hexIndex: Map<HexCoord, Int> = HEXES.withIndex().associate { (i, hex) -> hex to i }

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

    /** The harbour positions: nine on the standard frame. */
    val PORT_POSITIONS: List<Int>

    // --- Land and sea (all land on the standard island) --------------------

    /** A settlement may stand here: at least one of its hexes is land. */
    val vertexLand: List<Boolean>

    /** A road may lie here: at least one of its hexes is land. */
    val edgeLand: List<Boolean>

    /** A ship may sail here: at least one of its hexes is sea. */
    val edgeSea: List<Boolean>

    /** Which island each hex is on (a connected group of land hexes), or -1 for sea. */
    val islandOf: List<Int>

    val islandCount: Int

    /** Which island each vertex touches, or -1 for open water. */
    val vertexIsland: List<Int>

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
        // origin. The standard board is a hexagon, so this yields one closed ring.
        COASTAL = EDGE_HEXES.withIndex()
            .filter { it.value.size == 1 }
            .map { (e, _) -> e }
            .sortedBy { e -> angleOf(midpoint(e)) }

        vertexLand = List(VERTEX_COUNT) { v -> VERTEX_HEXES[v].any { land[it] } }
        edgeLand = List(EDGE_COUNT) { e -> EDGE_HEXES[e].any { land[it] } }
        edgeSea = List(EDGE_COUNT) { e -> EDGE_HEXES[e].any { !land[it] } }

        // Islands: connected groups of land hexes.
        val island = IntArray(HEX_COUNT) { -1 }
        var islands = 0
        for (h in 0 until HEX_COUNT) {
            if (!land[h] || island[h] != -1) continue
            val stack = ArrayDeque(listOf(h))
            island[h] = islands
            while (stack.isNotEmpty()) {
                val at = stack.removeLast()
                for (n in HEX_NEIGHBORS[at]) {
                    if (land[n] && island[n] == -1) {
                        island[n] = islands
                        stack.addLast(n)
                    }
                }
            }
            islands++
        }
        islandOf = island.toList()
        islandCount = islands
        vertexIsland = List(VERTEX_COUNT) { v ->
            VERTEX_HEXES[v].firstOrNull { land[it] }?.let { island[it] } ?: -1
        }

        PORT_POSITIONS = if (standardFrame) {
            // Harbours sit roughly every third or fourth coastal edge, like the
            // physical frame: nine positions, steps summing to the whole ring.
            buildList {
                var at = 0
                for (step in listOf(3, 4, 3, 3, 4, 3, 3, 4, 3)) {
                    add(COASTAL[at % COASTAL.size])
                    at += step
                }
            }.distinct()
        } else {
            seaPorts(harbours)
        }

        if (standardFrame) {
            check(HEX_COUNT == 19) { "A Catan island has 19 hexes, found $HEX_COUNT" }
            check(VERTEX_COUNT == 54) { "A Catan island has 54 vertices, found $VERTEX_COUNT" }
            check(EDGE_COUNT == 72) { "A Catan island has 72 edges, found $EDGE_COUNT" }
            check(COASTAL.size == 30) { "The coast has 30 edges, found ${COASTAL.size}" }
            check(PORT_POSITIONS.size == 9) { "Nine harbours, found ${PORT_POSITIONS.size}" }
            check(PORT_POSITIONS.all { EDGE_HEXES[it].size == 1 }) { "Harbours must be coastal" }
        }
    }

    /**
     * Harbour sites on a map with islands: edges where land meets sea, taken
     * round the map by angle about the land's centre, [count] of them as evenly
     * spaced as the coast allows, never two sharing a corner.
     */
    private fun seaPorts(count: Int): List<Int> {
        if (count <= 0) return emptyList()
        val shore = (0 until EDGE_COUNT).filter { e ->
            EDGE_HEXES[e].size == 2 && EDGE_HEXES[e].any { land[it] } && EDGE_HEXES[e].any { !land[it] }
        }
        if (shore.isEmpty()) return emptyList()
        val landCentre = HEXES.indices.filter { land[it] }.let { hs ->
            val pts = hs.map { hexCenter(it) }
            (pts.sumOf { it.first } / pts.size.toDouble()) to (pts.sumOf { it.second } / pts.size.toDouble())
        }
        val ring = shore.sortedBy { e ->
            val m = midpoint(e)
            atan2(m.second - landCentre.second, m.first - landCentre.first)
        }
        val picked = mutableListOf<Int>()
        val used = mutableSetOf<Int>()
        val step = ring.size.toDouble() / count
        for (i in 0 until count) {
            val start = (i * step).toInt()
            // The first edge at or after the ideal spot whose corners are free.
            val e = (0 until ring.size).map { ring[(start + it) % ring.size] }.firstOrNull { cand ->
                val (a, b) = EDGE_VERTICES[cand]
                a !in used && b !in used && cand !in picked
            } ?: continue
            picked += e
            val (a, b) = EDGE_VERTICES[e]
            used += a
            used += b
        }
        return picked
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

    /** Lattice extent of the whole frame: min x, max x, min y, max y. */
    val lattice: IntArray by lazy {
        intArrayOf(
            VERTEX_POS.minOf { it.first }, VERTEX_POS.maxOf { it.first },
            VERTEX_POS.minOf { it.second }, VERTEX_POS.maxOf { it.second },
        )
    }

    private fun midpoint(edge: Int): Pair<Double, Double> {
        val (a, b) = EDGE_VERTICES[edge]
        val pa = VERTEX_POS[a]
        val pb = VERTEX_POS[b]
        return ((pa.first + pb.first) / 2.0) to ((pa.second + pb.second) / 2.0)
    }

    private fun angleOf(point: Pair<Double, Double>): Double =
        atan2(point.second, point.first)

    companion object {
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
    }
}

/**
 * The standard island: the 19 hexes, the 54 shared vertices, the 72 shared
 * edges, the coast and the nine harbour positions. Every table below is the
 * standard frame's [Topology]; the rules read the topology of the *state* they
 * are working on ([CatanState.topo]), which is this one in every game but Seafarers.
 */
object CatanBoard {

    /** The standard island's geometry. */
    val base: Topology = Topology(
        HEXES = buildList {
            for (r in -2..2) {
                for (q in -2..2) {
                    if (Topology.hexDistance(q, r, 0, 0) <= 2) add(HexCoord(q, r))
                }
            }
        },
        standardFrame = true,
    )

    val HEXES: List<HexCoord> get() = base.HEXES
    val HEX_COUNT: Int get() = base.HEX_COUNT
    val hexIndex: Map<HexCoord, Int> get() = base.hexIndex
    val VERTEX_POS: List<Pair<Int, Int>> get() = base.VERTEX_POS
    val VERTEX_COUNT: Int get() = base.VERTEX_COUNT
    val HEX_CORNERS: List<List<Int>> get() = base.HEX_CORNERS
    val EDGE_VERTICES: List<Pair<Int, Int>> get() = base.EDGE_VERTICES
    val EDGE_COUNT: Int get() = base.EDGE_COUNT
    val VERTEX_EDGES: List<List<Int>> get() = base.VERTEX_EDGES
    val VERTEX_NEIGHBORS: List<List<Int>> get() = base.VERTEX_NEIGHBORS
    val VERTEX_HEXES: List<List<Int>> get() = base.VERTEX_HEXES
    val EDGE_HEXES: List<List<Int>> get() = base.EDGE_HEXES
    val EDGE_NEIGHBORS: List<List<Int>> get() = base.EDGE_NEIGHBORS
    val HEX_NEIGHBORS: List<List<Int>> get() = base.HEX_NEIGHBORS
    val COASTAL: List<Int> get() = base.COASTAL
    val PORT_POSITIONS: List<Int> get() = base.PORT_POSITIONS

    fun otherEnd(edge: Int, vertex: Int): Int = base.otherEnd(edge, vertex)
    fun hexCenter(h: Int): Pair<Int, Int> = base.hexCenter(h)
    fun hexesAdjacent(a: Int, b: Int): Boolean = base.hexesAdjacent(a, b)
    fun hexDistance(q1: Int, r1: Int, q2: Int, r2: Int): Int = Topology.hexDistance(q1, r1, q2, r2)
    fun numberOdds(number: Int): Int = Topology.numberOdds(number)

    /** The six board-corner hexes: pairwise non-adjacent by construction. */
    private val CORNER_HEXES = listOf(
        HexCoord(2, 0), HexCoord(0, 2), HexCoord(-2, 2),
        HexCoord(-2, 0), HexCoord(0, -2), HexCoord(2, -2),
    )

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
    /** The seed of the First Island scenario's fixed layout. */
    const val FIRST_ISLAND_SEED = 1L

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
