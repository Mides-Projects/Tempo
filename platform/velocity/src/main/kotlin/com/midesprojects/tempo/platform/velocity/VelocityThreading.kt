package com.midesprojects.tempo.platform.velocity

import com.midesprojects.tempo.Threading
import com.velocitypowered.api.proxy.ProxyServer

/**
 * [Threading] over Velocity's scheduler.
 *
 * The proxy has no game thread: nothing requires running on a particular thread, so [isGlobal] is
 * always false and the three hops are the same thing, a proxy task on behalf of the plugin. What a
 * `sync { }` buys here is leaving the calling thread — an event handler, say — without blocking it.
 * Velocity's scheduler accepts submissions from any thread.
 *
 * @param plugin the object Velocity knows as the plugin; its scheduler accepts no other.
 */
class VelocityThreading(private val plugin: Any, private val server: ProxyServer) : Threading {

    override val isGlobal: Boolean get() = false

    override fun global(block: Runnable) {
        server.scheduler.buildTask(plugin, block).schedule()
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) = global(block)

    override fun async(block: Runnable) = global(block)
}
