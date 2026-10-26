package org.prolibertate.games.ui

import org.prolibertate.games.game.engine.SavedMatch

/** How long ago something happened, in the words a person would use. */
fun agoText(nowMillis: Long, thenMillis: Long): String {
    val seconds = ((nowMillis - thenMillis) / 1000).coerceAtLeast(0)
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        seconds < 45 -> "just now"
        minutes < 2 -> "a minute ago"
        minutes < 60 -> "$minutes minutes ago"
        hours < 2 -> "an hour ago"
        hours < 24 -> "$hours hours ago"
        days < 2 -> "yesterday"
        else -> "$days days ago"
    }
}

/** "Chess · saved 5 minutes ago" for a menu line. */
fun savedLine(title: String, match: SavedMatch, nowMillis: Long): String =
    "$title · saved ${agoText(nowMillis, match.savedAtMillis)}"
