package org.prolibertate.games.game.starfarers

import kotlin.random.Random

/**
 * Generates the Starfarers of Katan galaxy graph.
 *
 * Layout (normalized 2D coordinates, y=0 top / y=1 bottom):
 * - Top row (y ~ 0.12): 4 Alien Civilization Outposts (Green Folk, Merchants, Scientists, Diplomats).
 * - Upper deep-space band (y ~ 0.30..0.44): 3 deep-space planetary systems (3 planets each).
 * - Lower deep-space band (y ~ 0.52..0.66): 3 deep-space planetary systems (3 planets each).
 * - Bottom row (y ~ 0.86): 4 Home Systems ("Catanian Colonies", α/β/γ/δ, 3 planets each).
 *
 * Space lanes connect every Home System northward through relay junctions into the
 * deep-space clusters, across east-west corridors, and directly to all 4 Alien Outposts.
 * Every outpost and planetary system is guaranteed reachable from every home system.
 */
object StarfarersBoard {

    /** Generated board together with starting piece placements and reserve discs. */
    data class GeneratedBoard(
        val board: SfBoardState,
        val homeStartingColonies: List<List<Int>>, // per seat 0..3: 2 colony site node IDs
        val homeStartingSpaceports: List<Int>,     // per seat 0..3: 1 spaceport site node ID
        val homeStartingShipSpawns: List<Int>,     // per seat 0..3: 1 adjacent launch node ID
        val reserveDiscs: List<Int>,               // 5 reserve number discs
    )

    private data class SystemSpec(
        val name: String,
        val greek: String,
        val cx: Float,
        val cy: Float,
        val gx: Int,
        val gy: Int,
        val resources: List<SfResource>,
        val numbers: List<Int>,
    )

    private val HOME_SPECS = listOf(
        SystemSpec(
            name = "Alpha Sector", greek = "α", cx = 0.15f, cy = 0.86f, gx = 15, gy = 86,
            resources = listOf(SfResource.FUEL, SfResource.ORE, SfResource.CARBON),
            numbers = listOf(6, 5, 9),
        ),
        SystemSpec(
            name = "Beta Sector", greek = "β", cx = 0.38f, cy = 0.86f, gx = 38, gy = 86,
            resources = listOf(SfResource.FOOD, SfResource.FUEL, SfResource.GOODS),
            numbers = listOf(8, 4, 10),
        ),
        SystemSpec(
            name = "Gamma Sector", greek = "γ", cx = 0.62f, cy = 0.86f, gx = 62, gy = 86,
            resources = listOf(SfResource.CARBON, SfResource.FOOD, SfResource.ORE),
            numbers = listOf(6, 9, 4),
        ),
        SystemSpec(
            name = "Delta Sector", greek = "δ", cx = 0.85f, cy = 0.86f, gx = 85, gy = 86,
            resources = listOf(SfResource.ORE, SfResource.GOODS, SfResource.FUEL),
            numbers = listOf(8, 5, 10),
        ),
    )

    private val DEEP_SPECS = listOf(
        // Mid-south band (3 clusters of 3 planets = 9 planets)
        SystemSpec(
            name = "Cygnus Reach", greek = "", cx = 0.21f, cy = 0.60f, gx = 21, gy = 60,
            resources = listOf(SfResource.ORE, SfResource.GOODS, SfResource.FOOD),
            numbers = listOf(),
        ),
        SystemSpec(
            name = "Lyra Drift", greek = "", cx = 0.50f, cy = 0.60f, gx = 50, gy = 60,
            resources = listOf(SfResource.FUEL, SfResource.CARBON, SfResource.GOODS),
            numbers = listOf(),
        ),
        SystemSpec(
            name = "Aquila Belt", greek = "", cx = 0.79f, cy = 0.60f, gx = 79, gy = 60,
            resources = listOf(SfResource.CARBON, SfResource.FUEL, SfResource.ORE),
            numbers = listOf(),
        ),
        // Mid-north band (3 clusters of 3 planets = 9 planets)
        SystemSpec(
            name = "Draco Rim", greek = "", cx = 0.21f, cy = 0.35f, gx = 21, gy = 35,
            resources = listOf(SfResource.FOOD, SfResource.GOODS, SfResource.CARBON),
            numbers = listOf(),
        ),
        SystemSpec(
            name = "Vega Frontier", greek = "", cx = 0.50f, cy = 0.35f, gx = 50, gy = 35,
            resources = listOf(SfResource.GOODS, SfResource.ORE, SfResource.FUEL),
            numbers = listOf(),
        ),
        SystemSpec(
            name = "Orion Nebula", greek = "", cx = 0.79f, cy = 0.35f, gx = 79, gy = 35,
            resources = listOf(SfResource.FOOD, SfResource.ORE, SfResource.GOODS),
            numbers = listOf(),
        ),
    )

