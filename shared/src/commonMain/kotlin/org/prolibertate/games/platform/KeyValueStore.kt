package org.prolibertate.games.platform

import kotlinx.coroutines.flow.Flow

/**
 * Lightweight, multiplatform key-value preference store.
 *
 * Backed by `DataStore<Preferences>` on Android, desktop, and iOS, and by
 * `localStorage` on the web (`wasmJs`) target where DataStore is unavailable.
 */
interface KeyValueSnapshot {
    fun getBoolean(key: String): Boolean?
    fun getFloat(key: String): Float?
    fun getString(key: String): String?
}

interface KeyValueEditor {
    fun getString(key: String): String?
    fun setBoolean(key: String, value: Boolean)
    fun setFloat(key: String, value: Float)
    fun setString(key: String, value: String)
    fun remove(key: String)
}

interface KeyValueStore {
    val data: Flow<KeyValueSnapshot>
    suspend fun edit(transform: (KeyValueEditor) -> Unit)
}
