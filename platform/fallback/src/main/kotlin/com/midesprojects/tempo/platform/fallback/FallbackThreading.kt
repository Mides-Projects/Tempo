package com.midesprojects.tempo.platform.fallback

import com.midesprojects.tempo.Threading
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [Threading] with no platform behind it: a single dedicated thread stands in for the game thread,
 * and a pool takes the async work.
 *
 * It keeps the one property every other platform gives you — everything that goes through [global]
 * runs on the same thread, one thing at a time, in submission order — so code written against a
 * server behaves the same in a standalone tool, a test harness, or a plugin on a platform Tempo has
 * no adapter for. [Threading.Inline] is for when that separation does not matter.
 *
 * There is no ownership without regions: [owned] is [global] and [owns] is [isGlobal].
 *
 * Owns its threads, so it is [AutoCloseable]: [close] stops accepting work and lets what is already
 * queued finish. A [Scheduler][com.midesprojects.tempo.Scheduler] built on it does not close it —
 * whoever created it does. Safe to call from any thread; submissions after [close] are dropped
 * silently rather than thrown, matching a scheduler that is being torn down.
 *
 * @param name goes into the thread names, `<name>-game` and `<name>-async`.
 */
class FallbackThreading(name: String = "tempo") : Threading, AutoCloseable {

    private val gameThreadName = "$name-game"

    private val game = Executors.newSingleThreadExecutor(named(gameThreadName))
    private val pool = Executors.newCachedThreadPool(named("$name-async"))
    private val closed = AtomicBoolean(false)

    override val isGlobal: Boolean
        get() = Thread.currentThread().name == gameThreadName

    override fun global(block: Runnable) {
        if (isGlobal) block.run() else submit(game, block)
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) = global(block)

    override fun async(block: Runnable) = submit(pool, block)

    /** Whether [close] has run. */
    val isClosed: Boolean get() = closed.get()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        game.shutdown()
        pool.shutdown()
    }

    /** Blocks until the game thread has drained what was queued before [close], up to [timeout]. */
    fun awaitTermination(timeout: Long, unit: TimeUnit): Boolean =
        game.awaitTermination(timeout, unit) && pool.awaitTermination(timeout, unit)

    private fun submit(executor: java.util.concurrent.ExecutorService, block: Runnable) {
        try {
            executor.execute(block)
        } catch (_: RejectedExecutionException) {
            // Closed: dropped on purpose, see the class doc.
        }
    }

    private fun named(name: String) = ThreadFactory { runnable ->
        Thread(runnable, name).apply { isDaemon = true }
    }
}
