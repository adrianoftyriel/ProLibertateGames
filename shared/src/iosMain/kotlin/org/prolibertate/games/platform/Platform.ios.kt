package org.prolibertate.games.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import okio.FileSystem
import platform.Foundation.NSDate
import platform.Foundation.NSLocale
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSUUID
import platform.Foundation.preferredLanguages
import platform.Foundation.timeIntervalSince1970

actual fun generateSecureToken(): String =
    (NSUUID().UUIDString + NSUUID().UUIDString).replace("-", "").lowercase()

actual fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual val IoDispatcher: CoroutineDispatcher get() = Dispatchers.IO

actual val SystemFileSystem: FileSystem get() = FileSystem.SYSTEM

actual fun systemLanguageTag(): String =
    (NSLocale.preferredLanguages.firstOrNull() as? String) ?: "en"

private class IosLock : PlatformLock {
    private val lock = NSRecursiveLock()
    override fun lock() = lock.lock()
    override fun unlock() = lock.unlock()
}

actual fun PlatformLock(): PlatformLock = IosLock()
