package org.prolibertate.games.game.sequence

/** Whose move it was at one moment, and whether the game was already decided. */
data class TurnObservation(val turn: Int, val over: Boolean)

/**
 * Whether to announce "your turn" on seeing [current] after [previous].
 *
 * Only multiplayer games (tables with more than one human) announce turns;
 * solo games against computer opponents skip the splash. Only the step *into*
 * the local seat's turn counts: the first look at a game that opens on our
 * turn (previous is null), or a change from someone else's turn to ours.
 * Further updates within our own turn (a dead-card exchange, a reveal, a
 * recomposition) leave the turn unchanged and announce nothing, and a finished
 * game never announces.
 */
fun shouldAnnounceTurn(
    previous: TurnObservation?,
    current: TurnObservation,
    localSeat: Int,
    multiplayer: Boolean = true,
): Boolean =
    multiplayer && !current.over && current.turn == localSeat && previous?.turn != localSeat

fun SequenceState.turnObservation(): TurnObservation =
    TurnObservation(turn, over = phase != SequencePhase.PLAYING || winner != null)
