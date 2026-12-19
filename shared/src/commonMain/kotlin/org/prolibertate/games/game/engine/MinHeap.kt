package org.prolibertate.games.game.engine

/**
 * A binary min-heap: [poll] always hands back the smallest element by
 * [comparator]. Stands in for `java.util.PriorityQueue`, which common code
 * cannot use; elements that compare equal come out in no promised order.
 */
class MinHeap<T>(private val comparator: Comparator<in T>) {
    private val items = ArrayList<T>()

    val size: Int get() = items.size

    fun isEmpty(): Boolean = items.isEmpty()

    fun isNotEmpty(): Boolean = items.isNotEmpty()

    fun add(item: T) {
        items.add(item)
        var child = items.lastIndex
        while (child > 0) {
            val parent = (child - 1) / 2
            if (comparator.compare(items[child], items[parent]) >= 0) break
            swap(child, parent)
            child = parent
        }
    }

    operator fun plusAssign(item: T) = add(item)

    /** The smallest element, or null if the heap is empty. */
    fun peek(): T? = items.firstOrNull()

    /** Removes and returns the smallest element, or null if the heap is empty. */
    fun poll(): T? {
        if (items.isEmpty()) return null
        val top = items[0]
        val last = items.removeAt(items.lastIndex)
        if (items.isNotEmpty()) {
            items[0] = last
            var parent = 0
            while (true) {
                val left = parent * 2 + 1
                if (left >= items.size) break
                val right = left + 1
                val smaller = if (right < items.size && comparator.compare(items[right], items[left]) < 0) right else left
                if (comparator.compare(items[smaller], items[parent]) >= 0) break
                swap(parent, smaller)
                parent = smaller
            }
        }
        return top
    }

    private fun swap(a: Int, b: Int) {
        val t = items[a]
        items[a] = items[b]
        items[b] = t
    }
}
