package org.prolibertate.games.game.meowdoku

import kotlin.math.abs

/**
 * Builds the puzzles.
 *
 * A Meowdoku puzzle is an N by N board, a colouring of it into N regions, and a
 * hidden answer of N cats. The three are not chosen separately: the cats come
 * first, then the regions grow out from them so every region owns exactly one
 * cat, then the finished board is checked to make sure it has only that one
 * answer. A puzzle with two answers is a puzzle with no answer, since the second
 * one cannot be deduced from what is printed.
 *
 * The construction is seeded and reproducible: the same seed gives the same
 * board, which is what lets a saved game come back unchanged and lets a test
 * speak about "the" puzzle for a seed.
 */
object MeowdokuGenerator {

    /** Smallest and largest boards worth dealing; anything bigger is a wall. */
    val MIN_SIDE = 4
    val MAX_SIDE = 10

    /**
     * The answer, as the column of the cat in each row.
     *
     * One cat per row and one per column is already built in, since the rows are
     * enumerated once each and no column is taken twice.
     */
    fun placeCats(side: Int, rng: SeededRng): IntArray {
        val cols = IntArray(side) { -1 }
        val placed = placeCatsFrom(0, side, cols, rng)
        // Every board from four up has a placement, and the search is complete,
        // so failing here would mean the generator itself is broken.
        check(placed) { "No way to settle $side cats on a $side board" }
        return cols
    }

    private fun placeCatsFrom(row: Int, side: Int, cols: IntArray, rng: SeededRng): Boolean {
        if (row == side) return true
        for (col in rng.shuffled(cols.indices.toList())) {
            if (catFitsHere(row, col, cols)) {
                cols[row] = col
                if (placeCatsFrom(row + 1, side, cols, rng)) return true
                cols[row] = -1
            }
        }
        return false
    }

    /**
     * Whether a cat at [row],[col] is at peace with the cats in the rows above.
     *
     * No shared column, and no shared corner: a cat grooms the squares touching
     * its own on all eight sides, so a neighbour one step away in any direction
     * is too close.
     */
    fun catFitsHere(row: Int, col: Int, cols: IntArray): Boolean {
        for (r in 0 until row) {
            val c = cols[r]
            if (c == col) return false
            if (abs(r - row) <= 1 && abs(c - col) <= 1) return false
        }
        return true
    }

    /**
     * The colours of the board, as a region id per square.
     *
     * Each region starts as the cat it contains and grows outwards one square at
     * a time. The first [strips] regions are grown as straight bars along their
     * cat's row or column, alternating which way they run: a board of nothing but
     * blobs reads as texture, and the bars are what give the regions a shape a
     * player can reason about. The rest take the shortest border square, which
     * keeps them clumped rather than trailing off into the far corner.
     */
    fun growRegions(side: Int, catCols: IntArray, rng: SeededRng, strips: Int): Array<IntArray> {
        val regions = Array(side) { IntArray(side) { -1 } }
        val dirs = listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)

        // Region i owns the cat in row i, which is where its colour starts.
        for (r in 0 until side) regions[r][catCols[r]] = r

        val sizes = IntArray(side) { 1 }
        var unassigned = side * side - side

        // The straight bars are laid first, and the rest is grown around them.
        // The straight bars are laid first, and the rest is grown around them.
        // Bar i runs along its cat's row when i is even, down its column when odd.
        val stripRegions = rng.shuffled((0 until side).toList()).take(strips.coerceIn(0, side - 1)).toSet()
        for ((n, region) in stripRegions.withIndex()) {
            val r0 = region
            val c0 = catCols[r0]
            val extra = 1 + rng.nextInt(3)
            var added = 0
            if (n % 2 == 0) {
                var left = c0 - 1
                var right = c0 + 1
                while (added < extra) {
                    val goLeft = rng.nextBoolean()
                    when {
                        goLeft && left >= 0 && regions[r0][left] == -1 ->
                            regions[r0][left--] = region
                        right < side && regions[r0][right] == -1 ->
                            regions[r0][right++] = region
                        left >= 0 && regions[r0][left] == -1 ->
                            regions[r0][left--] = region
                        else -> break
                    }
                    sizes[region]++
                    unassigned--
                    added++
                }
            } else {
                var up = r0 - 1
                var down = r0 + 1
                while (added < extra) {
                    val goUp = rng.nextBoolean()
                    when {
                        goUp && up >= 0 && regions[up][c0] == -1 ->
                            regions[up--][c0] = region
                        down < side && regions[down][c0] == -1 ->
                            regions[down++][c0] = region
                        up >= 0 && regions[up][c0] == -1 ->
                            regions[up--][c0] = region
                        else -> break
                    }
                    sizes[region]++
                    unassigned--
                    added++
                }
            }
        }

