package org.prolibertate.games.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How a screen's "End game" button tells the table to forget the saved game.
 *
 * Leaving a table keeps its position so it can be resumed; ending one on purpose
 * does not. The two arrive at the screen as the same "go back", so the
 * difference is carried here instead: [PlayScreen] provides one handle, the match
 * it builds says what ending means for it by setting [onEnd], and each End-game
 * dialog calls [end] before it leaves.
 */
class EndGameHandle {
    /** Set by the table once it knows how to forget its own saved position. */
    var onEnd: () -> Unit = {}

    fun end() = onEnd()
}

val LocalEndGameHandle = staticCompositionLocalOf { EndGameHandle() }
