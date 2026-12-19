package org.prolibertate.games.ui

import org.prolibertate.games.i18n.Str
import org.prolibertate.games.i18n.Plr

import org.prolibertate.games.i18n.AppText
import org.prolibertate.games.game.engine.SavedMatch
import org.prolibertate.games.game.engine.colourLogLine

/** How long ago something happened, in the words a person would use. */
fun agoText(nowMillis: Long, thenMillis: Long): String {
    val seconds = ((nowMillis - thenMillis) / 1000).coerceAtLeast(0)
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    return when {
        seconds < 45 -> AppText.get(Str.shell_ago_now)
        minutes < 2 -> AppText.get(Str.shell_ago_minute)
        minutes < 60 -> AppText.plural(Plr.shell_ago_minutes, minutes.toInt(), minutes.toInt())
        hours < 2 -> AppText.get(Str.shell_ago_hour)
        hours < 24 -> AppText.plural(Plr.shell_ago_hours, hours.toInt(), hours.toInt())
        days < 2 -> AppText.get(Str.shell_ago_yesterday)
        else -> AppText.plural(Plr.shell_ago_days, days.toInt(), days.toInt())
    }
}

/** "Chess · saved 5 minutes ago" for a menu line. */
fun savedLine(title: String, match: SavedMatch, nowMillis: Long): String =
    AppText.get(Str.shell_saved_line, title, agoText(nowMillis, match.savedAtMillis))

/** The saved summary with "Seat 2" / "Team 1" worded as colours, whatever version wrote it. */
fun SavedMatch.displaySummary(): String =
    colourLogLine(summary, gameId) { seat -> config.seats.firstOrNull { it.seat == seat }?.team ?: seat }