        // What is left goes to whichever neighbouring region is smallest, so no
        // region dies young while another sprawls.
        var guard = side * side * 20
        while (unassigned > 0 && guard > 0) {
            guard--
            for (r in 0 until side) {
                for (c in 0 until side) {
                    if (regions[r][c] != -1) continue
                    var best = -1
                    for ((dr, dc) in dirs) {
                        val nr = r + dr
                        val nc = c + dc
                        if (nr !in 0 until side || nc !in 0 until side) continue
                        val neighbour = regions[nr][nc]
                        if (neighbour == -1 || neighbour in stripRegions) continue
                        if (best == -1 || sizes[neighbour] < sizes[best]) best = neighbour
                    }
                    if (best == -1) {
                        for ((dr, dc) in dirs) {
                            val nr = r + dr
                            val nc = c + dc
                            if (nr !in 0 until side || nc !in 0 until side) continue
                            val neighbour = regions[nr][nc]
                            if (neighbour != -1 && (best == -1 || sizes[neighbour] < sizes[best])) {
                                best = neighbour
                            }
                        }
                    }
                    if (best != -1) {
                        regions[r][c] = best
                        sizes[best]++
                        unassigned--
                    }
                }
            }
        }
        for (r in 0 until side) {
            for (c in 0 until side) {
                if (regions[r][c] == -1) regions[r][c] = 0
            }
        }
        return regions
    }

    /**
     * How many answers this coloured board has, up to [limit].
     *
     * A depth-first search with the obvious propagation: once a row is given a
     * cat, the squares that cat excludes — its column, the rows beside it, and
     * everything in its colour — lose their candidates. A row whose candidate
     * list runs out fails immediately and the search backtracks, which is what
     * makes the count finish quickly on boards of this size.
     *
     * Nothing about the true cats is handed to the search; it sees the colours
     * and the rules and no more.
     */
    fun countSolutions(side: Int, regions: Array<IntArray>, limit: Int = 2): Int {
        val candidates = Array(side) { r -> (0 until side).toMutableSet() }
        val colsTaken = BooleanArray(side)
        val coloursTaken = BooleanArray(side)
        val count = IntArray(1)
        solve(0, side, regions, candidates, colsTaken, coloursTaken, count, limit)
        return count[0]
    }

    private fun solve(
        row: Int,
        side: Int,
        regions: Array<IntArray>,
        candidates: Array<MutableSet<Int>>,
        colsTaken: BooleanArray,
        coloursTaken: BooleanArray,
        count: IntArray,
        limit: Int,
    ) {
        if (count[0] >= limit) return
        if (row == side) {
            count[0]++
            return
        }
        for (col in candidates[row].toList()) {
            val colour = regions[row][col]
            if (colsTaken[col] || coloursTaken[colour]) continue
            val undo = exclude(row, col, side, regions, candidates)
            if (undo != null) {
                colsTaken[col] = true
                coloursTaken[colour] = true
                solve(row + 1, side, regions, candidates, colsTaken, coloursTaken, count, limit)
                colsTaken[col] = false
                coloursTaken[colour] = false
                undo()
            }
            if (count[0] >= limit) return
        }
    }

    /**
     * Crosses out what the cat at [row],[col] forbids, and returns the function
     * that puts it back. Returns null if some row loses its last candidate,
     * which means this placement is a dead end.
     */
    private fun exclude(
        row: Int,
        col: Int,
        side: Int,
        regions: Array<IntArray>,
        candidates: Array<MutableSet<Int>>,
    ): (() -> Unit)? {
        val colour = regions[row][col]
        val saved = Array(side) { r -> candidates[r].toMutableSet() }
        var dead = false
        for (r in 0 until side) {
            if (r == row) continue
            candidates[r].remove(col)
            if (abs(r - row) == 1) {
                candidates[r].remove(col - 1)
                candidates[r].remove(col + 1)
            }
            candidates[r].removeAll { c -> regions[r][c] == colour }
            if (candidates[r].isEmpty()) dead = true
        }
        if (dead) {
            for (r in 0 until side) candidates[r] = saved[r]
            return null
        }
        return {
            for (r in 0 until side) candidates[r] = saved[r]
        }
    }

    /**
     * A complete puzzle: the colours, the answer, and a proof it is unique.
     *
     * Generation is rejection rather than construction — build a board, check it,
     * throw it away if the check fails — and the attempts walk forward from
     * [seed] so a seed that has a puzzle within a few tries gives the same one
     * every time.
     */
    fun generate(side: Int, seed: Long): MeowdokuPuzzle? {
        val base = (seed xor (seed ushr 32)).toInt()
        for (attempt in 0 until MAX_ATTEMPTS) {
            val rng = SeededRng(base + attempt * 7919)
            val catCols = placeCats(side, rng)
            val regions = growRegions(side, catCols, SeededRng(base * 31 + attempt * 104729), strips = side / 2)
            if (distinctColours(side, regions) != side) continue
            if (countSolutions(side, regions, limit = 2) != 1) continue
            return MeowdokuPuzzle(side, regions, catCols)
        }
        return null
    }

    private const val MAX_ATTEMPTS = 4000

    /** How many different colours a board actually shows. */
    private fun distinctColours(side: Int, regions: Array<IntArray>): Int =
        regions.flatMap { it.toList() }.distinct().size
}

