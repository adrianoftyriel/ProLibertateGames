package org.prolibertate.games.platform

import kotlinx.browser.window
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Browser `localStorage`-backed [KeyValueStore] scoped by [namespace]. */
class LocalStorageKeyValueStore(private val namespace: String) : KeyValueStore {

    private val prefix = "plg:$namespace:"

    private fun readSnapshot(): KeyValueSnapshot {
        val entries = buildMap {
            val storage = window.localStorage
            for (i in 0 until storage.length) {
                val fullKey = storage.key(i) ?: continue
                if (fullKey.startsWith(prefix)) {
                    val value = storage.getItem(fullKey) ?: continue
                    put(fullKey.removePrefix(prefix), value)
                }
            }
        }
        return MapSnapshot(entries)
    }

    private val state = MutableStateFlow(runCatching { readSnapshot() }.getOrElse { MapSnapshot(emptyMap()) })

    override val data: Flow<KeyValueSnapshot> = state.asStateFlow()

    override suspend fun edit(transform: (KeyValueEditor) -> Unit) {
        val storage = window.localStorage
        transform(
            object : KeyValueEditor {
                override fun getString(key: String): String? =
                    runCatching { storage.getItem(prefix + key) }.getOrNull()

                override fun setBoolean(key: String, value: Boolean) {
                    runCatching { storage.setItem(prefix + key, value.toString()) }
                }

                override fun setFloat(key: String, value: Float) {
                    runCatching { storage.setItem(prefix + key, value.toString()) }
                }

                override fun setString(key: String, value: String) {
                    runCatching { storage.setItem(prefix + key, value) }
                }

                override fun remove(key: String) {
                    runCatching { storage.removeItem(prefix + key) }
                }
            },
        )
        state.value = runCatching { readSnapshot() }.getOrElse { state.value }
    }

    private class MapSnapshot(private val map: Map<String, String>) : KeyValueSnapshot {
        override fun getBoolean(key: String): Boolean? = map[key]?.toBooleanStrictOrNull()
        override fun getFloat(key: String): Float? = map[key]?.toFloatOrNull()
        override fun getString(key: String): String? = map[key]
    }
}
