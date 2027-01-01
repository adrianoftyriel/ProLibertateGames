package org.prolibertate.games.score

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import org.prolibertate.games.platform.DataStoreKeyValueStore

fun ScorekeeperRepository(dataStore: DataStore<Preferences>): ScorekeeperRepository =
    ScorekeeperRepository(DataStoreKeyValueStore(dataStore))
