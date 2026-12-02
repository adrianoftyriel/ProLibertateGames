package org.prolibertate.games.game.catan

import kotlin.random.Random

/**
 * Deterministic board and initial [TbState] generation for Traders & Barbarians
 * scenarios and variants.
 */
internal object CatanTbBoard {

    /** Neutral seat identifiers used in Katan for Two. */
    const val NEUTRAL_SEAT_A = 100
    const val NEUTRAL_SEAT_B = 101

    /** Combined 2 and 12 number token encoding used in Rivers and Barbarian Attack. */
    const val TOKEN_2_12 = 212

    data class Generated(
        val board: CatanBoard.Generated,
        val tb: TbState,
    )

    private val CORNER_HEXES = listOf(
        HexCoord(2, 0), HexCoord(0, 2), HexCoord(-2, 2),
        HexCoord(-2, 0), HexCoord(0, -2), HexCoord(2, -2),
    )

    fun generate(options: CatanOptions, seed: Long, existingBoard: CatanBoard.Generated? = null): Generated {
        val random = Random(seed + 101)
        val scenario = if (options.seafarers || options.citiesAndKnights) TbScenario.NONE else options.tbScenario
        val variants = options.tbVariants

        val baseBoard = existingBoard ?: CatanBoard.generate(seed)
        var terrains = baseBoard.terrains.toMutableList()
        var numbers = baseBoard.numbers.toMutableList()
        var robber = baseBoard.robber
        val ports = baseBoard.ports

        var fishingGrounds = emptyList<FishingGround>()
        var fishPool = emptyList<FishToken>()
        var riverHexes = emptyList<Int>()
        var riverEdges = emptySet<Int>()
        var bridgeEdges = emptySet<Int>()
        var caravans = emptyList<List<Int>>()
        var barbariansOnHex = emptyMap<Int, Int>()
        var tbDevDeck = emptyList<TbDevCard>()
        var barbariansOnEdge = emptySet<Int>()
        var wagons = emptyList<WagonState>()
        var tradeStacks = emptyMap<Terrain, List<TbCommodity>>()

        when (scenario) {
            TbScenario.NONE -> Unit

            TbScenario.FISHERMEN -> {
                val desertIdx = terrains.indexOf(Terrain.DESERT).takeIf { it >= 0 } ?: 9
                terrains[desertIdx] = Terrain.LAKE
                numbers[desertIdx] = 0
                robber = desertIdx

                // Six coastal fishing grounds (4, 5, 6, 8, 9, 10) spaced around the 30-edge coast.
                val coastal = CatanBoard.COASTAL
                val fishNumbers = listOf(4, 5, 6, 8, 9, 10).shuffled(random)
                fishingGrounds = fishNumbers.mapIndexed { i, num ->
                    val start = (i * 5 + 1) % coastal.size
                    val e1 = coastal[start]
                    val e2 = coastal[(start + 1) % coastal.size]
                    FishingGround(edges = listOf(e1, e2), number = num)
                }

                // 29 fish tokens (11×1, 10×2, 8×3) + 1 Old Boot, shuffled.
                val rawTokens = buildList {
                    var id = 0
                    repeat(11) { add(FishToken(id++, 1)) }
                    repeat(10) { add(FishToken(id++, 2)) }
                    repeat(8) { add(FishToken(id++, 3)) }
                    add(FishToken(id++, 0, isBoot = true))
                }
                fishPool = rawTokens.shuffled(random)
            }

            TbScenario.RIVERS -> {
                // Two separated rivers: a 3-hex river ending at (-2, 0) SWAMP and a 4-hex river ending at (0, 2) SWAMP.
                val r1Coords = listOf(HexCoord(-2, 0), HexCoord(-1, 0), HexCoord(0, -1))
                val r2Coords = listOf(HexCoord(0, 2), HexCoord(0, 1), HexCoord(1, 0), HexCoord(2, 0))
                val r1 = r1Coords.map { CatanBoard.hexIndex.getValue(it) }
                val r2 = r2Coords.map { CatanBoard.hexIndex.getValue(it) }
                riverHexes = r1 + r2
                val swamp1 = r1.first()
                val swamp2 = r2.first()

                // Assign remaining 17 land tiles (without desert) and put SWAMP on estuaries.
                val pool = (
                    List(4) { Terrain.FOREST } +
                        List(4) { Terrain.PASTURE } +
                        List(4) { Terrain.FIELDS } +
                        List(3) { Terrain.HILLS } +
                        List(2) { Terrain.MOUNTAINS }
                    ).shuffled(random)
                var p = 0
                for (h in 0 until CatanBoard.HEX_COUNT) {
                    terrains[h] = if (h == swamp1 || h == swamp2) Terrain.SWAMP else pool[p++]
                }
                robber = swamp1

                // 17 producing hexes -> combine 2 and 12 into TOKEN_2_12 so all 17 hexes get tokens without adjacent 6/8.
                val producing = (0 until CatanBoard.HEX_COUNT).filter { it != swamp1 && it != swamp2 }
                numbers = assignNumbers(
                    producing = producing,
                    reds = listOf(6, 6, 8, 8),
                    others = listOf(TOKEN_2_12, 3, 3, 4, 4, 5, 5, 9, 9, 10, 10, 11, 11),
                    random = random,
                ).toMutableList()

                val rSet = riverHexes.toSet()
                riverEdges = (0 until CatanBoard.EDGE_COUNT).filter { e ->
                    CatanBoard.EDGE_HEXES[e].any { it in rSet }
                }.toSet()

                val bridges = mutableSetOf<Int>()
                for (chain in listOf(r1, r2)) {
                    for (i in 0 until chain.lastIndex) {
                        val a = chain[i]
                        val b = chain[i + 1]
                        val shared = (0 until CatanBoard.EDGE_COUNT).firstOrNull { e ->
                            val hs = CatanBoard.EDGE_HEXES[e]
                            a in hs && b in hs
                        }
                        if (shared != null) bridges += shared
                    }
                }
                bridgeEdges = bridges
            }

            TbScenario.CARAVANS -> {
                val center = CatanBoard.hexIndex.getValue(HexCoord(0, 0))
                val oldDesert = terrains.indexOf(Terrain.DESERT)
                if (oldDesert >= 0 && oldDesert != center) {
                    terrains[oldDesert] = terrains[center]
                }
                terrains[center] = Terrain.OASIS
                robber = center
                val land = (0 until CatanBoard.HEX_COUNT).filter { it != center }
                numbers = assignNumbers(
                    producing = land,
                    reds = listOf(6, 6, 8, 8),
                    others = listOf(2, 3, 3, 4, 4, 5, 5, 9, 9, 10, 10, 11, 11, 12),
                    random = random,
                ).toMutableList()
                caravans = listOf(emptyList(), emptyList(), emptyList())
            }

            TbScenario.BARBARIAN_ATTACK -> {
                val center = CatanBoard.hexIndex.getValue(HexCoord(0, 0))
                val oldDesert = terrains.indexOf(Terrain.DESERT)
                if (oldDesert >= 0 && oldDesert != center) {
                    terrains[oldDesert] = terrains[center]
                }
                terrains[center] = Terrain.CASTLE
                robber = center

                val coastalHexes = (0 until CatanBoard.HEX_COUNT).filter { h ->
                    h != center && Topology.hexDistance(CatanBoard.HEXES[h].q, CatanBoard.HEXES[h].r, 0, 0) == 2
                }
                val innerHexes = (0 until CatanBoard.HEX_COUNT).filter { h ->
                    h != center && h !in coastalHexes
                }
                // All numbers 2..12 appear on the coast (with 2/12 combined) so every barbarian roll hits a coastal hex.
                val coastalTokens = listOf(TOKEN_2_12, 3, 3, 4, 5, 6, 8, 9, 10, 11, 11, 9).shuffled(random)
                val innerTokens = listOf(4, 5, 6, 8, 10, 10).shuffled(random)
                val numArr = IntArray(CatanBoard.HEX_COUNT)
                // Place coastal tokens keeping 6 and 8 non-adjacent
                val separatedCoastal = findSeparated(coastalHexes, 2, random) ?: coastalHexes.take(2)
                val cRest = (coastalTokens - listOf(6, 8)).shuffled(random)
                numArr[separatedCoastal[0]] = 6
                numArr[separatedCoastal[1]] = 8
                var ci = 0
                for (h in coastalHexes) {
                    if (h !in separatedCoastal) numArr[h] = cRest[ci++]
                }
                // Place inner tokens avoiding adjacent 6/8 to coastal 6/8
                val safeInner = innerHexes.filter { ih ->
                    separatedCoastal.none { ch -> CatanBoard.hexesAdjacent(ih, ch) }
                }
                val iReds = if (safeInner.size >= 2) safeInner.shuffled(random).take(2) else innerHexes.take(2)
                val iRest = (innerTokens - listOf(6, 8)).shuffled(random)
                numArr[iReds[0]] = 6
                numArr[iReds[1]] = 8
                var ii = 0
                for (h in innerHexes) {
                    if (h !in iReds) numArr[h] = iRest[ii++]
                }
                numbers = numArr.toMutableList()
                barbariansOnHex = coastalHexes.associateWith { 0 }

                // 25 scenario development cards
                tbDevDeck = buildList {
                    var id = 0
                    repeat(14) { add(TbDevCard(id++, TbDevCardType.KNIGHTHOOD)) }
                    repeat(4) { add(TbDevCard(id++, TbDevCardType.SWIFT_KNIGHT)) }
                    repeat(4) { add(TbDevCard(id++, TbDevCardType.TREASON)) }
                    repeat(3) { add(TbDevCard(id++, TbDevCardType.VICTORY_POINT)) }
                }.shuffled(random)
            }

            TbScenario.TRADERS_AND_BARBARIANS -> {
                val castleIdx = CatanBoard.hexIndex.getValue(HexCoord(0, 2))
                val glassIdx = CatanBoard.hexIndex.getValue(HexCoord(-2, 0))
                val quarryIdx = CatanBoard.hexIndex.getValue(HexCoord(2, -2))
                val tradeIndices = setOf(castleIdx, glassIdx, quarryIdx)

                // Replace 1 desert, 1 pasture, 1 fields with the three trade hexes.
                val remainingPool = (
                    List(4) { Terrain.FOREST } +
                        List(3) { Terrain.PASTURE } +
                        List(3) { Terrain.FIELDS } +
                        List(3) { Terrain.HILLS } +
                        List(3) { Terrain.MOUNTAINS }
                    ).shuffled(random)
                var pi = 0
                for (h in 0 until CatanBoard.HEX_COUNT) {
                    terrains[h] = when (h) {
                        castleIdx -> Terrain.CASTLE
                        glassIdx -> Terrain.GLASSWORKS
                        quarryIdx -> Terrain.QUARRY
                        else -> remainingPool[pi++]
                    }
                }
                robber = castleIdx
                val producing = (0 until CatanBoard.HEX_COUNT).filter { it !in tradeIndices }
                numbers = assignNumbers(
                    producing = producing,
                    reds = listOf(6, 6, 8, 8),
                    others = listOf(TOKEN_2_12, 3, 4, 4, 5, 5, 9, 9, 10, 10, 11, 11),
                    random = random,
                ).toMutableList()

                // 3 barbarians start on interior edges around the center.
                val centerHex = CatanBoard.hexIndex.getValue(HexCoord(0, 0))
                val centerEdges = CatanBoard.HEX_CORNERS[centerHex].let { corners ->
                    (0..5).map { k ->
                        val a = corners[k]
                        val b = corners[(k + 1) % 6]
                        val key = minOf(a, b) to maxOf(a, b)
                        CatanBoard.EDGE_VERTICES.indexOf(key)
                    }
                }
                barbariansOnEdge = setOf(centerEdges[0], centerEdges[2], centerEdges[4])

                // Wagons start at an inner corner of the Castle.
                val castleStartVertex = CatanBoard.HEX_CORNERS[castleIdx].first { v ->
                    CatanBoard.VERTEX_HEXES[v].size == 3
                }
                wagons = List(options.playerCount) { WagonState(vertex = castleStartVertex, level = 1) }

                val castleCards = (List(6) { TbCommodity.TOOLS } + List(6) { TbCommodity.SAND }).shuffled(random)
                tradeStacks = mapOf(
                    Terrain.CASTLE to castleCards,
                    Terrain.GLASSWORKS to List(12) { TbCommodity.GLASS },
                    Terrain.QUARRY to List(12) { TbCommodity.MARBLE },
                )
            }
        }

        // Event Cards variant deck
        val eventDeck = if (TbVariant.EVENT_CARDS in variants && !options.citiesAndKnights) {
            buildEventDeck(random)
        } else {
            emptyList()
        }

        // Katan for Two variant: initial neutral settlements and roads
        val isTwoPlayer = TbVariant.TWO_PLAYER in variants && options.playerCount == 2
        val neutralBuildings = MutableList<Int?>(CatanBoard.VERTEX_COUNT) { null }
        val neutralRoads = MutableList(CatanBoard.EDGE_COUNT) { NO_PLAYER }
        if (isTwoPlayer) {
            placeInitialNeutrals(terrains, neutralBuildings, neutralRoads, random)
        }

        val generated = CatanBoard.Generated(
            terrains = terrains,
            numbers = numbers,
            robber = robber,
            ports = ports,
        )

        val tb = TbState(
            scenario = scenario,
            variants = variants,
            gold = List(options.playerCount) { 0 },
            eventDeck = eventDeck,
            twoPlayerRollsLeft = if (isTwoPlayer) 2 else 0,
            tradeTokens = if (isTwoPlayer) List(options.playerCount) { 5 } else emptyList(),
            neutralBuildings = if (isTwoPlayer) neutralBuildings else emptyList(),
            neutralRoads = if (isTwoPlayer) neutralRoads else emptyList(),
            fishingGrounds = fishingGrounds,
            fishPool = fishPool,
            fishHands = if (scenario == TbScenario.FISHERMEN) List(options.playerCount) { emptyList() } else emptyList(),
            fishHandCounts = if (scenario == TbScenario.FISHERMEN) List(options.playerCount) { 0 } else emptyList(),
            riverHexes = riverHexes,
            riverEdges = riverEdges,
            bridgeEdges = bridgeEdges,
            bridges = if (scenario == TbScenario.RIVERS) List(CatanBoard.EDGE_COUNT) { NO_PLAYER } else emptyList(),
            poorSettlers = if (scenario == TbScenario.RIVERS) (0 until options.playerCount).toSet() else emptySet(),
            caravans = caravans,
            barbariansOnHex = barbariansOnHex,
            tbKnights = emptyList(),
            prisoners = if (scenario == TbScenario.BARBARIAN_ATTACK) List(options.playerCount) { 0 } else emptyList(),
            tbDevDeck = tbDevDeck,
            tbDevHands = if (scenario == TbScenario.BARBARIAN_ATTACK) List(options.playerCount) { emptyList() } else emptyList(),
            tbDevHandCounts = if (scenario == TbScenario.BARBARIAN_ATTACK) List(options.playerCount) { 0 } else emptyList(),
            barbariansOnEdge = barbariansOnEdge,
            wagons = wagons,
            tradeStacks = tradeStacks,
        )

        return Generated(generated, tb)
    }

