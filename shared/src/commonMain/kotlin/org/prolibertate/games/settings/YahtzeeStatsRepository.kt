package org.prolibertate.games.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.prolibertate.games.game.yahtzee.YahtzeeComparison
import org.prolibertate.games.game.yahtzee.YahtzeeRecord
import org.prolibertate.games.game.yahtzee.compareToHistory

/** The local player's finished Yahtzee games, newest last, kept to the last [KEEP]. */
class YahtzeeStatsRepository(private val dataStore: DataStore<Preferences>) {

    private val key = stringPreferencesKey("games")
    private val json = Json { ignoreUnknownKeys = true }

    private fun decode(stored: String?): List<YahtzeeRecord> =
        stored?.let { runCatching { json.decodeFromString<List<YahtzeeRecord>>(it) }.getOrNull() }
            .orEmpty()

    /** Compares [record] with every earlier game, then adds it to the history. */
    suspend fun finish(record: YahtzeeRecord): YahtzeeComparison {
        val previous = decode(dataStore.data.first()[key])
        dataStore.edit {
            it[key] = json.encodeToString((previous + record).takeLast(KEEP))
        }
        return compareToHistory(previous, record)
    }

    private companion object {
        const val KEEP = 500
    }
}
