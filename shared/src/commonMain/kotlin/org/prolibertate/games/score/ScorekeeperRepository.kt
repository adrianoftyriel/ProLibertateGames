package org.prolibertate.games.score

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.platform.KeyValueStore

/**
 * Keeps the score sheet across the app being left, backgrounded or killed.
 *
 * A scorekeeper that forgets the tally because somebody took a phone call is
 * worse than a pencil, so the sheet is written on every change and read back at
 * the top of the screen.
 */
class ScorekeeperRepository(private val store: KeyValueStore) {

    private object Keys {
        const val SHEET = "sheet"
        const val RECENT_NAMES = "recent_names"
    }

    // Unknown keys are ignored so a sheet written by a newer build can still be
    // read by an older one — the alternative is losing a game in progress to a
    // channel switch.
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    val sheet: Flow<ScoreSheet> = store.data.map { prefs ->
        prefs.getString(Keys.SHEET)
            ?.let { stored -> runCatching { json.decodeFromString<ScoreSheet>(stored) }.getOrNull() }
            ?: ScoreSheet()
    }

    /** The names last used on a sheet, most recent first, for the rename dialog. */
    val recentNames: Flow<List<String>> = store.data.map { prefs ->
        prefs.getString(Keys.RECENT_NAMES)
            ?.let { stored ->
                runCatching { json.decodeFromString<List<String>>(stored) }.getOrNull()
            }
            ?: emptyList()
    }

    suspend fun rememberName(name: String) {
        store.edit { prefs ->
            val current = prefs.getString(Keys.RECENT_NAMES)
                ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
                .orEmpty()
            prefs.setString(Keys.RECENT_NAMES, json.encodeToString(RecentNames.with(current, name)))
        }
    }

    suspend fun save(sheet: ScoreSheet) {
        store.edit { it.setString(Keys.SHEET, json.encodeToString(sheet)) }
    }
}
