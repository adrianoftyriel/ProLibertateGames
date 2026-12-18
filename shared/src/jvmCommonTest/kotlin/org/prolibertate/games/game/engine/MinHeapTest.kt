package org.prolibertate.games.game.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MinHeapTest {

    @Test
    fun `polls in ascending order whatever the insertion order`() {
        val random = Random(7)
        repeat(50) {
            val values = List(random.nextInt(0, 200)) { random.nextInt(-1000, 1000) }
            val heap = MinHeap<Int>(naturalOrder())
            values.forEach { heap += it }
            assertEquals(values.size, heap.size)
            val out = generateSequence { heap.poll() }.toList()
            assertEquals(values.sorted(), out)
            assertTrue(heap.isEmpty())
        }
    }

    @Test
    fun `agrees with PriorityQueue on interleaved adds and polls`() {
        val random = Random(11)
        val heap = MinHeap<Pair<Int, Int>>(compareBy { it.second })
        val queue = java.util.PriorityQueue<Pair<Int, Int>>(compareBy { it.second })
        repeat(2000) { i ->
            if (random.nextInt(3) == 0 && queue.isNotEmpty()) {
                assertEquals(queue.poll()!!.second, heap.poll()!!.second)
            } else {
                val item = i to random.nextInt(100)
                heap += item
                queue += item
            }
            assertEquals(queue.peek()?.second, heap.peek()?.second)
        }
    }

    @Test
    fun `an empty heap has nothing to give`() {
        val heap = MinHeap<String>(naturalOrder())
        assertNull(heap.poll())
        assertNull(heap.peek())
    }
}
