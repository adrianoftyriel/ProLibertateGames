package org.prolibertate.games.score

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Keeps the score sheet across the app being left, backgrounded or killed.
 *
 * A scorekeeper that forgets the tally because somebody took a phone call is
 * worse than a pencil, so the sheet is written on every change and read back at
 * the top of the screen.
 */
class ScorekeeperRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val SHEET = stringPreferencesKey("sheet")
        val RECENT_NAMES = stringPreferencesKey("recent_names")
    }

    // Unknown keys are ignored so a sheet written by a newer build can still be
    // read by an older one — the alternative is losing a game in progress to a
    // channel switch.
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    val sheet: Flow<ScoreSheet> = dataStore.data.map { prefs ->
        prefs[Keys.SHEET]
            ?.let { stored -> runCatching { json.decodeFromString<ScoreSheet>(stored) }.getOrNull() }
            ?: ScoreSheet()
    }

    /** The names last used on a sheet, most recent first, for the rename dialog. */
    val recentNames: Flow<List<String>> = dataStore.data.map { prefs ->
        prefs[Keys.RECENT_NAMES]
            ?.let { stored ->
                runCatching { json.decodeFromString<List<String>>(stored) }.getOrNull()
            }
            ?: emptyList()
    }

    suspend fun rememberName(name: String) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_NAMES]
                ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
                .orEmpty()
            prefs[Keys.RECENT_NAMES] = json.encodeToString(RecentNames.with(current, name))
        }
    }

    suspend fun save(sheet: ScoreSheet) {
        dataStore.edit { it[Keys.SHEET] = json.encodeToString(sheet) }
    }
}
