package org.prolibertate.games.game.catan

/**
 * The rules Seafarers adds to the base game, kept apart from [CatanRules] so the base
 * game's code reads as it always did. [CatanRules] calls in here only when a game has
 * [CatanState.sea]. See `docs/RULES-catan-seafarers.md`.
 */
internal object SeaRules {

    const val MAX_SHIPS = 15

    /** Points for being the first to settle an island other than the home island. */
    const val ISLAND_BONUS = 2

    val SHIP_COST: Map<Resource, Int> = mapOf(Resource.LUMBER to 1, Resource.WOOL to 1)

    // -----------------------------------------------------------------------
    // Ships
    // -----------------------------------------------------------------------

    private fun fleetOf(state: CatanState, seat: Int): Int = state.sea!!.ships.count { it == seat }

    /**
     * Whether [seat]'s ships and towns reach [vertex], so a ship may start there. A town
     * of anyone else is a wall; [ignoring] is a ship that is being lifted off the board.
     */
    private fun shipReaches(state: CatanState, seat: Int, vertex: Int, ignoring: Int): Boolean {
        val building = state.buildings[vertex]
        if (building != null) return building.owner == seat
        val sea = state.sea!!
        return state.topo.VERTEX_EDGES[vertex].any { it != ignoring && sea.ships[it] == seat }
    }

    /** A sea edge a ship could sit on, joined to [seat]'s fleet or a town of theirs. */
    private fun shipSites(state: CatanState, seat: Int, ignoring: Int = -1): List<Int> {
        val topo = state.topo
        val sea = state.sea!!
        return (0 until topo.EDGE_COUNT).filter { e ->
            topo.edgeSea[e] &&
                state.roads[e] == NO_PLAYER &&
                (sea.ships[e] == NO_PLAYER || e == ignoring) &&
                sea.pirate !in topo.EDGE_HEXES[e] &&
                topo.EDGE_VERTICES[e].let { (a, b) ->
                    shipReaches(state, seat, a, ignoring) || shipReaches(state, seat, b, ignoring)
                }
        }
    }

    fun buildShipMoves(state: CatanState, seat: Int): List<BuildShip> =
        if (fleetOf(state, seat) >= MAX_SHIPS) emptyList() else shipSites(state, seat).map { BuildShip(it) }

    /** Whether the ship on [edge] sits at the open end of a route: one end touches nothing else of [seat]'s. */
    private fun atOpenEnd(state: CatanState, seat: Int, edge: Int): Boolean {
        val topo = state.topo
        val sea = state.sea!!
        return topo.EDGE_VERTICES[edge].toList().any { v ->
            state.buildings[v] == null &&
                topo.VERTEX_EDGES[v].none { it != edge && (state.roads[it] == seat || sea.ships[it] == seat) }
        }
    }

    /** A ship may sail once a turn, never the turn it was built, only from the open end of a route. */
    fun moveShipMoves(state: CatanState, seat: Int): List<MoveShip> {
        val sea = state.sea!!
        if (sea.shipMoved) return emptyList()
        val moves = mutableListOf<MoveShip>()
        for (e in sea.ships.indices) {
            if (sea.ships[e] != seat || e in sea.builtThisTurn || !atOpenEnd(state, seat, e)) continue
            shipSites(state, seat, ignoring = e).filter { it != e }.forEach { moves += MoveShip(e, it) }
        }
        return moves
    }

    // -----------------------------------------------------------------------
    // Pirate
    // -----------------------------------------------------------------------

    /** Seats with a ship beside [hex] that hold at least one card: whom the pirate can rob there. */
    private fun pirateVictims(state: CatanState, thief: Int, hex: Int): List<Int> {
        val topo = state.topo
        val sea = state.sea!!
        return (0 until topo.EDGE_COUNT).filter { hex in topo.EDGE_HEXES[it] }
            .map { sea.ships[it] }
            .filter { it != NO_PLAYER && it != thief }
            .distinct()
            .filter { if (state.isCk) CatanCk.goodsCount(state, it) > 0 else state.resourceCount(it) > 0 }
    }

