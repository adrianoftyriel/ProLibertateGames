package org.prolibertate.games.game.golf

import org.prolibertate.games.game.cards.Card
import org.prolibertate.games.game.cards.Rank
import org.prolibertate.games.game.cards.Suit
import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi

/**
 * A Golf opponent whose strength and temperament come from the seat's profile.
 *
 * MEDIUM (the default) takes a card off the discard pile when it is cheap or
 * completes a column, replaces its worst known card, and turns cards over when
 * it has nothing better to do. It never peeks at a face-down card — including
 * its own, which it genuinely does not know.
 *
 * EASY is pickier about the discard pile, closes the hole from a poor position
 * and sometimes makes a worse play than it saw. HARD keeps count of every card
 * it has seen (turned-over grids and the discard pile), values its unknown
 * cards at what is still unseen, and chooses each draw and placement by how
 * much it lowers its expected score, including the chance of completing a
 * column and whether closing the hole would leave it ahead.
 */
class GolfAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<GolfState, GolfMove> {

    /** The tuning the standard plan runs on. */
    private class Params(
        /** Take a discard worth this or less rather than gambling on the stock. */
        val discardAppetite: Int,
        /** Only close the hole out when the visible score is at or under this. */
        val closeOutBelow: Int,
    )

    override fun chooseMove(state: GolfState, seat: Int, legal: List<GolfMove>): GolfMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val move = when (state.phase) {
            GolfPhase.SETUP -> chooseReveal(state, seat, legal, profile)
            GolfPhase.DRAW -> chooseDraw(state, seat, legal, profile)
            GolfPhase.PLACE -> choosePlace(state, seat, legal, profile)
            else -> legal.first()
        }
        return if (move in legal) move else legal.first()
    }

    private fun paramsFor(level: AiLevel): Params = when (level) {
        AiLevel.EASY -> EASY
        else -> NORMAL
    }

    // -----------------------------------------------------------------------
    // Setup
    // -----------------------------------------------------------------------

    /**
     * Opening reveals are spread across columns. Two cards in the same column
     * tell you whether that column can be cancelled but nothing about the rest
     * of the board; one in each column leaves more of the grid legible.
     */
    private fun chooseReveal(
        state: GolfState,
        seat: Int,
        legal: List<GolfMove>,
        profile: AiProfile,
    ): GolfMove {
        val reveals = legal.filterIsInstance<RevealCard>()
        if (reveals.isEmpty()) return legal.first()
        val options = state.options

        // A distracted player turns over whatever is nearest.
        if (profile.slips()) return reveals[profile.random.nextInt(reveals.size)]

        val untouchedColumn = reveals.firstOrNull { move ->
            val column = move.index % options.cols
            (0 until options.rows).none { row ->
                state.revealed[seat][row * options.cols + column]
            }
        }
        return untouchedColumn ?: reveals.first()
    }

    // -----------------------------------------------------------------------
    // Drawing
    // -----------------------------------------------------------------------

    private fun chooseDraw(
        state: GolfState,
        seat: Int,
        legal: List<GolfMove>,
        profile: AiProfile,
    ): GolfMove {
        if (profile.level == AiLevel.HARD) return hardDraw(state, seat, legal, profile)

        val params = paramsFor(profile.level)
        val top = state.discard.lastOrNull()
        var take = false
        if (top != null && legal.contains(DrawFromDiscard)) {
            take = golfValue(top) <= params.discardAppetite ||
                completesColumn(state, seat, top) != null
        }
        // Easy sometimes flips its own decision.
        if (profile.slips() && legal.contains(DrawFromDiscard) && legal.contains(DrawFromStock)) take = !take
        if (take && legal.contains(DrawFromDiscard)) return DrawFromDiscard
        return if (legal.contains(DrawFromStock)) DrawFromStock else legal.first()
    }

    // -----------------------------------------------------------------------
    // Placing
    // -----------------------------------------------------------------------

    private fun choosePlace(
        state: GolfState,
        seat: Int,
        legal: List<GolfMove>,
        profile: AiProfile,
    ): GolfMove {
        if (profile.level == AiLevel.HARD) return hardPlace(state, seat, legal, profile)

        val best = standardPlace(state, seat, legal, paramsFor(profile.level))
        if (profile.level != AiLevel.EASY || !profile.slips()) return best

        // A lapse: turn something over or cover a face-down card instead.
        val alternatives = buildList<GolfMove> {
            addAll(legal.filterIsInstance<DiscardAndFlip>())
            addAll(legal.filterIsInstance<ReplaceCard>().filter { !state.revealed[seat][it.index] })
        }.filter { it != best }
        if (alternatives.isEmpty()) return best
        return alternatives[profile.random.nextInt(alternatives.size)]
    }

    private fun standardPlace(
        state: GolfState,
        seat: Int,
        legal: List<GolfMove>,
        params: Params,
    ): GolfMove {
        val drawn = state.drawn ?: return legal.first()
        val replacements = legal.filterIsInstance<ReplaceCard>()
        val flips = legal.filterIsInstance<DiscardAndFlip>()

        // Completing a column wipes out both cards, which beats any swap on value.
        completesColumn(state, seat, drawn)?.let { index ->
            replacements.firstOrNull { it.index == index }?.let { return it }
        }

        // Otherwise trade out the worst card we can actually see.
        val knownWorst = replacements
            .filter { state.revealed[seat][it.index] }
            .maxByOrNull { golfValue(state.grids[seat][it.index]) }

        if (knownWorst != null) {
            val currentValue = golfValue(state.grids[seat][knownWorst.index])
            if (golfValue(drawn) < currentValue) return knownWorst
        }

        // On the last face-down card, turning it over ends the hole for
        // everyone. Only do that from a position worth defending; otherwise
        // line up the putt and wait for a better card.
        if (legal.contains(DiscardOnly)) {
            val showing = state.grids[seat].indices
                .filter { state.revealed[seat][it] }
                .sumOf { golfValue(state.grids[seat][it]) }
            if (showing > params.closeOutBelow) return DiscardOnly
        }

        // Nothing worth swapping: throw it and turn something over instead,
        // which at least buys information.
        if (flips.isNotEmpty()) return flips.first()

        // Forced to place it — cover a face-down card rather than a good one.
        val hidden = replacements.firstOrNull { !state.revealed[seat][it.index] }
        return hidden ?: knownWorst ?: replacements.first()
    }

    /** A grid slot where this card would complete a matching column. */
    private fun completesColumn(
        state: GolfState,
        seat: Int,
        card: Card,
    ): Int? {
        val options = state.options
        for (col in 0 until options.cols) {
            val line = (0 until options.rows).map { it * options.cols + col }
            // Every other cell in the column must already show this rank.
            for (target in line) {
                val others = line.filter { it != target }
                val allMatch = others.all { index ->
                    state.revealed[seat][index] && state.grids[seat][index].rank == card.rank
                }
                if (allMatch && others.isNotEmpty()) return target
            }
        }
        return null
    }

    // -----------------------------------------------------------------------
    // Hard
    // -----------------------------------------------------------------------

    /**
     * What this seat knows about the hole: the cards in every turned-over cell,
     * the discard pile and (on its own turn) the card in its hand. Everything
     * else — face-down cells and the stock — is valued at the average of the
     * cards not yet seen.
     */
    private class Board(private val state: GolfState, seat: Int) {
        val options = state.options
        private val counts = HashMap<Rank, Int>()
        private val unseenTotal: Int
        val unknownValue: Double
        private val lines: List<List<Int>>

        init {
            val copies = if (options.playerCount * options.gridSize > 24) 2 else 1
            Rank.standard.forEach { counts[it] = 4 * copies }
            fun see(card: Card) {
                counts[card.rank] = maxOf(0, (counts[card.rank] ?: 0) - 1)
            }
            state.grids.forEachIndexed { player, grid ->
                grid.forEachIndexed { index, card -> if (state.revealed[player][index]) see(card) }
            }
            state.discard.forEach { see(it) }
            if (seat == state.turn) state.drawn?.let { see(it) }

            unseenTotal = counts.values.sum()
            unknownValue = if (unseenTotal == 0) {
                5.0
            } else {
                counts.entries.sumOf { (rank, n) -> n * valueOf(rank).toDouble() } / unseenTotal
            }

            val columns = (0 until options.cols).map { col -> (0 until options.rows).map { it * options.cols + col } }
            val rows = if (options.rows == 3) {
                (0 until options.rows).map { row -> (0 until options.cols).map { row * options.cols + it } }
            } else {
                emptyList()
            }
            lines = columns + rows
        }

        fun valueOf(rank: Rank): Int = golfValue(Card(rank, Suit.SPADES))

        private fun chanceOf(rank: Rank): Double =
            if (unseenTotal == 0) 0.0 else (counts[rank] ?: 0).toDouble() / unseenTotal

        /** A seat's cells as far as this seat can see them; null is a face-down card. */
        fun cellsOf(player: Int): List<Card?> =
            state.grids[player].mapIndexed { index, card -> if (state.revealed[player][index]) card else null }

        /** Expected score of a grid, counting the chance that an unknown cell completes a line. */
        fun expected(cells: List<Card?>): Double {
            val cancelled = BooleanArray(cells.size)
            for (line in lines) {
                val line0 = line.map { cells[it] }
                if (line0.all { it != null } && line0.map { it!!.rank }.distinct().size == 1) {
                    line.forEach { cancelled[it] = true }
                }
            }
            var total = 0.0
            for (index in cells.indices) {
                if (cancelled[index]) continue
                val card = cells[index]
                total += if (card != null) golfValue(card).toDouble() else unknownValue
            }
            for (line in lines) {
                if (line.any { cancelled[it] }) continue
                val unknown = line.filter { cells[it] == null }
                if (unknown.size != 1) continue
                val known = line.mapNotNull { cells[it] }
                if (known.isEmpty() || known.map { it.rank }.distinct().size != 1) continue
                val rank = known.first().rank
                total -= chanceOf(rank) * (known.sumOf { golfValue(it) } + valueOf(rank))
            }
            return total
        }

        /** Unseen ranks and how many of each remain, for averaging over a stock draw. */
        fun unseenRanks(): List<Pair<Rank, Int>> = counts.entries.filter { it.value > 0 }.map { it.key to it.value }

        /** How likely turning over [index] is to finish a line that already shows one rank. */
        fun matchHope(cells: List<Card?>, index: Int): Double {
            var best = 0.0
            for (line in lines) {
                if (index !in line) continue
                val others = line.filter { it != index }
                val known = others.mapNotNull { cells[it] }
                if (known.size != others.size || known.isEmpty()) continue
                if (known.map { it.rank }.distinct().size != 1) continue
                val rank = known.first().rank
                best = maxOf(best, chanceOf(rank) * (known.sumOf { golfValue(it) } + valueOf(rank)))
            }
            return best
        }
    }

    private fun effectiveBoldness(state: GolfState, seat: Int, profile: AiProfile): Double {
        // Well behind late in the match: take more chances.
        val holesLeft = state.options.holes - state.hole - 1
        val best = (0 until state.options.playerCount).filter { it != seat }.minOf { state.scores[it] }
        val behind = state.scores[seat] - best
        return profile.style.boldness + if (holesLeft <= 2 && behind > 8) 0.3 else 0.0
    }

    /** Scores one way of using the card in hand: lower grid score, more information, less risk. */
    private class Planner(
        val state: GolfState,
        val seat: Int,
        val board: Board,
        val boldness: Double,
        val spite: Double,
    ) {
        private val cells = board.cellsOf(seat)
        private val before = board.expected(cells)
        private val hidden = cells.count { it == null }
        private val finalTurn = state.closedBy != null
        private val rivalBest: Double = (0 until state.options.playerCount)
            .filter { it != seat }
            .minOfOrNull { board.expected(board.cellsOf(it)) } ?: before

        private fun closePenalty(after: Double): Double {
            if (finalTurn) return 0.0
            val margin = 2.0 - 2.0 * boldness
            return maxOf(0.0, after - (rivalBest - margin)) * 0.8
        }

        private fun handoff(drawn: Card): Double =
            maxOf(0.0, 3.0 - golfValue(drawn)) * 0.15 * (1.0 + spite)

        private fun flipBonus(index: Int): Double =
            if (finalTurn || hidden <= 1) 0.0 else 0.35 + 0.5 * board.matchHope(cells, index)

        /** Utility of [move] with [drawn] in hand; higher is better. */
        fun utility(move: GolfMove, drawn: Card): Double = when (move) {
            is ReplaceCard -> {
                val after = cells.toMutableList().also { it[move.index] = drawn }
                val closes = hidden == 1 && cells[move.index] == null
                val afterScore = board.expected(after)
                before - afterScore - if (closes) closePenalty(afterScore) else 0.0
            }

            is DiscardAndFlip -> {
                val closes = hidden == 1
                flipBonus(move.index) - handoff(drawn) - if (closes) closePenalty(before) else 0.0
            }

            is DiscardOnly -> -handoff(drawn)
            else -> Double.NEGATIVE_INFINITY
        }

        /** The moves open to a card in hand, standing in for the legal list during look-ahead. */
        fun candidates(fromDiscard: Boolean, putt: Boolean): List<GolfMove> = buildList {
            for (index in cells.indices) add(ReplaceCard(index))
            if (!fromDiscard) {
                for (index in cells.indices) if (cells[index] == null) add(DiscardAndFlip(index))
                if (putt && hidden == 1) add(DiscardOnly)
            }
        }
    }

    private fun planner(state: GolfState, seat: Int, profile: AiProfile): Planner {
        val board = Board(state, seat)
        return Planner(state, seat, board, effectiveBoldness(state, seat, profile), profile.style.spite)
    }

    private fun hardDraw(
        state: GolfState,
        seat: Int,
        legal: List<GolfMove>,
        profile: AiProfile,
    ): GolfMove {
        val top = state.discard.lastOrNull()
        val canStock = legal.contains(DrawFromStock)
        val canDiscard = legal.contains(DrawFromDiscard) && top != null
        if (!canDiscard) return if (canStock) DrawFromStock else legal.first()
        if (!canStock) return DrawFromDiscard

        val plan = planner(state, seat, profile)
        val putt = state.options.lineUpFinalPutt

        // The discard has to be used, so it is only as good as its best replacement.
        val takeUtility = plan.candidates(fromDiscard = true, putt = putt)
            .maxOf { plan.utility(it, top!!) } +
            profile.style.spite * 0.3 * maxOf(0, 4 - golfValue(top!!))

        // The stock is a gamble on the average of what is left, but can be thrown back.
        val ranks = plan.board.unseenRanks()
        val total = ranks.sumOf { it.second }
        val stockUtility = if (total == 0) {
            Double.NEGATIVE_INFINITY
        } else {
            val moves = plan.candidates(fromDiscard = false, putt = putt)
            ranks.sumOf { (rank, n) ->
                val sample = Card(rank, Suit.SPADES)
                n * moves.maxOf { plan.utility(it, sample) }
            } / total
        }

        // A bold seat wants a clear edge before it passes up the unknown card.
        val take = takeUtility - plan.boldness * 0.4 > stockUtility
        return if (take) DrawFromDiscard else DrawFromStock
    }

    private fun hardPlace(
        state: GolfState,
        seat: Int,
        legal: List<GolfMove>,
        profile: AiProfile,
    ): GolfMove {
        val drawn = state.drawn ?: return legal.first()
        val plan = planner(state, seat, profile)
        val options = legal.filter { it is ReplaceCard || it is DiscardAndFlip || it is DiscardOnly }
        if (options.isEmpty()) return legal.first()
        return options.maxBy { plan.utility(it, drawn) }
    }

    private companion object {
        private val EASY = Params(discardAppetite = 2, closeOutBelow = 30)
        private val NORMAL = Params(discardAppetite = 5, closeOutBelow = 16)
    }
}
