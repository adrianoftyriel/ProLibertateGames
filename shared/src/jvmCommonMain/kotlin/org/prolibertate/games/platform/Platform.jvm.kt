package org.prolibertate.games.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock

private val secureRandom = SecureRandom()

actual fun generateSecureToken(): String {
    val bytes = ByteArray(32)
    secureRandom.nextBytes(bytes)
    return buildString(64) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }
}

actual fun currentTimeMillis(): Long = System.currentTimeMillis()

actual val IoDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual val SystemFileSystem: FileSystem get() = FileSystem.SYSTEM

actual fun systemLanguageTag(): String = Locale.getDefault().toLanguageTag()

private class JvmLock : PlatformLock {
    private val lock = ReentrantLock()
    override fun lock() = lock.lock()
    override fun unlock() = lock.unlock()
}

actual fun PlatformLock(): PlatformLock = JvmLock()