    fun pirateMoves(state: CatanState, seat: Int): List<MovePirate> {
        val topo = state.topo
        val sea = state.sea!!
        val moves = mutableListOf<MovePirate>()
        for (h in 0 until topo.HEX_COUNT) {
            if (topo.land[h] || h == sea.pirate) continue
            val victims = pirateVictims(state, seat, h)
            if (victims.isEmpty()) {
                moves += MovePirate(topo.HEXES[h])
            } else {
                victims.forEach { moves += MovePirate(topo.HEXES[h], it) }
            }
        }
        return moves
    }

    // -----------------------------------------------------------------------
    // Gold
    // -----------------------------------------------------------------------

    /** Every way the seat at the front of the gold queue can choose its cards, supply permitting. */
    fun goldMoves(state: CatanState): List<PickGold> {
        val owed = state.sea!!.gold.firstOrNull() ?: return emptyList()
        val supply = Resource.entries.associateWith { CatanRules.bankSupply(state, it) }
        val take = minOf(owed.count, supply.values.sum())
        val picks = mutableListOf<PickGold>()
        fun walk(index: Int, left: Int, acc: MutableList<Resource>) {
            if (left == 0) {
                picks += PickGold(acc.toList())
                return
            }
            if (index == Resource.entries.size) return
            val resource = Resource.entries[index]
            for (n in 0..minOf(left, supply.getValue(resource))) {
                repeat(n) { acc += resource }
                walk(index + 1, left - n, acc)
                repeat(n) { acc.removeAt(acc.size - 1) }
            }
        }
        walk(0, take, mutableListOf())
        return picks
    }

    /** Drops queue entries the bank can no longer pay, and leaves the gold phase once nobody is owed. */
    fun settleGold(state: CatanState): CatanState {
        val sea = state.sea!!
        val supply = Resource.entries.sumOf { CatanRules.bankSupply(state, it) }
        val queue = if (supply > 0) sea.gold else emptyList()
        return if (queue.isEmpty()) {
            state.copy(sea = sea.copy(gold = emptyList(), afterGold = null), phase = sea.afterGold ?: CatanPhase.PLAYING)
        } else {
            state.copy(sea = sea.copy(gold = queue), phase = CatanPhase.GOLD)
        }
    }

    // -----------------------------------------------------------------------
    // Fog
    // -----------------------------------------------------------------------

    /** Hidden hexes a piece on [edge] reaches: any that touches either end. */
    private fun fogReached(state: CatanState, edge: Int): List<Int> {
        val topo = state.topo
        return topo.EDGE_VERTICES[edge].toList()
            .flatMap { topo.VERTEX_HEXES[it] }
            .filter { state.terrains[it] == Terrain.FOG }
            .distinct()
            .sorted()
    }

    /**
     * After a road or ship lands on [edge]: turn each fog hex it now touches face up. The finder takes one card
     * of what it yields, or chooses any resource if it is gold, supply permitting. The caller's phase is kept.
     */
    fun reveal(state: CatanState, seat: Int, edge: Int): CatanState {
        var s = state
        val found = fogReached(state, edge)
        if (found.isEmpty()) return s
        val owed = mutableListOf<GoldOwed>()
        for (hex in found) {
            val sea = s.sea!!
            val tile = sea.fogDeck.firstOrNull() ?: break
            val name = tile.terrain.name.lowercase()
            s = s.copy(
                terrains = s.terrains.toMutableList().also { it[hex] = tile.terrain },
                numbers = s.numbers.toMutableList().also { it[hex] = tile.number },
                sea = sea.copy(fogDeck = sea.fogDeck.drop(1)),
                log = s.log + "Seat $seat uncovers ${if (tile.terrain == Terrain.GOLD) "a gold field" else "the $name"} " +
                    "(${s.topo.HEXES[hex].q},${s.topo.HEXES[hex].r})" +
                    if (tile.number != 0) " with a ${tile.number}." else ".",
            )
            val resource = tile.terrain.produces
            if (resource != null && CatanRules.bankSupply(s, resource) > 0) {
                s = s.copy(resources = CatanRules.withCounts(s.resources, seat, mapOf(resource to 1), 1))
            } else if (tile.terrain == Terrain.GOLD) {
                owed += GoldOwed(seat, 1)
            }
            val chest = s.sea!!.treasures.getOrNull(hex) ?: Treasure.NONE
            if (chest != Treasure.NONE) {
                val (opened, choose) = openChest(s, seat, chest)
                s = opened
                if (choose > 0) owed += GoldOwed(seat, choose)
            }
        }
        if (owed.isEmpty()) return s
        return owe(s, seat, owed.sumOf { it.count })
    }

