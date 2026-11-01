package com.midesprojects.tempo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.logging.Level
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds

/**
 * A plugin's scheduler: one pool, one supervisor and one way back to the game, for everything
 * asynchronous that plugin runs.
 *
 * It is the same on Bukkit, Folia, Velocity or a Ktor server: what differs comes from [threading].
 * A plugin has one (Harbor builds it with the plugin's name and logger) and shares it with the
 * frameworks running inside it — Loom launches command bodies on [scope], Facet its menu handlers —
 * so there is a single pool per plugin, carrying the plugin's name on its threads, reporting its
 * failures to its logger, and cancelled once at shutdown.
 *
 * ```kotlin
 * scheduler.async {
 *     val profile = backend.load(uuid)                        // on the pool
 *     sync(player) { player.sendMessage(profile.greeting) }   // on the thread that owns the player
 * }
 * scheduler.repeatTicks(20) { tick -> board.refresh() }
 * ```
 *
 * ### Thread safety
 * Fully thread-safe: tasks can be launched, cancelled, queried and the scheduler closed from any
 * thread concurrently. State is a concurrent task map, an atomic id counter and an atomic closed
 * flag. Every task is registered before it starts and removed when it completes, so no window can
 * leave an orphaned entry or an id without an owner. [close] is idempotent; whatever is launched
 * afterwards is born cancelled and never runs its body. A [sync] whose caller was cancelled while
 * waiting does not run its block once the game thread gets to it.
 *
 * @param name the plugin's name, for the threads (`Tempo-<name>`) and the messages.
 * @param threading how to reach the platform's threads; [Threading.Inline] outside a server.
 * @param report where a failure goes: the plugin's logger. Called from pool threads. By default the
 *   `java.util.logging` logger `"Tempo"` ([TempoDebug.logger]) at `SEVERE`, never `System.err`.
 */
