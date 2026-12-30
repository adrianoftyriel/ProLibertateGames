package org.prolibertate.games.platform

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Adapts an AndroidX [DataStore] of [Preferences] to [KeyValueStore]. */
class DataStoreKeyValueStore(private val dataStore: DataStore<Preferences>) : KeyValueStore {

    override val data: Flow<KeyValueSnapshot> = dataStore.data.map { prefs ->
        object : KeyValueSnapshot {
            override fun getBoolean(key: String): Boolean? = prefs[booleanPreferencesKey(key)]
            override fun getFloat(key: String): Float? = prefs[floatPreferencesKey(key)]
            override fun getString(key: String): String? = prefs[stringPreferencesKey(key)]
        }
    }

    override suspend fun edit(transform: (KeyValueEditor) -> Unit) {
        dataStore.edit { prefs: MutablePreferences ->
            transform(
                object : KeyValueEditor {
                    override fun getString(key: String): String? = prefs[stringPreferencesKey(key)]

                    override fun setBoolean(key: String, value: Boolean) {
                        prefs[booleanPreferencesKey(key)] = value
                    }

                    override fun setFloat(key: String, value: Float) {
                        prefs[floatPreferencesKey(key)] = value
                    }

                    override fun setString(key: String, value: String) {
                        prefs[stringPreferencesKey(key)] = value
                    }

                    override fun remove(key: String) {
                        prefs.remove(stringPreferencesKey(key))
                        prefs.remove(booleanPreferencesKey(key))
                        prefs.remove(floatPreferencesKey(key))
                    }
                },
            )
        }
    }
}
