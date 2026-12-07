package com.midesprojects.tempo.platform.minestom

import com.midesprojects.tempo.Threading
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import net.minestom.server.MinecraftServer
import net.minestom.server.thread.TickSchedulerThread
import net.minestom.server.thread.TickThread
import net.minestom.server.timer.Scheduler

/**
 * [Threading] over a Minestom server.
 *
 * Minestom has no single main thread: one thread schedules the tick and one or more tick threads process
 * chunks and their entities. Any of them counts as the game thread here.
 *
 *  - [global] runs on the next server tick, or now when already on a tick thread;
 *  - [owned] is [global]: nothing here is narrower than a tick. On a server with several tick threads that
 *    is not the thread that owns the entity; Minestom's contract for that is `Acquirable`;
 *  - [async] runs on a virtual thread, for work that blocks.
 *
 * [close] stops the async pool: after it [async] drops what it is given.
 *
 * @param ticks the scheduler whose tasks run on the server tick; the server's by default.
 */
class MinestomThreading(
    private val ticks: Scheduler = MinecraftServer.getSchedulerManager(),
) : Threading, AutoCloseable {

    private val pool: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()

    override val isGlobal: Boolean
        get() = Thread.currentThread().let { it is TickThread || it is TickSchedulerThread }

    override fun global(block: Runnable) {
        if (isGlobal) block.run() else ticks.scheduleNextTick(block)
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) = global(block)

    override fun async(block: Runnable) {
        try {
            pool.execute(block)
        } catch (_: RejectedExecutionException) {
            // Closed: dropped on purpose, as FallbackThreading does.
        }
    }

    override fun close() {
        pool.shutdown()
    }
}