    /**
     * [seat] opens [chest]: the state after what it pays directly, and the number of cards of the seat's own
     * choice still owed. Cards the bank cannot cover are simply not paid.
     */
    private fun openChest(state: CatanState, seat: Int, chest: Treasure): Pair<CatanState, Int> {
        var s = state
        fun pay(cards: Map<Resource, Int>) {
            val real = cards.filter { (r, n) -> CatanRules.bankSupply(s, r) >= n }
            if (real.isNotEmpty()) s = s.copy(resources = CatanRules.withCounts(s.resources, seat, real, 1))
        }
        var choose = 0
        val said = when (chest) {
            Treasure.BRICK_WOOL_GRAIN -> {
                pay(mapOf(Resource.BRICK to 1, Resource.WOOL to 1, Resource.GRAIN to 1))
                "a brick, a wool and a grain"
            }
            Treasure.ROADS -> {
                pay(mapOf(Resource.LUMBER to 2, Resource.BRICK to 2))
                "materials for two roads"
            }
            Treasure.DEV_CARD -> if (!s.isCk && s.devDeck.isNotEmpty()) {
                val card = s.devDeck.first().copy(boughtTurn = s.turnNumber)
                val hands = s.devHands.toMutableList().also { it[seat] = it[seat] + card }
                s = s.copy(devDeck = s.devDeck.drop(1), devHands = hands, devHandCounts = hands.map { it.size })
                "a development card"
            } else {
                choose = 1
                "a resource of its choice"
            }
            else -> {
                choose = 1
                "a resource of its choice"
            }
        }
        s = s.copy(log = s.log + "Seat $seat opens a treasure chest: $said.")
        return s to choose
    }

    /** Queues [count] cards of [seat]'s choice, to be taken before play resumes where it left off. */
    private fun owe(state: CatanState, seat: Int, count: Int): CatanState {
        val sea = state.sea!!
        val queued = sea.copy(
            gold = sea.gold + GoldOwed(seat, count),
            afterGold = state.phase.takeIf { it != CatanPhase.GOLD } ?: sea.afterGold,
        )
        return settleGold(state.copy(sea = queued))
    }

    // -----------------------------------------------------------------------
    // Islands and scoring
    // -----------------------------------------------------------------------

    /** The bonus points [seat] holds: first landings, tribe chips, and one for every two cloth. */
    fun bonusPoints(state: CatanState, seat: Int): Int {
        val sea = state.sea ?: return 0
        return sea.islandBonus.count { it == seat } * ISLAND_BONUS +
            (sea.raidPoints.getOrNull(seat) ?: 0) +
            (sea.wonders.getOrNull(seat) ?: 0) +
            clothOf(state, seat) / CLOTH_PER_POINT +
            (sea.chipPoints.getOrNull(seat) ?: 0) +
            (sea.canalDug.getOrNull(seat) ?: 0) / CANAL_UNITS_PER_POINT
    }

    // -----------------------------------------------------------------------
    // The Great Canal
    // -----------------------------------------------------------------------

    val DIG_COST: Map<Resource, Int> = mapOf(Resource.BRICK to 1, Resource.ORE to 1)

    /** Units that finish a canal tile. */
    const val CANAL_TILE_UNITS = 3

    /** Two units dug are a victory point. */
    const val CANAL_UNITS_PER_POINT = 2

