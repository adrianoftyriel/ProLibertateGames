package org.prolibertate.games.platform

import kotlinx.browser.window
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

private fun jsRandomHex32(): String = js(
    """(() => {
        const b = new Uint8Array(32);
        globalThis.crypto.getRandomValues(b);
        return Array.from(b, x => x.toString(16).padStart(2, '0')).join('');
    })()""",
)

actual fun generateSecureToken(): String = jsRandomHex32()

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