    private val OUTPOST_SPECS = listOf(
        Triple(AlienCiv.GREEN_FOLK, 0.16f to 0.12f, 16 to 12),
        Triple(AlienCiv.MERCHANTS, 0.39f to 0.12f, 39 to 12),
        Triple(AlienCiv.SCIENTISTS, 0.61f to 0.12f, 61 to 12),
        Triple(AlienCiv.DIPLOMATS, 0.84f to 0.12f, 84 to 12),
    )

    /** 13 normal deep-space number discs (plus 3 Pirate Bases + 2 Ice Planets = 18 total). */
    private val DEEP_NORMAL_NUMBERS = listOf(3, 4, 4, 5, 5, 6, 8, 9, 9, 10, 10, 11, 12)

    /** 5 reserve number discs placed on cleared Pirate Bases / Ice Planets. */
    private val RESERVE_NUMBERS = listOf(4, 5, 6, 8, 9)

    /** Pirate Base Cannon thresholds (3 tokens). */
    private val PIRATE_THRESHOLDS = listOf(3, 4, 5)

    /** Ice Planet Freight Pod thresholds (2 tokens). */
    private val ICE_THRESHOLDS = listOf(2, 3)

    /** Builds the galaxy graph deterministically from [seed] and [variableBoard]. */
    fun generate(seed: Long, variableBoard: Boolean): GeneratedBoard {
        val rng = Random(seed xor 0x5A3F19L)
        val nodes = ArrayList<SfNode>()
        val edges = ArrayList<Pair<Int, Int>>()
        val systems = ArrayList<SfSystem>()
        val planets = ArrayList<SfPlanet>()
        val outposts = ArrayList<SfOutpost>()

        fun addNode(gx: Int, gy: Int, x: Float, y: Float, kind: NodeKind, systemId: Int = -1, civ: AlienCiv? = null, label: String = ""): Int {
            val id = nodes.size
            nodes.add(SfNode(id, gx, gy, x, y, kind, systemId, civ, label))
            return id
        }

        fun connect(a: Int, b: Int) {
            if (a == b) return
            val edge = if (a < b) a to b else b to a
            if (edge !in edges) edges.add(edge)
        }

        // Order of home systems (variable shuffles Greek letters/positions).
        val homeOrder = if (variableBoard) HOME_SPECS.indices.shuffled(rng) else HOME_SPECS.indices.toList()
        val homeStartingColonies = ArrayList<List<Int>>(4)
        val homeStartingSpaceports = ArrayList<Int>(4)
        val homeLaunchNodes = ArrayList<Int>(4)
        val homeNorthSites = IntArray(4)
        val homeLeftSites = IntArray(4)
        val homeRightSites = IntArray(4)

        // 1. Build 4 Home Systems.
        // Official 2019 Starfarers geometry: 3 planets sit in an inverted triangle
        // (top-left, top-right, bottom) and the 3 colony sites sit BETWEEN each pair
        // of planets (top, bottom-left, bottom-right) so every colony touches 2 worlds.
        val planetOffsets = listOf(
            -0.0398f to -0.023f,  // p0: top-left (-150 deg, r=0.046)
            0.0398f to -0.023f,   // p1: top-right (-30 deg, r=0.046)
            0.0f to 0.046f,       // p2: bottom (90 deg, r=0.046)
        )
        val siteOffsets = listOf(
            Triple(0.0f, -0.052f, 0 to -5),       // s0: top (between p0 & p1) — starting Spaceport
            Triple(-0.045f, 0.026f, -5 to 3),     // s1: bottom-left (between p0 & p2) — Colony 1
            Triple(0.045f, 0.026f, 5 to 3),       // s2: bottom-right (between p1 & p2) — Colony 2
        )
        val planetAdjSites = listOf(
            listOf(0, 1), // p0 touches s0 (top) and s1 (bottom-left)
            listOf(0, 2), // p1 touches s0 (top) and s2 (bottom-right)
            listOf(1, 2), // p2 touches s1 (bottom-left) and s2 (bottom-right)
        )

        for (slot in 0 until 4) {
            val spec = HOME_SPECS[slot]
            val template = HOME_SPECS[homeOrder[slot]]
            val sysId = systems.size
            val planetIds = ArrayList<Int>(3)

            val siteNodes = IntArray(3)
            for (i in 0 until 3) {
                val (dx, dy, g) = siteOffsets[i]
                val nx = (spec.cx + dx).coerceIn(0.04f, 0.96f)
                val ny = (spec.cy + dy).coerceIn(0.04f, 0.96f)
                siteNodes[i] = addNode(
                    gx = spec.gx + g.first,
                    gy = spec.gy + g.second,
                    x = nx,
                    y = ny,
                    kind = NodeKind.HOME_SITE,
                    systemId = sysId,
                    label = "${template.greek}${i + 1}",
                )
            }
            for (i in 0 until 3) {
                val (pdx, pdy) = planetOffsets[i]
                val px = (spec.cx + pdx).coerceIn(0.04f, 0.96f)
                val py = (spec.cy + pdy).coerceIn(0.04f, 0.96f)
                val adjSites = planetAdjSites[i].map { siteNodes[it] }
                val pId = planets.size
                planets.add(
                    SfPlanet(
                        id = pId,
                        systemId = sysId,
                        siteNodeId = adjSites.first(),
                        resource = template.resources[i],
                        cx = px,
                        cy = py,
                        faceDown = false,
                        tokenKind = PlanetTokenKind.NUMBER,
                        number = template.numbers[i],
                        adjacentSiteNodeIds = adjSites,
                    ),
                )
                planetIds.add(pId)
            }
            connect(siteNodes[0], siteNodes[1])
            connect(siteNodes[0], siteNodes[2])
            connect(siteNodes[1], siteNodes[2])
            systems.add(
                SfSystem(
                    id = sysId,
                    kind = SystemKind.HOME,
                    name = template.name,
                    greek = template.greek,
                    cx = spec.cx,
                    cy = spec.cy,
                    planetIds = planetIds,
                    siteNodeIds = siteNodes.toList(),
                ),
            )
            homeNorthSites[slot] = siteNodes[0]
            homeLeftSites[slot] = siteNodes[1]
            homeRightSites[slot] = siteNodes[2]
            homeStartingColonies.add(listOf(siteNodes[1], siteNodes[2]))
            homeStartingSpaceports.add(siteNodes[0])
        }

        // 2. South relay lane (y ~ 0.74) — 4 launch nodes above homes + 3 mid-gap connectors
        val southLaunch = IntArray(4) { i ->
            val sx = HOME_SPECS[i].cx
            val gx = HOME_SPECS[i].gx
            val nId = addNode(gx, 74, sx, 0.74f, NodeKind.SPACE)
            connect(homeNorthSites[i], nId)
            homeLaunchNodes.add(nId)
            nId
        }
        val southGap = IntArray(3) { i ->
            val x = (HOME_SPECS[i].cx + HOME_SPECS[i + 1].cx) / 2f
            val gx = (HOME_SPECS[i].gx + HOME_SPECS[i + 1].gx) / 2
            val nId = addNode(gx, 73, x, 0.73f, NodeKind.SPACE)
            connect(southLaunch[i], nId)
            connect(nId, southLaunch[i + 1])
            nId
        }

        // Prepare face-down deep-space exploration pool (13 normal + 3 Pirate + 2 Ice = 18)
        data class DeepSlot(val kind: PlanetTokenKind, val num: Int, val threshold: Int)
        val deepPool = ArrayList<DeepSlot>(18)
        val normalNums = if (variableBoard) DEEP_NORMAL_NUMBERS.shuffled(rng) else DEEP_NORMAL_NUMBERS
        for (n in normalNums) deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, n, 0))
        val pThresh = if (variableBoard) PIRATE_THRESHOLDS.shuffled(rng) else PIRATE_THRESHOLDS
        for (t in pThresh) deepPool.add(DeepSlot(PlanetTokenKind.PIRATE_BASE, 0, t))
        val iThresh = if (variableBoard) ICE_THRESHOLDS.shuffled(rng) else ICE_THRESHOLDS
        for (t in iThresh) deepPool.add(DeepSlot(PlanetTokenKind.ICE_PLANET, 0, t))
        if (variableBoard) deepPool.shuffle(rng) else {
            // Fixed layout: distribute pirate bases and ice planets across distinct clusters.
            deepPool.clear()
            // Cluster 0 (Cygnus): normal, normal, normal
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 5, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 9, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 4, 0))
            // Cluster 1 (Lyra): normal, pirate(3), normal
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 6, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.PIRATE_BASE, 0, 3))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 10, 0))
            // Cluster 2 (Aquila): ice(2), normal, normal
            deepPool.add(DeepSlot(PlanetTokenKind.ICE_PLANET, 0, 2))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 8, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 3, 0))
            // Cluster 3 (Draco): normal, pirate(4), normal
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 10, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.PIRATE_BASE, 0, 4))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 5, 0))
            // Cluster 4 (Vega): normal, normal, ice(3)
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 4, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 11, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.ICE_PLANET, 0, 3))
            // Cluster 5 (Orion): pirate(5), normal, normal
            deepPool.add(DeepSlot(PlanetTokenKind.PIRATE_BASE, 0, 5))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 9, 0))
            deepPool.add(DeepSlot(PlanetTokenKind.NUMBER, 12, 0))
        }

        // 3. Build 6 Deep-Space Planetary Systems (2 rows × 3 clusters).
        // Each system places 3 planets and 3 colony sites BETWEEN them (site 0 = top,
        // site 1 = bottom-left, site 2 = bottom-right).
        val deepNodes = ArrayList<IntArray>(6)
        var poolIdx = 0
        for (cIdx in DEEP_SPECS.indices) {
            val spec = DEEP_SPECS[cIdx]
            val resOrder = if (variableBoard) spec.resources.shuffled(rng) else spec.resources
            val sysId = systems.size
            val planetIds = ArrayList<Int>(3)
            val siteNodes = IntArray(3)
            for (i in 0 until 3) {
                val (dx, dy, g) = siteOffsets[i]
                val nx = (spec.cx + dx).coerceIn(0.05f, 0.95f)
                val ny = (spec.cy + dy).coerceIn(0.05f, 0.95f)
                siteNodes[i] = addNode(
                    gx = spec.gx + g.first,
                    gy = spec.gy + g.second,
                    x = nx,
                    y = ny,
                    kind = NodeKind.PLANET_SITE,
                    systemId = sysId,
                )
            }
            for (i in 0 until 3) {
                val (pdx, pdy) = planetOffsets[i]
                val px = (spec.cx + pdx).coerceIn(0.05f, 0.95f)
                val py = (spec.cy + pdy).coerceIn(0.05f, 0.95f)
                val adjSites = planetAdjSites[i].map { siteNodes[it] }
                val slot = deepPool[poolIdx++]
                val pId = planets.size
                planets.add(
                    SfPlanet(
                        id = pId,
                        systemId = sysId,
                        siteNodeId = adjSites.first(),
                        resource = resOrder[i],
                        cx = px,
                        cy = py,
                        faceDown = true,
                        tokenKind = PlanetTokenKind.FACE_DOWN,
                        number = 0,
                        hiddenTrigger = slot.kind,
                        hiddenNumber = slot.num,
                        challengeThreshold = slot.threshold,
                        adjacentSiteNodeIds = adjSites,
                    ),
                )
                planetIds.add(pId)
            }
            connect(siteNodes[0], siteNodes[1])
            connect(siteNodes[0], siteNodes[2])
            connect(siteNodes[1], siteNodes[2])
            systems.add(
                SfSystem(
                    id = sysId,
                    kind = SystemKind.DEEP_SPACE,
                    name = spec.name,
                    cx = spec.cx,
                    cy = spec.cy,
                    planetIds = planetIds,
                    siteNodeIds = siteNodes.toList(),
                ),
            )
            // Keep index order [bottom-left, bottom-right, top] for lane wiring below.
            deepNodes.add(intArrayOf(siteNodes[1], siteNodes[2], siteNodes[0]))
        }

        // Connect south relay to mid-south clusters (0, 1, 2)
        connect(southLaunch[0], deepNodes[0][0])
        connect(southGap[0], deepNodes[0][1])
        connect(southLaunch[1], deepNodes[0][1])
        connect(southLaunch[1], deepNodes[1][0])
        connect(southGap[1], deepNodes[1][0])
        connect(southGap[1], deepNodes[1][1])
        connect(southLaunch[2], deepNodes[1][1])
        connect(southLaunch[2], deepNodes[2][0])
        connect(southGap[2], deepNodes[2][0])
        connect(southLaunch[3], deepNodes[2][1])

        // 4. Mid-galaxy corridor (y ~ 0.48) bridging mid-south (0,1,2) and mid-north (3,4,5)
        val midRelay = listOf(
            addNode(21, 48, 0.21f, 0.48f, NodeKind.SPACE),
            addNode(36, 48, 0.36f, 0.48f, NodeKind.SPACE),
            addNode(50, 48, 0.50f, 0.48f, NodeKind.SPACE),
            addNode(64, 48, 0.64f, 0.48f, NodeKind.SPACE),
            addNode(79, 48, 0.79f, 0.48f, NodeKind.SPACE),
        )
        for (i in 0 until midRelay.size - 1) connect(midRelay[i], midRelay[i + 1])

        // Connect mid-south apexes to mid relay
        connect(deepNodes[0][2], midRelay[0])
        connect(deepNodes[0][2], midRelay[1])
        connect(deepNodes[1][2], midRelay[1])
        connect(deepNodes[1][2], midRelay[2])
        connect(deepNodes[1][2], midRelay[3])
        connect(deepNodes[2][2], midRelay[3])
        connect(deepNodes[2][2], midRelay[4])

        // Connect mid relay to mid-north bases
        connect(midRelay[0], deepNodes[3][0])
        connect(midRelay[1], deepNodes[3][1])
        connect(midRelay[1], deepNodes[4][0])
        connect(midRelay[2], deepNodes[4][0])
        connect(midRelay[2], deepNodes[4][1])
        connect(midRelay[3], deepNodes[4][1])
        connect(midRelay[3], deepNodes[5][0])
        connect(midRelay[4], deepNodes[5][1])

        // East-west outer rim bypasses connecting south and mid-north directly
        val westRim = addNode(6, 48, 0.06f, 0.48f, NodeKind.SPACE)
        connect(southLaunch[0], westRim)
        connect(westRim, deepNodes[0][0])
        connect(westRim, deepNodes[3][0])
        connect(westRim, midRelay[0])

        val eastRim = addNode(94, 48, 0.94f, 0.48f, NodeKind.SPACE)
        connect(southLaunch[3], eastRim)
        connect(eastRim, deepNodes[2][1])
        connect(eastRim, deepNodes[5][1])
        connect(eastRim, midRelay[4])

        // 5. North relay lane (y ~ 0.22)
        val northRelay = listOf(
            addNode(16, 23, 0.16f, 0.23f, NodeKind.SPACE),
            addNode(39, 23, 0.39f, 0.23f, NodeKind.SPACE),
            addNode(61, 23, 0.61f, 0.23f, NodeKind.SPACE),
            addNode(84, 23, 0.84f, 0.23f, NodeKind.SPACE),
        )
        for (i in 0 until northRelay.size - 1) connect(northRelay[i], northRelay[i + 1])
        connect(deepNodes[3][2], northRelay[0])
        connect(deepNodes[3][2], northRelay[1])
        connect(deepNodes[4][2], northRelay[1])
        connect(deepNodes[4][2], northRelay[2])
        connect(deepNodes[5][2], northRelay[2])
        connect(deepNodes[5][2], northRelay[3])
        connect(westRim, northRelay[0])
        connect(eastRim, northRelay[3])

        // 6. Four Alien Civilization Outposts (top row y ~ 0.12)
        for (i in OUTPOST_SPECS.indices) {
            val (civ, normPos, gPos) = OUTPOST_SPECS[i]
            val dockId = addNode(
                gx = gPos.first,
                gy = gPos.second,
                x = normPos.first,
                y = normPos.second,
                kind = NodeKind.OUTPOST_DOCK,
                civ = civ,
                label = civ.label,
            )
            connect(northRelay[i], dockId)
            outposts.add(SfOutpost(civ = civ, dockNodeId = dockId, cx = normPos.first, cy = normPos.second))
        }

        // Cross-links between adjacent home systems on the lower band for lateral flexibility
        connect(homeRightSites[0], southGap[0])
        connect(homeLeftSites[1], southGap[0])
        connect(homeRightSites[1], southGap[1])
        connect(homeLeftSites[2], southGap[1])
        connect(homeRightSites[2], southGap[2])
        connect(homeLeftSites[3], southGap[2])

        val reserve = if (variableBoard) RESERVE_NUMBERS.shuffled(rng) else RESERVE_NUMBERS
        val board = SfBoardState(
            nodes = nodes,
            edges = edges,
            systems = systems,
            planets = planets,
            outposts = outposts,
            pirateBasesRemaining = PIRATE_THRESHOLDS.size,
            icePlanetsRemaining = ICE_THRESHOLDS.size,
        )

        return GeneratedBoard(
            board = board,
            homeStartingColonies = homeStartingColonies,
            homeStartingSpaceports = homeStartingSpaceports,
            homeStartingShipSpawns = homeLaunchNodes,
            reserveDiscs = reserve,
        )
    }
}
