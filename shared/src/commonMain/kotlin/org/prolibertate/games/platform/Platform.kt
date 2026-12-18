package org.prolibertate.games.platform

import kotlinx.coroutines.CoroutineDispatcher
import okio.FileSystem
import kotlin.concurrent.Volatile

/** Wall-clock milliseconds since the Unix epoch. */
expect fun currentTimeMillis(): Long

/** Where blocking file and socket work goes: `Dispatchers.IO` on every platform. */
expect val IoDispatcher: CoroutineDispatcher

/** The device's own disk; okio keeps `FileSystem.SYSTEM` out of common code. */
expect val SystemFileSystem: FileSystem

/**
 * The phone's or computer's preferred language as a BCP-47 tag ("pt-BR",
 * "fr"), for [org.prolibertate.games.settings.AppLanguage.SYSTEM] to follow.
 */
expect fun systemLanguageTag(): String

/**
 * A mutual-exclusion lock that the thread holding it may take again, as
 * `synchronized` allows on the JVM. Held only for short, non-suspending work.
 */
interface PlatformLock {
    fun lock()
    fun unlock()
}

expect fun PlatformLock(): PlatformLock

inline fun <T> PlatformLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}

/** A boolean that threads can test and set without racing each other. */
class AtomicFlag(initial: Boolean) {
    private val lock = PlatformLock()

    @Volatile
    private var value = initial

    fun get(): Boolean = value

    fun set(newValue: Boolean) = lock.withLock { value = newValue }

    /** Sets the flag to [update] if it is [expect], and says whether it did. */
    fun compareAndSet(expect: Boolean, update: Boolean): Boolean = lock.withLock {
        if (value != expect) return@withLock false
        value = update
        true
    }
}

/**
 * A list that threads may add to while another walks it, as
 * `CopyOnWriteArrayList` allows: every change swaps in a new list, so a walk
 * sees the list as it was when the walk began.
 */
class CopyOnWriteList<T> {
    private val lock = PlatformLock()

    @Volatile
    private var items: List<T> = emptyList()

    operator fun plusAssign(item: T) = lock.withLock { items = items + item }

    fun forEach(action: (T) -> Unit) = items.forEach(action)

    fun clear() = lock.withLock { items = emptyList() }
}
