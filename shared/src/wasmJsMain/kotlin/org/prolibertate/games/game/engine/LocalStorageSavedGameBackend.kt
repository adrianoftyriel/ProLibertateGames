package org.prolibertate.games.game.engine

import kotlinx.browser.window

/** Browser `localStorage` backend for solo in-progress games. */
class LocalStorageSavedGameBackend : SavedGameBackend {

    private val prefix = "plg:save:"

    override fun save(gameId: String, json: String) {
        runCatching { window.localStorage.setItem(prefix + gameId, json) }
    }

    override fun load(gameId: String): String? =
        runCatching { window.localStorage.getItem(prefix + gameId) }.getOrNull()

    override fun clear(gameId: String) {
        runCatching { window.localStorage.removeItem(prefix + gameId) }
    }

    override fun listIds(): List<String> = runCatching {
        val storage = window.localStorage
        buildList {
            for (i in 0 until storage.length) {
                val key = storage.key(i) ?: continue
                if (key.startsWith(prefix)) add(key.removePrefix(prefix))
            }
        }
    }.getOrDefault(emptyList())
}
