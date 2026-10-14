package org.prolibertate.games.game.catan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatanBoardTest {

    // -- Geometry -----------------------------------------------------------

    @Test
    fun `the island has 19 hexes, 54 vertices, 72 edges and 30 coastal edges`() {
        assertEquals(19, CatanBoard.HEX_COUNT)
        assertEquals(54, CatanBoard.VERTEX_COUNT)
        assertEquals(72, CatanBoard.EDGE_COUNT)
        assertEquals("the coast is one ring of 30 edges", 30, CatanBoard.COASTAL.size)
        assertEquals("nine harbour positions", 9, CatanBoard.PORT_POSITIONS.size)
    }

    @Test
    fun `every hex has six distinct corners and every edge two distinct ends`() {
        for (h in 0 until CatanBoard.HEX_COUNT) {
            assertEquals("hex $h", 6, CatanBoard.HEX_CORNERS[h].size)
            assertEquals("hex $h repeats a corner", 6, CatanBoard.HEX_CORNERS[h].distinct().size)
        }
        CatanBoard.EDGE_VERTICES.forEach { (a, b) -> assertTrue("edge loops on itself", a != b) }
    }

    @Test
    fun `two vertices never share a lattice position`() {
        assertEquals(CatanBoard.VERTEX_COUNT, CatanBoard.VERTEX_POS.distinct().size)
        assertEquals(CatanBoard.HEX_COUNT, (0 until CatanBoard.HEX_COUNT)
            .map { CatanBoard.hexCenter(it) }
            .distinct().size)
    }

    @Test
    fun `adjacent hexes share exactly two vertices and one edge`() {
        for (h in 0 until CatanBoard.HEX_COUNT) {
            for (n in CatanBoard.HEX_NEIGHBORS[h]) {
                val shared = CatanBoard.HEX_CORNERS[h].toSet()
                    .intersect(CatanBoard.HEX_CORNERS[n].toSet())
                assertEquals("hexes $h and $n", 2, shared.size)
                val sharedEdge = CatanBoard.EDGE_HEXES.indices.count { e ->
                    CatanBoard.EDGE_HEXES[e].containsAll(listOf(h, n))
                }
                assertEquals("hexes $h and $n", 1, sharedEdge)
            }
        }
    }

    @Test
    fun `vertices have two or three edges, each to a distinct neighbour`() {
        for (v in 0 until CatanBoard.VERTEX_COUNT) {
            assertTrue("vertex $v", CatanBoard.VERTEX_EDGES[v].size in 2..3)
            assertEquals("vertex $v", CatanBoard.VERTEX_EDGES[v].size, CatanBoard.VERTEX_NEIGHBORS[v].size)
            CatanBoard.VERTEX_NEIGHBORS[v].forEach { n ->
                assertTrue(
                    "vertices $v and $n are not joined by an edge",
                    CatanBoard.VERTEX_EDGES[v].any { CatanBoard.otherEnd(it, v) == n },
                )
            }
        }
    }

    @Test
    fun `interior edges touch two hexes and coastal edges one`() {
        CatanBoard.EDGE_HEXES.forEach { hexes -> assertTrue(hexes.size in 1..2) }
        // Nineteen hexes times six edges each, counted per side: 114.
        assertEquals(114, CatanBoard.EDGE_HEXES.sumOf { it.size })
        val coastal = CatanBoard.EDGE_HEXES.indices.filter { CatanBoard.EDGE_HEXES[it].size == 1 }
        assertEquals(CatanBoard.COASTAL.toSet(), coastal.toSet())
    }

    @Test
    fun `the coast is one closed ring and the harbours are spread along it`() {
        CatanBoard.COASTAL.forEachIndexed { i, e ->
            val next = CatanBoard.COASTAL[(i + 1) % CatanBoard.COASTAL.size]
            val shared = ends(e).intersect(ends(next))
            assertTrue("coastal edges $e and $next are not consecutive", shared.isNotEmpty())
        }

        assertEquals(9, CatanBoard.PORT_POSITIONS.distinct().size)
        assertTrue(CatanBoard.PORT_POSITIONS.all { it in CatanBoard.COASTAL })
        val ringSpots = CatanBoard.PORT_POSITIONS.map { CatanBoard.COASTAL.indexOf(it) }.sorted()
        val gaps = ringSpots.zipWithNext { a, b -> b - a } +
            (CatanBoard.COASTAL.size - ringSpots.last() + ringSpots.first())
        assertTrue("harbours sit closer than three edges apart: $gaps", gaps.all { it >= 3 })
    }

    @Test
    fun `token odds follow the dice`() {
        assertEquals(5, CatanBoard.numberOdds(6))
        assertEquals(5, CatanBoard.numberOdds(8))
        assertEquals(1, CatanBoard.numberOdds(2))
        assertEquals(1, CatanBoard.numberOdds(12))
        assertEquals(36, (2..12).sumOf { CatanBoard.numberOdds(it) })
    }

    // -- Island generation --------------------------------------------------

    private val terrainCounts = mapOf(
        Terrain.FOREST to 4,
        Terrain.PASTURE to 4,
        Terrain.FIELDS to 4,
        Terrain.HILLS to 3,
        Terrain.MOUNTAINS to 3,
        Terrain.DESERT to 1,
    )

    /** The 18 number tokens dealt to the land, the seven withheld. */
    private val tokens = listOf(6, 6, 8, 8, 2, 3, 3, 4, 4, 5, 5, 9, 9, 10, 10, 11, 11, 12)

    @Test
    fun `every seed deals the fixed terrain mix`() {
        for (seed in 1L..500L) {
            val island = CatanBoard.generate(seed)
            assertEquals("seed $seed", 19, island.terrains.size)
            terrainCounts.forEach { (terrain, n) ->
                assertEquals("seed $seed $terrain", n, island.terrains.count { it == terrain })
            }
        }
    }

    @Test
    fun `every seed deals the full token set and the desert stays bare`() {
        for (seed in 1L..500L) {
            val island = CatanBoard.generate(seed)
            val dealt = island.numbers.filter { it > 0 }
            assertEquals("seed $seed", 18, dealt.size)
            assertEquals("seed $seed", tokens.sorted(), dealt.sorted())
            assertEquals("seed $seed: the desert bears no token", 0, island.numbers[island.robber])
            assertEquals(
                "seed $seed: the robber does not start on the desert",
                island.terrains.indexOf(Terrain.DESERT),
                island.robber,
            )
        }
    }

    @Test
    fun `no seed puts two red tokens on adjacent hexes`() {
        for (seed in 1L..500L) {
            val island = CatanBoard.generate(seed)
            val red = island.numbers.withIndex()
                .filter { it.value == 6 || it.value == 8 }
                .map { it.index }
            assertEquals("seed $seed", 4, red.size)
            for (i in red.indices) {
                for (j in i + 1 until red.size) {
                    assertTrue(
                        "seed $seed: red hexes ${red[i]} and ${red[j]} touch",
                        !CatanBoard.hexesAdjacent(red[i], red[j]),
                    )
                }
            }
        }
    }

    @Test
    fun `every seed spreads nine harbours, five special and four generic`() {
        for (seed in 1L..500L) {
            val island = CatanBoard.generate(seed)
            assertEquals("seed $seed", 9, island.ports.size)
            assertEquals("seed $seed", 5, island.ports.count { it.resource != null })
            assertEquals("seed $seed", 4, island.ports.count { it.resource == null })
            assertTrue("seed $seed", island.ports.all { port ->
                port.ratio == if (port.resource == null) 3 else 2
            })
            assertEquals(
                "seed $seed: every resource has its own harbour",
                Resource.entries,
                island.ports.mapNotNull { it.resource }.sorted(),
            )
            assertEquals("seed $seed", 9, island.ports.map { it.edge }.distinct().size)
            assertTrue("seed $seed", island.ports.all { it.edge in CatanBoard.COASTAL })
        }
    }

    @Test
    fun `the same seed builds the same island`() {
        for (seed in listOf(0L, 7L, 42L, 99L, -1L)) {
            assertEquals("seed $seed", CatanBoard.generate(seed), CatanBoard.generate(seed))
        }
    }

    /** The two vertices of [edge], as a set. */
    private fun ends(edge: Int): Set<Int> {
        val (a, b) = CatanBoard.EDGE_VERTICES[edge]
        return setOf(a, b)
    }
}