class Scheduler(
    val name: String,
    val threading: Threading = Threading.Inline,
    private val report: (String, Throwable?) -> Unit = { message, cause ->
        TempoDebug.logger.log(Level.SEVERE, "[$name] $message", cause)
    },
) : AutoCloseable {

    private val threadNumber = AtomicInteger()

    /**
     * The pool: cached (it grows with the work and idle threads die after a minute), daemon threads
     * named `Tempo-<name>-<n>`, so a thread dump says whose thread it is and which one.
     */
    private val executor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "Tempo-$name-${threadNumber.incrementAndGet()}").apply { isDaemon = true }
    }

    /**
     * The plugin's scope, for frameworks that take a `CoroutineScope`: this scheduler's pool under a
     * supervisor — a coroutine that fails does not take the others down — and a handler that sends
     * the failure to [report]. Cancelled by [close].
     */
    val scope: CoroutineScope = CoroutineScope(
        SupervisorJob() +
            executor.asCoroutineDispatcher() +
            CoroutineExceptionHandler { _, cause -> report("Coroutine failed", cause) },
    )

    /**
     * The global game thread as a dispatcher: `withContext(scheduler.global) { ... }`. Inline when
     * already there. To get back onto a player's or a location's thread, use [sync] with an owner.
     */
    val global: CoroutineDispatcher = ThreadingDispatcher(
        there = { threading.isGlobal },
        dispatch = { threading.global(it) },
    )

    private val tasks = ConcurrentHashMap<Long, Job>()
    private val sequence = AtomicLong()
    private val closed = AtomicBoolean(false)

    /** Whether [close] has run. A task launched afterwards is born cancelled and never runs. */
    val isClosed: Boolean get() = closed.get()

    /** A task on the pool with a [TaskContext] to hop to the game and wait. Returns its id. */
    fun async(block: suspend TaskContext.() -> Unit): Long =
        launch { TaskContext(this@Scheduler).block() }

    /** A task on [Dispatchers.IO], for work that blocks on network or disk. */
    fun io(block: suspend () -> Unit): Long = launch(Dispatchers.IO) { block() }

    fun delay(duration: Duration, block: suspend () -> Unit): Long =
        launch {
            delay(duration.inWholeMilliseconds)
            block()
        }

    fun delayTicks(ticks: Long, block: suspend () -> Unit): Long = delay(ticks.ticks, block)

    /**
     * Runs [block] every [interval] on the pool, [times] times at most, after [initialDelay].
     *
     * **Fixed rate, no catch-up.** Each run is due at `start + n × interval`, measured on the monotonic
     * clock, so the time [block] takes does not push every later run back (the old fixed-delay loop
     * drifted by the block's duration each period). A run that overruns one or more periods skips the
     * slots it missed instead of firing them back to back; debug `repeat` says how many.
     *
     * **One failure does not end it.** An exception from [block] is reported and the next period runs
     * as usual: the first failure right away, then at most one report a minute with how many happened
     * in between. Cancelling the task (or closing the scheduler) is the way to stop it. A
     * `CancellationException` thrown by the block while the task is still active (an uncaught
     * `withTimeout`) counts as a failure, not as a stop.
     *
     * A non-positive [interval] is treated as one millisecond rather than spinning a core.
     */
    fun repeat(
        interval: Duration,
        initialDelay: Duration = Duration.ZERO,
        times: Int = Int.MAX_VALUE,
        block: suspend (iteration: Int) -> Unit,
    ): Long = launch {
        val period = interval.inWholeNanoseconds.coerceAtLeast(MIN_PERIOD_NANOS)
        if (initialDelay > Duration.ZERO) delay(initialDelay.inWholeMilliseconds.milliseconds)
        val failures = RepeatFailures()
        val start = System.nanoTime()
        var slot = 0L
        var iteration = 0
        while (isActive && iteration < times) {
            try {
                block(iteration)
            } catch (cause: Throwable) {
                if (cause is CancellationException && !currentCoroutineContext().isActive) throw cause
                failures.record(iteration, cause)
            }
            iteration++
            if (iteration >= times) break
            slot++
            // In elapsed time since start, so a huge interval cannot overflow against nanoTime's origin.
            val elapsed = System.nanoTime() - start
            var due = saturatingTimes(slot, period)
            if (elapsed - due >= period) {
                // Overran at least one whole period: jump to the next slot still ahead.
                val missed = (elapsed - due) / period
                slot += missed
                due = saturatingTimes(slot, period)
                TempoDebug.debug(TempoDebug.REPEAT) { "[$name] a repeating task overran: skipped $missed period(s)" }
            }
            val wait = due - elapsed
            if (wait > 0) delay(wait.nanoseconds) else kotlinx.coroutines.yield()
        }
    }

    /** Failure reporting for one repeating task: the first one, then one line a minute at most. */
    private inner class RepeatFailures {
        private var lastReport = 0L
        private var held = 0

        fun record(iteration: Int, cause: Throwable) {
            val now = System.nanoTime()
            TempoDebug.debug(TempoDebug.REPORT, cause) { "[$name] repeating task failed on iteration $iteration" }
            if (lastReport != 0L && now - lastReport < REPEAT_REPORT_EVERY_NANOS) {
                held++
                return
            }
            val suffix = if (held > 0) " ($held more failure(s) since the last report)" else ""
            lastReport = now
            held = 0
            report("Repeating task failed on iteration $iteration$suffix; it keeps running", cause)
        }
    }

    fun repeatTicks(
        intervalTicks: Long,
        initialDelayTicks: Long = 0,
        times: Int = Int.MAX_VALUE,
        block: suspend (iteration: Int) -> Unit,
    ): Long = repeat(intervalTicks.ticks, initialDelayTicks.ticks, times, block)

    /** Cancels the task with [taskId]; `false` if it was unknown or already finished. */
    fun cancel(taskId: Long): Boolean =
        tasks.remove(taskId)?.let {
            it.cancel()
            TempoDebug.debug(TempoDebug.TASK) { "[$name] cancelled task $taskId" }
            true
        } ?: false

    fun cancelAll() {
        tasks.values.forEach(Job::cancel)
        tasks.clear()
    }

    fun isRunning(taskId: Long): Boolean = tasks[taskId]?.isActive == true

    fun runningTaskCount(): Int = tasks.count { it.value.isActive }

    /**
     * Runs [block] on the global game thread and returns its result; inline when already there.
     *
     * If the calling coroutine is cancelled while waiting, the block is skipped once the game
     * thread reaches it: a cancelled caller never has side effects applied on its behalf.
     */
    suspend fun <T> sync(block: () -> T): T {
        if (threading.isGlobal) return block()
        return suspendCancellableCoroutine { continuation ->
            threading.global(Runnable { continuation.complete(block) })
        }
    }

    /**
     * Runs [block] on the thread that owns [owner] — a player, a location — and returns its
     * result; inline when already there. Outside Folia this is plain [sync].
     *
     * @throws OwnerRetiredException if the owner ceased to exist before the block could run.
     */
    suspend fun <T> sync(owner: Any, block: () -> T): T {
        if (threading.owns(owner)) return block()
        return suspendCancellableCoroutine { continuation ->
            threading.owned(
                owner,
                { continuation.complete(block) },
                { if (continuation.isActive) continuation.resumeWithException(OwnerRetiredException(owner)) },
            )
        }
    }

    /**
     * Cancels every task, the scope and the pool. Idempotent and safe from any thread. After this
     * the scheduler is spent: anything launched is born cancelled — no exception — so a late
     * `disable()` cannot blow up the plugin that is shutting down.
     *
     * A [threading] that owns threads of its own (`FallbackThreading`) is not closed here; whoever
     * created it closes it.
     */
    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val running = tasks.size
        cancelAll()
        scope.cancel()
        executor.shutdown()
        TempoDebug.debug(TempoDebug.TASK) { "[$name] closed with $running task(s) still tracked" }
    }

    /** How many tasks the scheduler currently tracks, finished or not. Tests only. */
    internal val trackedTaskCount: Int get() = tasks.size

    private fun launch(
        context: CoroutineContext = EmptyCoroutineContext,
        block: suspend CoroutineScope.() -> Unit,
    ): Long {
        val id = sequence.incrementAndGet()
        // LAZY rather than started at once: a short task can finish before `tasks[id] = job` runs,
        // and then its removal would happen BEFORE its registration, leaving the entry forever. With
        // the job registered before it starts there is no window. Removal is an invokeOnCompletion
        // handler and not a finally in the body, because a job cancelled before it starts never runs
        // its body at all.
        val job = scope.launch(context, start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (_: CancellationException) {
                // Expected during plugin shutdown.
            } catch (cause: Throwable) {
                TempoDebug.debug(TempoDebug.REPORT, cause) { "[$name] task $id failed" }
                report("Task $id failed", cause)
            }
        }
        tasks[id] = job
        job.invokeOnCompletion { tasks.remove(id, job) }
        job.start()
        return id
    }

    /**
     * Resumes with the block's result, or its exception; skips the block entirely when the waiting
     * coroutine is no longer active (cancelled while the hop was queued).
     */
    private fun <T> kotlinx.coroutines.CancellableContinuation<T>.complete(block: () -> T) {
        if (!isActive) return
        val result = try {
            block()
        } catch (cause: Throwable) {
            resumeWithException(cause)
            return
        }
        resume(result)
    }
}

