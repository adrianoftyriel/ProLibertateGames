package org.prolibertate.games.platform

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock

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
