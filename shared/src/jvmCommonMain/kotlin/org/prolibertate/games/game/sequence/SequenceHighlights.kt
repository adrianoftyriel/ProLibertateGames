package org.prolibertate.games.game.sequence

import org.prolibertate.games.game.cards.Card

/**
 * How a square is marked for the local player. Declaration order is priority:
 * when several moves reach one square the later entry wins.
 */
enum class CellMark {
    NONE,

    /** Reachable only by a two-eyed jack (wild): every empty square, so kept faint. */
    JACK_PLACE,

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
 * (empty off-turn, so an opponent's turn marks nothing).
 *
 * Squares reachable by any card in hand are marked as available; squares the
 * [selected] card specifically can reach are marked more strongly. A selection
 * with no legal board move (a dead card, or a card no longer in hand) adds
 * nothing. Squares with no mark are absent from the map.
 */
fun sequenceCellMarks(legal: List<SequenceMove>, selected: Card?): Map<Int, CellMark> {
    val marks = HashMap<Int, CellMark>()
    fun mark(cell: Int, mark: CellMark) {
        val existing = marks[cell]
        if (existing == null || mark > existing) marks[cell] = mark
    }
    for (move in legal) {
        when (move) {
            is PlaceChip -> mark(
                move.cell,
                when {
                    move.card == selected -> CellMark.SELECTED_PLACE
                    isTwoEyedJack(move.card) -> CellMark.JACK_PLACE
                    else -> CellMark.PLAY
                },
            )

            is RemoveChip -> mark(
                move.cell,
                if (move.card == selected) CellMark.SELECTED_REMOVE else CellMark.JACK_REMOVE,
            )

            is ExchangeDeadCard -> Unit
        }
    }
    return marks
}