    /** Tiles [seat] may dig a unit of: unfinished, with a settlement or city of the seat's on a corner. */
    private fun digTargets(state: CatanState, seat: Int): List<Int> {
        val sea = state.sea!!
        if (sea.canalUnits.isEmpty()) return emptyList()
        return sea.canalUnits.indices.filter { h ->
            sea.canalNumbers[h] != 0 && sea.canalUnits[h] in 0 until CANAL_TILE_UNITS &&
                state.terrains[h] == Terrain.DESERT &&
                state.topo.HEX_CORNERS[h].any { state.buildings[it]?.owner == seat }
        }
    }

    fun applyDig(state: CatanState, seat: Int, move: DigCanal): CatanState {
        val sea = state.sea!!
        val hex = state.topo.hexIndex.getValue(move.hex)
        val units = sea.canalUnits[hex] + 1
        val dug = sea.canalDug.toMutableList().also { it[seat] += 1 }
        var s = state.copy(
            resources = CatanRules.withCounts(state.resources, seat, DIG_COST, -1),
            sea = sea.copy(canalUnits = sea.canalUnits.toMutableList().also { it[hex] = units }, canalDug = dug),
            log = state.log + "Seat $seat digs the canal at (${move.hex.q},${move.hex.r}): $units of $CANAL_TILE_UNITS.",
        )
        if (units == CANAL_TILE_UNITS) {
            s = s.copy(
                terrains = s.terrains.toMutableList().also { it[hex] = Terrain.FIELDS },
                numbers = s.numbers.toMutableList().also { it[hex] = sea.canalNumbers[hex] },
                log = s.log + "The tile is dug out: it is fields now, with a ${sea.canalNumbers[hex]}.",
            )
        }
        return CatanRules.checkWin(s)
    }

    // -----------------------------------------------------------------------
    // Cloth for Catan
    // -----------------------------------------------------------------------

    const val CLOTH_PER_POINT = 2

    fun clothOf(state: CatanState, seat: Int): Int = state.sea?.cloth?.getOrNull(seat) ?: 0

    /**
     * After the dice pay: every village showing [number] pays one cloth to each settlement or city beside it
     * (a city is not worth more here), until its stock runs out. A robber on the village stops it.
     */
    fun payCloth(state: CatanState, number: Int): CatanState {
        val sea = state.sea ?: return state
        if (sea.villageCloth.isEmpty()) return state
        var s = state
        val topo = state.topo
        for (h in 0 until topo.HEX_COUNT) {
            if (state.terrains[h] != Terrain.VILLAGE || state.numbers[h] != number || h == state.robber) continue
            val takers = topo.HEX_CORNERS[h].mapNotNull { state.buildings[it]?.owner }
            if (takers.isEmpty()) continue
            // Seats in turn order from the roller get the last of the stock.
            val order = takers.sortedBy { (it - state.turn + state.playerCount) % state.playerCount }
            val current = s.sea!!
            var stock = current.villageCloth[h]
            val cloth = current.cloth.toMutableList()
            val said = mutableListOf<String>()
            for (seat in order) {
                if (stock == 0) break
                cloth[seat] += 1
                stock--
                said += "seat $seat"
            }
            if (said.isEmpty()) continue
            val stocks = current.villageCloth.toMutableList().also { it[h] = stock }
            s = s.copy(
                sea = current.copy(cloth = cloth, villageCloth = stocks),
                log = s.log + "The village at (${topo.HEXES[h].q},${topo.HEXES[h].r}) pays cloth to ${said.joinToString(", ")}.",
            )
        }
        return s
    }

    // -----------------------------------------------------------------------
    // Pirate Islands
    // -----------------------------------------------------------------------

    val RAID_COST: Map<Resource, Int> = mapOf(Resource.ORE to 1, Resource.WOOL to 1, Resource.GRAIN to 1)

    const val FORTRESS_POINTS = 2

    /** Whether a pirate fortress still stands on the island [vertex] is part of, so nobody may settle there. */
    fun fortressHolds(state: CatanState, vertex: Int): Boolean {
        val sea = state.sea ?: return false
        if (sea.fortress.isEmpty()) return false
        val island = state.topo.vertexIsland[vertex]
        return island >= 0 && sea.fortress.indices.any { sea.fortress[it] > 0 && state.topo.islandOf[it] == island }
    }

