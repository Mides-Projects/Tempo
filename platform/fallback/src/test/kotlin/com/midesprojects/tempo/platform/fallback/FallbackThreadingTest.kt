package com.midesprojects.tempo.platform.fallback

import com.midesprojects.tempo.Scheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FallbackThreadingTest {

    private fun await(latch: CountDownLatch) = assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out")

    @Test
    fun `global runs on one dedicated thread, in order, and is inline once there`() {
        FallbackThreading("test").use { threading ->
            val order = mutableListOf<Int>()
            val done = CountDownLatch(3)
            var inlineNested = false
            var threads = setOf<String>()
            repeat(3) { i ->
                threading.global {
                    threads = threads + Thread.currentThread().name
                    order += i
                    if (i == 2) {
                        // Already on the game thread: a nested hop must run right now, not be queued.
                        threading.global { inlineNested = true }
                    }
                    done.countDown()
                }
            }
            await(done)
            assertEquals(listOf(0, 1, 2), order)
            assertEquals(setOf("test-game"), threads)
            assertTrue(inlineNested)
            assertFalse(threading.isGlobal, "the test thread is not the game thread")
        }
    }

    @Test
    fun `a scheduler over it hops to the game thread and back`() {
        FallbackThreading("test").use { threading ->
            Scheduler("test", threading).use { scheduler ->
                val done = CountDownLatch(1)
                var gameThread: String? = null
                var backOn: String? = null
                scheduler.async {
                    gameThread = sync { Thread.currentThread().name }
                    backOn = Thread.currentThread().name
                    done.countDown()
                }
                await(done)
                assertEquals("test-game", gameThread?.substringBefore(" @"))
                assertTrue(backOn!!.startsWith("Tempo-test"), "resumed on $backOn")
            }
        }
    }

    @Test
    fun `close drains what was queued and drops what comes after`() {
        val threading = FallbackThreading("test")
        val ran = CountDownLatch(1)
        threading.global { ran.countDown() }
        threading.close()
        threading.close()
        assertTrue(threading.awaitTermination(5, TimeUnit.SECONDS))
        await(ran)

        var late = false
        threading.global { late = true }
        threading.async { late = true }
        assertFalse(late)
        assertTrue(threading.isClosed)
    }
}
