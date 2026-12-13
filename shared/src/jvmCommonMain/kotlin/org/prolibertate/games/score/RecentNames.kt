package org.prolibertate.games.score

/** The short list of names offered when a column is being named. */
object RecentNames {
    const val LIMIT = 10

    /**
     * [name] moved to the front of [names], trimmed, with any earlier copy
     * (compared ignoring case) dropped and the list cut to [LIMIT]. A blank name
     * leaves the list as it was.
     */
    fun with(names: List<String>, name: String): List<String> {
        val typed = name.trim()
        if (typed.isEmpty()) return names
        return (listOf(typed) + names.filterNot { it.equals(typed, ignoreCase = true) }).take(LIMIT)
    }
}