private const val MIN_PERIOD_NANOS: Long = 1_000_000L

private fun saturatingTimes(a: Long, b: Long): Long =
    if (a != 0L && b > Long.MAX_VALUE / a) Long.MAX_VALUE else a * b
private const val REPEAT_REPORT_EVERY_NANOS: Long = 60_000_000_000L

/** What a [Scheduler.async] task has at hand: getting back to the game, and waiting. */
class TaskContext internal constructor(private val scheduler: Scheduler) {

    /** Onto the global game thread, and back. */
    suspend fun <T> sync(block: () -> T): T = scheduler.sync(block)

    /** Onto the thread that owns [owner], and back. */
    suspend fun <T> sync(owner: Any, block: () -> T): T = scheduler.sync(owner, block)

    suspend fun delay(duration: Duration) = kotlinx.coroutines.delay(duration.inWholeMilliseconds.milliseconds)
}

/** A dispatcher over a [Threading] hop: no dispatch when the target thread is the current one. */
private class ThreadingDispatcher(
    private val there: () -> Boolean,
    private val dispatch: (Runnable) -> Unit,
) : CoroutineDispatcher() {
    override fun isDispatchNeeded(context: CoroutineContext): Boolean = !there()
    override fun dispatch(context: CoroutineContext, block: Runnable) = dispatch(block)
}