    /** Fortress hexes [seat] has a ship beside. */
    private fun raidTargets(state: CatanState, seat: Int): List<Int> {
        val sea = state.sea!!
        if (sea.fortress.isEmpty()) return emptyList()
        val topo = state.topo
        return sea.fortress.indices.filter { h ->
            sea.fortress[h] > 0 && (0 until topo.EDGE_COUNT).any { h in topo.EDGE_HEXES[it] && sea.ships[it] == seat }
        }
    }

    fun applyRaid(state: CatanState, seat: Int, move: RaidFortress): CatanState {
        val sea = state.sea!!
        val hex = state.topo.hexIndex.getValue(move.hex)
        val left = sea.fortress[hex] - 1
        var s = state.copy(resources = CatanRules.withCounts(state.resources, seat, RAID_COST, -1))
        val strength = sea.fortress.toMutableList().also { it[hex] = left }
        if (left > 0) {
            return s.copy(
                sea = sea.copy(fortress = strength),
                log = s.log + "Seat $seat raids the fortress at (${move.hex.q},${move.hex.r}); $left strength left.",
            )
        }
        val points = sea.raidPoints.ifEmpty { List(state.playerCount) { 0 } }.toMutableList().also { it[seat] += FORTRESS_POINTS }
        s = s.copy(
            terrains = s.terrains.toMutableList().also { it[hex] = Terrain.DESERT },
            sea = sea.copy(fortress = strength, raidPoints = points),
            log = s.log + "Seat $seat takes the fortress at (${move.hex.q},${move.hex.r}): +$FORTRESS_POINTS victory points, " +
                "and the island is open.",
        )
        return CatanRules.checkWin(s)
    }

    // -----------------------------------------------------------------------
    // Wonders of Catan
    // -----------------------------------------------------------------------

    /** What each of the four stages of a wonder costs. */
    val WONDER_STAGES: List<Map<Resource, Int>> = listOf(
        mapOf(Resource.BRICK to 2, Resource.LUMBER to 1, Resource.GRAIN to 1),
        mapOf(Resource.BRICK to 1, Resource.ORE to 2, Resource.WOOL to 1),
        mapOf(Resource.ORE to 3, Resource.GRAIN to 1, Resource.LUMBER to 1),
        mapOf(Resource.ORE to 3, Resource.GRAIN to 2, Resource.BRICK to 1),
    )

    /** The next stage [seat] could build, if the scenario has wonders and the seat has a city to raise it in. */
    private fun nextStage(state: CatanState, seat: Int): Map<Resource, Int>? {
        val stage = state.sea?.wonders?.getOrNull(seat) ?: return null
        if (stage >= WONDER_STAGES.size) return null
        if (state.buildings.none { it?.owner == seat && it.type == BuildingType.CITY }) return null
        return WONDER_STAGES[stage]
    }

    /** The extra moves a scenario offers during play: raids and wonder stages. */
    fun scenarioMoves(state: CatanState, seat: Int): List<CatanMove> {
        val moves = mutableListOf<CatanMove>()
        if (CatanRules.affordable(state, seat, RAID_COST)) {
            raidTargets(state, seat).forEach { moves += RaidFortress(state.topo.HEXES[it]) }
        }
        if (CatanRules.affordable(state, seat, DIG_COST)) {
            digTargets(state, seat).forEach { moves += DigCanal(state.topo.HEXES[it]) }
        }
        nextStage(state, seat)?.let { if (CatanRules.affordable(state, seat, it)) moves += BuildWonder }
        return moves
    }

    fun applyWonder(state: CatanState, seat: Int): CatanState {
        val sea = state.sea!!
        val stage = sea.wonders[seat] + 1
        val built = sea.wonders.toMutableList().also { it[seat] = stage }
        val s = state.copy(
            resources = CatanRules.withCounts(state.resources, seat, WONDER_STAGES[stage - 1], -1),
            sea = sea.copy(wonders = built),
            log = state.log + "Seat $seat builds stage $stage of a wonder.",
        )
        if (stage < WONDER_STAGES.size) return CatanRules.checkWin(s)
        return s.copy(
            phase = CatanPhase.GAME_OVER,
            winner = seat,
            log = s.log + "Seat $seat completes a wonder of Catan and wins.",
        )
    }