    private fun assignNumbers(
        producing: List<Int>,
        reds: List<Int>,
        others: List<Int>,
        random: Random,
    ): IntArray {
        val redHexes = findSeparated(producing, reds.size, random)
            ?: CORNER_HEXES.mapNotNull { CatanBoard.hexIndex[it] }.filter { it in producing }.shuffled(random).take(reds.size)
        val numbers = IntArray(CatanBoard.HEX_COUNT)
        reds.forEachIndexed { i, token -> numbers[redHexes[i]] = token }
        val rest = producing.filter { it !in redHexes }.shuffled(random)
        others.forEachIndexed { i, token -> if (i < rest.size) numbers[rest[i]] = token }
        return numbers
    }

    private fun findSeparated(candidates: List<Int>, count: Int, random: Random): List<Int>? {
        repeat(60) {
            val pick = candidates.shuffled(random).take(count)
            val ok = pick.withIndex().all { (i, a) ->
                pick.drop(i + 1).none { CatanBoard.hexesAdjacent(a, it) }
            }
            if (ok) return pick
        }
        return null
    }

    /** Builds the 36-card 2d6 probability deck plus the New Year card in the bottom 6 positions. */
    fun buildEventDeck(random: Random): List<EventCard> {
        val numbers = listOf(
            2,
            3, 3,
            4, 4, 4,
            5, 5, 5, 5,
            6, 6, 6, 6, 6,
            7, 7, 7, 7, 7, 7,
            8, 8, 8, 8, 8,
            9, 9, 9, 9,
            10, 10, 10,
            11, 11,
            12,
        ).shuffled(random)

        val eventTypes = listOf(
            EventCardType.ROBBER_FLEES,
            EventCardType.ROBBER_FLEES,
            EventCardType.CALM_SEA,
            EventCardType.CALM_SEA,
            EventCardType.TRADE_ADVANTAGE,
            EventCardType.TRADE_ADVANTAGE,
            EventCardType.GOOD_NEIGHBORS,
            EventCardType.GOOD_NEIGHBORS,
            EventCardType.EPIDEMIC,
            EventCardType.EPIDEMIC,
            EventCardType.EARTHQUAKE,
            EventCardType.PLENTIFUL_YEAR,
            EventCardType.TOURNAMENT,
            EventCardType.NEIGHBORLY_ASSISTANCE,
            EventCardType.CONFLICT,
        ) + List(21) { EventCardType.NONE }

        val shuffledTypes = eventTypes.shuffled(random)
        val deck = numbers.indices.map { i ->
            EventCard(id = i, number = numbers[i], type = shuffledTypes[i])
        }.shuffled(random).toMutableList()

        // Insert New Year card among the bottom 6 cards.
        val insertIndex = (deck.size - 5) + random.nextInt(6)
        deck.add(insertIndex.coerceIn(0, deck.size), EventCard(id = 99, number = 0, type = EventCardType.NONE, isNewYear = true))
        return deck
    }

