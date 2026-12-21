package org.prolibertate.games.game.sequence

import org.prolibertate.games.game.cards.Card

/**
 * How a square is marked for the local player. Declaration order is priority:
 * when several moves reach one square the later entry wins.
 */
enum class CellMark {
    NONE,

    /** Reachable only by a one-eyed jack: an opposing chip that can be removed. */
    JACK_REMOVE,

    /** A square a normal card in hand can claim. */
    PLAY,

    /** The selected card would place a chip here. */
    SELECTED_PLACE,

    /** The selected card (a one-eyed jack) would remove the chip here. */
    SELECTED_REMOVE,
}

/**
 * Marks for every square the local player can act on, from their [legal] moves
 * (or, off-turn, the preview from [sequenceViewMoves]).
 *
 * Squares reachable by any normal card or one-eyed jack in hand are marked as
 * available; squares the [selected] card specifically can reach are marked more
 * strongly. Wild cards (two-eyed jacks) are deliberately not highlighted, since
 * they can claim every open square and would light up the whole board. A
 * selection with no legal board move (a dead card, a wild card, or a card no
 * longer in hand) adds nothing. Squares with no mark are absent from the map.
 */
fun sequenceCellMarks(legal: List<SequenceMove>, selected: Card?): Map<Int, CellMark> {
    val marks = HashMap<Int, CellMark>()
    fun mark(cell: Int, mark: CellMark) {
        val existing = marks[cell]
        if (existing == null || mark > existing) marks[cell] = mark
    }
    for (move in legal) {
        when (move) {
            is PlaceChip -> {
                if (isTwoEyedJack(move.card)) continue
                mark(
                    move.cell,
                    if (move.card == selected) CellMark.SELECTED_PLACE else CellMark.PLAY,
                )
            }

            is RemoveChip -> mark(
                move.cell,
                if (move.card == selected) CellMark.SELECTED_REMOVE else CellMark.JACK_REMOVE,
            )

            is ExchangeDeadCard -> Unit
        }
    }
    return marks
}

/** True while [seat] is the one to move in a game still being played. */
fun isSeatsTurn(state: SequenceState, seat: Int): Boolean =
    state.phase == SequencePhase.PLAYING && state.winner == null && state.turn == seat

/**
 * The moves whose squares the board should mark for [seat]. On their own turn
 * that is exactly [legal]; off-turn [legal] is empty, so the marks come from the
 * cards in hand instead (against the board as it stands), letting the player
 * plan while opponents play. Nothing is marked once the game is over.
 *
 * These are for display only. Submitting a move still goes through [legal], which
 * is empty off-turn, so a tap on a previewed square can never play anything.
 */
fun sequenceViewMoves(state: SequenceState, seat: Int, legal: List<SequenceMove>): List<SequenceMove> = when {
    state.phase != SequencePhase.PLAYING || state.winner != null -> emptyList()
    state.turn == seat -> legal
    else -> SequenceRules.movesForHand(state, seat)
}

/**
 * The square whose chip is lifted to show the card underneath, after a tap on
 * [tapped] that was not a move. Tapping the revealed chip again hides it; tapping
 * an empty square just dismisses any reveal, since there is no chip to lift.
 */
fun toggleReveal(revealed: Int?, tapped: Int, chips: List<Int>): Int? =
    if (tapped == revealed || chips.getOrElse(tapped) { NO_TEAM } == NO_TEAM) null else tapped

/** [revealed] if a chip still sits there, otherwise null (it was removed or the board changed). */
fun activeReveal(revealed: Int?, chips: List<Int>): Int? =
    revealed?.takeIf { chips.getOrElse(it) { NO_TEAM } != NO_TEAM }

/**
 * The one-eyed jack removal a tap on [tapped] would play, or null if there is none.
 * [legal] is empty off-turn and lists RemoveChip only for removable chips (opponent,
 * not locked), so this covers off-turn, own/locked chips and having no jack at once.
 * A selected jack wins; otherwise any one-eyed jack in [hand] that can remove there.
 */
fun removalForTap(legal: List<SequenceMove>, hand: List<Card>, selected: Card?, tapped: Int): RemoveChip? {
    val options = legal.filterIsInstance<RemoveChip>()
        .filter { it.cell == tapped && isOneEyedJack(it.card) && it.card in hand }
    return options.firstOrNull { it.card == selected } ?: options.firstOrNull()
}

/** Board-tap state: which chip is lifted and which removal (if any) awaits confirmation. */
data class RevealState(val revealed: Int? = null, val pending: RemoveChip? = null)

/**
 * State after a tap on [tapped] that was not a placement. A removable chip (one for
 * which [removal] is non-null) is revealed and queues a confirmation; any other tap
 * reveals as [toggleReveal] does with no confirmation. Tapping the revealed chip again
 * dismisses both, and any previous pending removal is always replaced.
 */
fun tapCell(state: RevealState, tapped: Int, chips: List<Int>, removal: RemoveChip?): RevealState {
    val revealed = toggleReveal(state.revealed, tapped, chips)
    return RevealState(revealed, if (revealed != null) removal else null)
}

/** Confirming submits the pending removal and clears everything. */
fun confirmRemoval(state: RevealState): Pair<RemoveChip?, RevealState> = state.pending to RevealState()

/** Cancelling drops the confirmation and the reveal without playing the jack. */
fun cancelRemoval(): RevealState = RevealState()

/**
 * [pending] only while it is still a legal move on a chip that is still there; a stale
 * one (board changed, turn passed, card left the hand) is dropped.
 */
fun activePending(pending: RemoveChip?, chips: List<Int>, legal: List<SequenceMove>): RemoveChip? =
    pending?.takeIf { chips.getOrElse(it.cell) { NO_TEAM } != NO_TEAM && it in legal }