    // -----------------------------------------------------------------------
    // The Forgotten Tribe
    // -----------------------------------------------------------------------

    /** After a settlement on [vertex]: take any tribe chip lying on a hex beside it. */
    fun takeChips(state: CatanState, seat: Int, vertex: Int): CatanState {
        var s = state
        if (s.sea?.chips.isNullOrEmpty()) return s
        var gold = 0
        for (hex in state.topo.VERTEX_HEXES[vertex]) {
            val sea = s.sea!!
            val chip = sea.chips.getOrNull(hex) ?: continue
            if (chip == TribeChip.NONE) continue
            val rest = sea.chips.toMutableList().also { it[hex] = TribeChip.NONE }
            var next = sea.copy(chips = rest)
            val said = when (chip) {
                TribeChip.POINT -> {
                    val points = next.chipPoints.ifEmpty { List(state.playerCount) { 0 } }.toMutableList()
                    points[seat] += 1
                    next = next.copy(chipPoints = points)
                    "a victory point"
                }
                TribeChip.HARBOUR -> {
                    next = next.copy(harbourSeats = (next.harbourSeats + seat).distinct())
                    "a harbour that trades 3:1"
                }
                else -> {
                    gold += 2
                    "two resources of its choice"
                }
            }
            s = s.copy(sea = next, log = s.log + "Seat $seat takes the tribe's chip beside it: $said.")
        }
        return if (gold > 0) owe(s, seat, gold) else s
    }

    /** What happens to a new settlement of [seat]'s on [vertex] beyond the base game. */
    fun settled(state: CatanState, seat: Int, vertex: Int): CatanState =
        takeChips(claimIsland(state, seat, vertex), seat, vertex)

    /** After a settlement on [vertex]: award the island bonus if it is the first on a new island. */
    fun claimIsland(state: CatanState, seat: Int, vertex: Int): CatanState {
        val sea = state.sea ?: return state
        val island = state.topo.vertexIsland[vertex]
        if (island < 0 || sea.isStart(island) || sea.islandBonus[island] != NO_PLAYER) return state
        val bonus = sea.islandBonus.toMutableList().also { it[island] = seat }
        return state.copy(
            sea = sea.copy(islandBonus = bonus),
            log = state.log + "Seat $seat is the first to settle a new island: +$ISLAND_BONUS victory points.",
        )
    }

    // -----------------------------------------------------------------------
    // Longest route
    // -----------------------------------------------------------------------

    /**
     * The seat's longest route over roads *and* ships. A route is a simple path of the seat's
     * pieces that never runs through an opponent's town; it may change between road and ship
     * only at a town of the seat's own.
     */
    fun longestRouteFor(state: CatanState, seat: Int): Int {
        val topo = state.topo
        val sea = state.sea!!
        val blocked = BooleanArray(topo.VERTEX_COUNT) { v ->
            state.buildings[v]?.let { it.owner != seat } == true
        }
        fun owns(e: Int) = state.roads[e] == seat || sea.ships[e] == seat
        fun kind(e: Int) = if (state.roads[e] == seat) 0 else 1

        fun walk(v: Int, arrivedBy: Int, visited: BooleanArray): Int {
            visited[v] = true
            var best = 0
            val ownTown = state.buildings[v]?.owner == seat
            for (e in topo.VERTEX_EDGES[v]) {
                if (!owns(e)) continue
                val k = kind(e)
                if (arrivedBy != -1 && k != arrivedBy && !ownTown) continue
                val w = topo.otherEnd(e, v)
                if (visited[w]) continue
                best = maxOf(best, if (blocked[w]) 1 else 1 + walk(w, k, visited))
            }
            visited[v] = false
            return best
        }

        var best = 0
        for (start in 0 until topo.VERTEX_COUNT) {
            if (topo.VERTEX_EDGES[start].none { owns(it) }) continue
            best = maxOf(best, walk(start, -1, BooleanArray(topo.VERTEX_COUNT)))
        }
        return best
    }
}
