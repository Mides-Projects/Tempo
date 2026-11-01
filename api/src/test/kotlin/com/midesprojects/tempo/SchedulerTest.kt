package com.midesprojects.tempo

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * A fake platform with a real "global thread": a single-thread executor. What a real Threading does
 * with the server scheduler, this does with that thread, so tests can assert which thread each
 * block ran on.
 */
private class FakeThreading : Threading, AutoCloseable {
    private val game = Executors.newSingleThreadExecutor { Thread(it, "fake-game") }
    val retiredOwners = mutableSetOf<Any>()

    // kotlinx in debug mode appends " @coroutine#N" to the thread name: compare by prefix.
    override val isGlobal: Boolean get() = Thread.currentThread().name.startsWith("fake-game")

    override fun global(block: Runnable) {
        if (isGlobal) block.run() else game.execute(block)
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) {
        if (owner in retiredOwners) retired.run() else global(block)
    }

    override fun async(block: Runnable) = Thread(block).start()

    override fun close() = game.shutdownNow().let { }
}

class SchedulerTest {

    private fun await(latch: CountDownLatch) = assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out")

    /** Waits until [condition] holds; a task completes an instant AFTER the last thing its body runs. */
    private fun eventually(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            assertTrue(System.currentTimeMillis() < deadline, "timed out")
            Thread.sleep(5)
        }
    }

    @Test
    fun `async runs off the caller and reports its id as running`() {
        Scheduler("test").use { scheduler ->
            val latch = CountDownLatch(1)
            var thread: String? = null
            val id = scheduler.async {
                thread = Thread.currentThread().name
                latch.countDown()
            }
            await(latch)
            assertTrue(thread!!.startsWith("Tempo-test"), "ran on $thread")
            eventually { !scheduler.isRunning(id) }
        }
    }

    @Test
    fun `sync hops to the global thread and comes back with the result`() {
        FakeThreading().use { threading ->
            Scheduler("test", threading).use { scheduler ->
                val latch = CountDownLatch(1)
                var seen: String? = null
                scheduler.async {
                    seen = sync { Thread.currentThread().name.substringBefore(" @") }
                    latch.countDown()
                }
                await(latch)
                assertEquals("fake-game", seen)
            }
        }
    }

    @Test
    fun `sync with a retired owner fails instead of hanging`() {
        FakeThreading().use { threading ->
            threading.retiredOwners += "steve"
            Scheduler("test", threading).use { scheduler ->
                runBlocking {
                    assertFailsWith<OwnerRetiredException> { scheduler.sync("steve") { 1 } }
                }
            }
        }
    }

    @Test
    fun `the global dispatcher runs inline when already there`() {
        FakeThreading().use { threading ->
            Scheduler("test", threading).use { scheduler ->
                runBlocking {
                    val first = withContext(scheduler.global) { Thread.currentThread().name.substringBefore(" @") }
                    val nested = withContext(scheduler.global) {
                        withContext(scheduler.global) { Thread.currentThread().name.substringBefore(" @") }
                    }
                    assertEquals("fake-game", first)
                    assertEquals("fake-game", nested)
                }
            }
        }
    }

    @Test
    fun `repeat honours times and cancel stops it`() {
        Scheduler("test").use { scheduler ->
            val runs = AtomicInteger()
            val done = CountDownLatch(3)
            scheduler.repeat(interval = 10.milliseconds, times = 3) {
                runs.incrementAndGet()
                done.countDown()
            }
            await(done)
            assertEquals(3, runs.get())

            val started = CountDownLatch(1)
            val id = scheduler.repeat(interval = 10.milliseconds) { started.countDown() }
            await(started)
            assertTrue(scheduler.cancel(id))
            eventually { !scheduler.isRunning(id) }
        }
    }

    @Test
    fun `a failing task is reported and does not kill the others`() {
        val reports = mutableListOf<String>()
        val scheduler = Scheduler("test") { message, _ -> synchronized(reports) { reports += message } }
        val survivor = CountDownLatch(1)
        scheduler.async { error("boom") }
        scheduler.delay(20.milliseconds) { survivor.countDown() }
        await(survivor)
        scheduler.close()
        assertTrue(reports.any { it.startsWith("Task ") && it.endsWith("failed") }, "$reports")
    }

    @Test
    fun `a failing iteration does not end a repeating task`() {
        val reports = mutableListOf<String>()
        Scheduler("test") { message, _ -> synchronized(reports) { reports += message } }.use { scheduler ->
            val runs = AtomicInteger()
            val done = CountDownLatch(5)
            scheduler.repeat(interval = 5.milliseconds, times = 5) { iteration ->
                runs.incrementAndGet()
                done.countDown()
                if (iteration % 2 == 0) error("boom $iteration")
            }
            await(done)
            assertEquals(5, runs.get())
            // Three failures in well under a minute: the first is reported, the rest held back.
            eventually { synchronized(reports) { reports.size == 1 } }
            assertTrue(reports.single().contains("keeps running"), "$reports")
        }
    }

    @Test
    fun `a repeat runs at a fixed rate instead of drifting by the time its block takes`() {
        Scheduler("test").use { scheduler ->
            val done = CountDownLatch(6)
            val started = System.nanoTime()
            scheduler.repeat(interval = 40.milliseconds, times = 6) {
                Thread.sleep(25)
                done.countDown()
            }
            await(done)
            val elapsed = (System.nanoTime() - started) / 1_000_000
            // Fixed rate: 5 periods of 40 ms plus the last block, ~225 ms. Fixed delay would be ~350 ms.
            assertTrue(elapsed < 320, "took ${elapsed}ms")
        }
    }

    @Test
    fun `pool threads are numbered`() {
        Scheduler("named").use { scheduler ->
            val latch = CountDownLatch(1)
            var thread = ""
            scheduler.async {
                thread = Thread.currentThread().name
                latch.countDown()
            }
            await(latch)
            assertTrue(Regex("Tempo-named-\\d+.*").matches(thread), thread)
        }
    }

    @Test
    fun `close cancels the scope`() {
        val scheduler = Scheduler("test")
        val started = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        scheduler.async {
            try {
                started.countDown()
                delay(10_000.milliseconds)
            } finally {
                cancelled.countDown()
            }
        }
        // Closing before it starts would cancel the job without running the body, and the finally would never run.
        await(started)
        scheduler.close()
        await(cancelled)
        assertEquals(0, scheduler.runningTaskCount())
    }

    @Test
    fun `finished tasks are forgotten even when they finish before being registered`() {
        Scheduler("test").use { scheduler ->
            // Tasks that do nothing finish in microseconds: if registration ran after removal, orphaned
            // entries would be left behind.
            val ids = (1..500).map { scheduler.async { } }
            eventually { ids.none { scheduler.isRunning(it) } }
            eventually { scheduler.trackedTaskCount == 0 }
        }
    }

    @Test
    fun `launching cancelling and closing from many threads at once is safe`() {
        val scheduler = Scheduler("test")
        val workers = Executors.newFixedThreadPool(8)
        val launched = java.util.Collections.synchronizedList(mutableListOf<Long>())
        val jobs = (1..8).map {
            workers.submit {
                repeat(200) { i ->
                    val id = scheduler.repeat(interval = 1.milliseconds) { }
                    launched += id
                    if (i % 3 == 0) scheduler.cancel(id)
                    scheduler.runningTaskCount()
                }
            }
        }
        jobs.forEach { it.get(10, TimeUnit.SECONDS) }
        scheduler.close()
        scheduler.close()
        workers.shutdown()
        assertTrue(scheduler.isClosed)
        eventually { scheduler.trackedTaskCount == 0 }
        assertEquals(1600, launched.toSet().size, "every launch got its own id")
    }

    @Test
    fun `a task launched after close never runs`() {
        val scheduler = Scheduler("test")
        scheduler.close()
        var ran = false
        val id = scheduler.async { ran = true }
        eventually { !scheduler.isRunning(id) }
        Thread.sleep(50)
        assertFalse(ran)
        assertEquals(0, scheduler.trackedTaskCount)
    }

    @Test
    fun `ticks are fifty milliseconds`() {
        assertEquals(1000.milliseconds, 20.ticks)
        assertEquals(50.milliseconds, 1L.ticks)
    }
}