/**
 * A board and its answer.
 *
 * The answer is stored rather than re-derived because the rules need it to
 * referee: a tap either lands a cat or loses a heart, and that is judged against
 * the solution, not against whether the player could have deduced it.
 */
data class MeowdokuPuzzle(
    val side: Int,
    /** Region id per square; ids run 0 until side. */
    val regions: Array<IntArray>,
    /** The column of the cat in each row. */
    val catCols: IntArray,
) {
    fun regionOf(row: Int, col: Int): Int = regions[row][col]

    /** Every colour id, in board order, for a legend or a palette. */
    val colours: List<Int> get() = (0 until side).toList()

    fun solutionSquares(): List<Pair<Int, Int>> =
        catCols.indices.map { it to catCols[it] }

    override fun equals(other: Any?): Boolean = other is MeowdokuPuzzle &&
        side == other.side &&
        regions.contentDeepEquals(other.regions) &&
        catCols.contentEquals(other.catCols)

    override fun hashCode(): Int = 31 * side + regions.contentDeepHashCode()
}

/**
 * A 32-bit linear congruential generator.
 *
 * Deliberately not [kotlin.random.Random]: that one is seeded per-JVM and can
 * change between releases, and a puzzle generator that drifts silently corrupts
 * saved games. This one is small, explicit, and the same everywhere.
 */
class SeededRng(seed: Int) {
    private var state = if (seed == 0) DEFAULT_SEED else seed

    /** The next 31 bits, as a non-negative int. */
    fun nextInt(): Int {
        state = state * MULTIPLIER + 1
        return (state ushr 1) and 0x7FFF_FFFF
    }

    /** A value in 0 until [bound], taken by rejection so it stays uniform. */
    fun nextInt(bound: Int): Int {
        require(bound > 0)
        while (true) {
            val n = nextInt()
            // 2^31 is a multiple of no useful number of squares, so a bare
            // modulus biases the low values; the slack is thrown and redrawn.
            if (n < Int.MAX_VALUE - (Int.MAX_VALUE % bound)) return n % bound
        }
    }

    fun nextBoolean(): Boolean = nextInt(2) == 0

    /** The same list every time for the same seed, in a different order. */
    fun <T> shuffled(items: List<T>): List<T> {
        val out = items.toMutableList()
        for (i in out.lastIndex downTo 1) {
            val j = nextInt(i + 1)
            val tmp = out[i]
            out[i] = out[j]
            out[j] = tmp
        }
        return out
    }

    private companion object {
        // The constants of the old VAX C library's `rand`, which are well tested
        // and give a period of the full 31 bits.
        const val MULTIPLIER = 1103515245
        const val DEFAULT_SEED = 0x5DEECE66D.toInt()
    }
}
