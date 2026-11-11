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
            .filter { state.resourceCount(it) > 0 }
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
            state.copy(sea = sea.copy(gold = emptyList()), phase = CatanPhase.PLAYING)
        } else {
            state.copy(sea = sea.copy(gold = queue), phase = CatanPhase.GOLD)
        }
    }

    // -----------------------------------------------------------------------
    // Islands and scoring
    // -----------------------------------------------------------------------

    /** The bonus points [seat] holds for first landings. */
    fun bonusPoints(state: CatanState, seat: Int): Int =
        (state.sea?.islandBonus?.count { it == seat } ?: 0) * ISLAND_BONUS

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
