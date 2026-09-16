package com.midesprojects.tempo

/**
 * How to reach each thread of the platform. It is the ONLY thing that differs between Bukkit,
 * Folia, Velocity, a Ktor server or a plain JVM, so it is the only thing a platform implements:
 * everything else — [Scheduler], its tasks, its scope — is the same everywhere.
 *
 * Three destinations:
 *  - [global]: the game thread. The main thread on classic Bukkit; the global tick thread on
 *    Folia; on a proxy or a server application, which have no game thread, a task of that runtime.
 *  - [owned]: the thread that owns something. This exists because of Folia, where a player or a
 *    location lives on its own region thread and touching it from anywhere else is an error. On
 *    every other platform it is the same as [global], so code written as `owned(player)` is correct
 *    everywhere and only does something different on Folia.
 *  - [async]: off the game thread, for work that blocks.
 *
 * `owner` is `Any` on purpose: this contract cannot name `Entity` or `Location`. Each platform
 * recognises its own owners and falls back to [global] for anything else.
 *
 * Running "on" a thread you are already on means running now: [global] and [owned] execute inline
 * when [isGlobal] / [owns] already hold, instead of queueing a tick.
 *
 * Every implementation must be safe to call from any thread at any time: these methods are hit
 * from the scheduler's pool, from game threads and from platform callbacks concurrently.
 */
interface Threading {

    /** Whether the current thread is the platform's global game thread. */
    val isGlobal: Boolean

    /** Whether the current thread owns [owner]. Outside Folia, the same as [isGlobal]. */
    fun owns(owner: Any): Boolean = isGlobal

    /** Runs [block] on the global game thread; inline when already there. */
    fun global(block: Runnable)

    /**
     * Runs [block] on the thread that owns [owner]; inline when already there.
     *
     * [retired] runs instead if the owner ceased to exist before the block could run — on Folia, an
     * entity that was removed. Exactly one of [block] and [retired] runs, never both, never neither.
     * Outside Folia [retired] never fires.
     */
    fun owned(owner: Any, block: Runnable, retired: Runnable = Runnable {})

    /** Runs [block] off the game thread. */
    fun async(block: Runnable)

    companion object {

        /**
         * Everything inline, on the calling thread, and the calling thread always counts as the
         * global one. For tests and for code that has no platform at all. See `FallbackThreading`
         * in `platform-fallback` when real thread separation is needed without a platform.
         */
        val Inline: Threading = object : Threading {
            override val isGlobal: Boolean get() = true
            override fun global(block: Runnable) = block.run()
            override fun owned(owner: Any, block: Runnable, retired: Runnable) = block.run()
            override fun async(block: Runnable) = block.run()
        }
    }
}

/** The owner of a [Threading.owned] hop no longer exists: the entity was removed before the block ran. */
class OwnerRetiredException(val owner: Any) : IllegalStateException("$owner is gone; the block never ran.")
