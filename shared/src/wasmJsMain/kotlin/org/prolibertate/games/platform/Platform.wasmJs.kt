package org.prolibertate.games.platform

import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

private fun jsDateNow(): Double = js("Date.now()")

actual fun currentTimeMillis(): Long = jsDateNow().toLong()

// WasmJS is single-threaded; Dispatchers.Default runs cooperatively on the event loop.
actual val IoDispatcher: CoroutineDispatcher get() = Dispatchers.Default

actual fun systemLanguageTag(): String = window.navigator.language.ifBlank { "en" }

private object SingleThreadedLock : PlatformLock {
    override fun lock() = Unit
    override fun unlock() = Unit
}

actual fun PlatformLock(): PlatformLock = SingleThreadedLock
