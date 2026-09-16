package com.midesprojects.tempo.platform.ktor

import com.midesprojects.tempo.Scheduler
import com.midesprojects.tempo.Threading
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.application.log
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * [Threading] for a Ktor server application (Edge, for instance).
 *
 * A server has no game thread: nothing must run on a particular thread, so [isGlobal] is always
 * false and [global] and [owned] are the same thing, a coroutine on the application's own scope
 * over [dispatcher]. [async] goes to [Dispatchers.IO], where blocking work belongs. What a
 * `sync { }` buys here is leaving the calling thread — a request handler, say — without blocking it.
 *
 * Everything is launched on [scope], which is the [Application] when built through [tempo]: when
 * the application stops, its scope is cancelled and whatever is launched afterwards is dropped
 * silently, matching a scheduler that is being torn down. `launch` on a scope is safe from any
 * thread.
 *
 * @param scope the scope to launch on; the [Application] itself is one.
 * @param dispatcher where [global] work runs; [Dispatchers.Default] unless the application has a
 *   dispatcher of its own to keep that work on.
 */
class KtorThreading(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : Threading {

    override val isGlobal: Boolean get() = false

    override fun global(block: Runnable) {
        scope.launch(dispatcher) { block.run() }
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) = global(block)

    override fun async(block: Runnable) {
        scope.launch(Dispatchers.IO) { block.run() }
    }
}

private val schedulerKey = AttributeKey<Scheduler>("tempo.scheduler")

/**
 * The application's [Scheduler]: one per [Application], built the first time it is asked for, on
 * [KtorThreading] over the application's scope, reporting failures to the application's log, and
 * closed when the application stops. Safe to call from any thread; concurrent first calls resolve
 * to the same instance.
 *
 * ```kotlin
 * fun Application.module() {
 *     val scheduler = tempo()
 *     scheduler.repeat(interval = 30.seconds) { metrics.flush() }
 * }
 * ```
 *
 * @param name the name on the scheduler's threads; the application's class name by default.
 */
fun Application.tempo(name: String = javaClass.simpleName.ifEmpty { "ktor" }): Scheduler =
    attributes.computeIfAbsent(schedulerKey) {
        val scheduler = Scheduler(name, KtorThreading(this)) { message, cause -> log.error(message, cause) }
        monitor.subscribe(ApplicationStopping) { scheduler.close() }
        scheduler
    }