    /** Places 2 settlements and 2 roads for each of the two neutral players on balanced non-adjacent vertices. */
    private fun placeInitialNeutrals(
        terrains: List<Terrain>,
        neutralBuildings: MutableList<Int?>,
        neutralRoads: MutableList<Int>,
        random: Random,
    ) {
        val seats = listOf(NEUTRAL_SEAT_A, NEUTRAL_SEAT_A, NEUTRAL_SEAT_B, NEUTRAL_SEAT_B)
        // Prefer inner-ring vertices so they don't choke all coastal ports, while staying spaced apart.
        val candidates = (0 until CatanBoard.VERTEX_COUNT)
            .filter { v ->
                CatanBoard.VERTEX_HEXES[v].any { terrains[it].produces != null }
            }
            .shuffled(random)

        for (neutralSeat in seats) {
            val v = candidates.firstOrNull { cand ->
                neutralBuildings[cand] == null &&
                    CatanBoard.VERTEX_NEIGHBORS[cand].all { neutralBuildings[it] == null }
            } ?: break
            val edge = CatanBoard.VERTEX_EDGES[v].firstOrNull { neutralRoads[it] == NO_PLAYER } ?: continue
            neutralBuildings[v] = neutralSeat
            neutralRoads[edge] = neutralSeat
        }
    }
}
