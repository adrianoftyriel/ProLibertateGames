package org.prolibertate.games.game.meowdoku

import org.prolibertate.games.game.engine.GameAi

/**
 * Plays the board for the one seat.
 *
 * Like peg solitaire's AI, nothing normally asks it to: the single seat belongs
 * to the person holding the phone. It exists because an empty seat has to be
 * playable by something, and because "the computer can finish this board" is a
 * property worth testing — a generated puzzle that only a human could unpack is
 * a broken promise about uniqueness.
 *
 * It reads the answer from the state. The rules hold it, the seat is alone with
 * it, and a solver that deduced its way there would be the same length as the
 * hint engine in the original game without making this seat any more honest.
 */
object MeowdokuAi : GameAi<MeowdokuState, MeowdokuMove> {

    override fun chooseMove(
        state: MeowdokuState,
        seat: Int,
        legal: List<MeowdokuMove>,
    ): MeowdokuMove {
        require(legal.isNotEmpty()) { "No move available" }
        val places = legal.filterIsInstance<PlaceCat>().associateBy { it.square }

        // The first cat still missing. A pencil cross in front of it is the
        // player's own note being wrong, so erase it; a hint spends one token
        // and reveals the square regardless.
        for (row in 0 until state.side) {
            val missing = state.cats.none { it.row == row }
            if (!missing) continue
            val square = Square(row, state.catCols[row])
            places[square]?.let { return it }
            if (square in state.marks) {
                if (TakeHint in legal && state.hintsLeft > 0) return TakeHint
                legal.filterIsInstance<TogglePencil>()
                    .firstOrNull { it.square == square }
                    ?.let { return it }
            }
        }

        return legal.first()
    }
}
