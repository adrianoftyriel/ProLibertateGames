package org.prolibertate.games.game.sequence

import org.prolibertate.games.game.engine.AiLevel
import org.prolibertate.games.game.engine.AiProfile
import org.prolibertate.games.game.engine.AiProfiles
import org.prolibertate.games.game.engine.GameAi

/**
 * A heuristic Sequence opponent.
 *
 * It scores every legal placement by how much it advances one of its own runs
 * and how badly it spoils an opponent's, holds its jacks back until they are
 * worth spending, and never looks at anyone's hand.
 *
 * Per seat, from [profiles]: Easy mostly ignores your runs, burns its one-eyed
 * jacks on anything and sometimes settles for a lesser square; Hard blocks hard,
 * saves jacks for real threats, always takes a completed run and always stops
 * one that is one square from done. Boldness leans towards building over
 * blocking and spite the other way round.
 */
class SequenceAi(private val profiles: AiProfiles = AiProfiles.DEFAULT) :
    GameAi<SequenceState, SequenceMove> {

    /** The numbers one seat plays with, worked out from its level and style. */
    private class Tuning(
        val ownWeight: Double,
        val blockWeight: Double,
        val jackPatience: Double,
        val finishing: Boolean,
    )

    private fun tuningOf(profile: AiProfile): Tuning {
        val (block, patience) = when (profile.level) {
            AiLevel.EASY -> 1.0 to 0.0
            AiLevel.MEDIUM -> 3.0 to 3.0
            AiLevel.HARD -> 5.0 to 4.0
        }
        val style = profile.style
        val easy = profile.level == AiLevel.EASY
        return Tuning(
            ownWeight = 4.0 + style.boldness,
            blockWeight = block - style.boldness * 0.8 + style.spite * 2.0,
            // Only a seat that is paying attention changes its mind about jacks.
            jackPatience = if (easy) patience else patience + style.boldness - style.spite,
            finishing = profile.level == AiLevel.HARD,
        )
    }

    override fun chooseMove(
        state: SequenceState,
        seat: Int,
        legal: List<SequenceMove>,
    ): SequenceMove {
        require(legal.isNotEmpty()) { "No legal move for seat $seat" }
        val profile = profiles.of(seat)
        val tuning = tuningOf(profile)
        val team = state.teamOf(seat)

        // Clearing a dead card is free value when nothing better is on offer.
        val exchange = legal.filterIsInstance<ExchangeDeadCard>().firstOrNull()
        if (exchange != null && legal.none { it is PlaceChip }) return exchange

        val placements = legal
            .filterIsInstance<PlaceChip>()
            .map { it to scorePlacement(state, it, team, tuning) }
            .sortedByDescending { it.second }
            .map { it.first }
        val best = if (placements.isEmpty()) {
            null
        } else if (tuning.finishing) {
            // A run that completes, or a run of the opponent's that would, is
            // never something to be talked out of.
            placements.first()
        } else {
            // Easy only: the others never slip. Only the better few are in play,
            // so a slip is a weaker square rather than a wasted card.
            profile.pick(placements.take(4))
        }

        val removal = legal
            .filterIsInstance<RemoveChip>()
            .maxByOrNull { threatAt(state, it.cell, state.chips[it.cell]) }

        // Spend a one-eyed jack only on a genuinely dangerous chip.
        if (removal != null) {
            val threat = threatAt(state, removal.cell, state.chips[removal.cell])
            if (threat >= tuning.jackPatience && !profile.slips()) return removal
        }

        return best ?: removal ?: exchange ?: legal.first()
    }

    /**
     * Rates placing a chip: how long a run it joins for us, plus how much of an
     * opponent's run it interrupts. Wild jacks are discounted so they are not
     * burned on an ordinary square.
     */
    private fun scorePlacement(
        state: SequenceState,
        move: PlaceChip,
        team: Int,
        tuning: Tuning,
    ): Double {
        val ours = runPotential(state, move.cell, team)
        val theirs = (0 until state.options.teamCount)
            .filter { it != team }
            .maxOfOrNull { runPotential(state, move.cell, it) }
            ?: 0

        var score = ours * tuning.ownWeight + theirs * tuning.blockWeight
        if (tuning.finishing) {
            // A potential of five through this square means placing here
            // completes the run (for whoever places it).
            if (ours >= RUN_LENGTH) score += 100.0
            if (theirs >= RUN_LENGTH) score += 60.0 else if (theirs == RUN_LENGTH - 1) score += 8.0
        }
        // Central squares sit on more possible lines than edge squares.
        val row = SequenceBoard.rowOf(move.cell)
        val col = SequenceBoard.colOf(move.cell)
        score += 4 - (kotlin.math.abs(row - 4) + kotlin.math.abs(col - 4)) / 2
        if (isTwoEyedJack(move.card)) score -= 12
        return score
    }

    /**
     * The best run this team could still build through [cell]: the highest
     * count of friendly-or-free squares in any five-window containing it, once
     * windows blocked by an opponent are discarded.
     */
    private fun runPotential(state: SequenceState, cell: Int, team: Int): Int {
        val row = SequenceBoard.rowOf(cell)
        val col = SequenceBoard.colOf(cell)
        var best = 0

        for ((dr, dc) in DIRECTIONS) {
            for (offset in -(RUN_LENGTH - 1)..0) {
                var count = 0
                var blocked = false
                for (step in 0 until RUN_LENGTH) {
                    val r = row + (offset + step) * dr
                    val c = col + (offset + step) * dc
                    if (r !in 0 until BOARD_SIZE || c !in 0 until BOARD_SIZE) {
                        blocked = true
                        break
                    }
                    val target = SequenceBoard.cellAt(r, c)
                    val occupant = state.chips[target]
                    when {
                        SequenceBoard.isCorner(target) -> count++
                        target == cell -> count++
                        occupant == team -> count++
                        occupant == NO_TEAM -> Unit
                        else -> {
                            blocked = true
                        }
                    }
                    if (blocked) break
                }
                if (!blocked && count > best) best = count
            }
        }
        return best
    }

    /** How close [team] is to completing a run through [cell]. */
    private fun threatAt(state: SequenceState, cell: Int, team: Int): Int =
        if (team == NO_TEAM) 0 else runPotential(state, cell, team)

    private companion object {
        val DIRECTIONS = listOf(1 to 0, 0 to 1, 1 to 1, 1 to -1)
    }
}
