package org.prolibertate.games.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import org.prolibertate.games.platform.DataStoreKeyValueStore

fun SettingsRepository(dataStore: DataStore<Preferences>): SettingsRepository =
    SettingsRepository(DataStoreKeyValueStore(dataStore))

fun YahtzeeStatsRepository(dataStore: DataStore<Preferences>): YahtzeeStatsRepository =
    YahtzeeStatsRepository(DataStoreKeyValueStore(dataStore))
