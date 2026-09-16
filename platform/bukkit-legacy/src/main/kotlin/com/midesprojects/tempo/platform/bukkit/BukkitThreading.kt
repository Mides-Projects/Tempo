package com.midesprojects.tempo.platform.bukkit

import com.midesprojects.tempo.Threading
import org.bukkit.Bukkit
import org.bukkit.plugin.Plugin

/**
 * [Threading] over the `BukkitScheduler`: one main thread that owns everything.
 *
 * Works on any Bukkit that is not Folia, from 1.8.8 up. Since there is a single game thread,
 * [owned] is [global] without looking at the owner and [owns] is [isGlobal]: code written for Folia
 * (`sync(player) { }`) runs here just as well.
 *
 * Hops are inline when already on the main thread. With the plugin disabled the `BukkitScheduler`
 * rejects the task with `IllegalPluginAccessException`, which is the right signal that something is
 * still scheduling after `onDisable`. The scheduler itself is thread-safe: scheduling from any
 * thread is supported by Bukkit.
 */
class BukkitThreading(private val plugin: Plugin) : Threading {

    override val isGlobal: Boolean
        get() = Bukkit.isPrimaryThread()

    override fun global(block: Runnable) {
        if (isGlobal) block.run() else Bukkit.getScheduler().runTask(plugin, block)
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) = global(block)

    override fun async(block: Runnable) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, block)
    }

    companion object {

        private const val FOLIA_MARKER = "io.papermc.paper.threadedregions.RegionizedServer"
        private const val FOLIA_THREADING = "com.midesprojects.tempo.platform.folia.FoliaThreading"

        /**
         * The [Threading] that matches the server [plugin] runs on: Folia when it is Folia, this
         * otherwise.
         *
         * Folia is detected by its marker class; its Threading is loaded by name from the plugin's
         * own jar, so a product that wants to run on Folia bundles `tempo:platform-folia` next to this
         * module. Without it, on Folia, this fails here with a clear message rather than later with an
         * `UnsupportedOperationException` from the BukkitScheduler.
         */
        fun detect(plugin: Plugin): Threading {
            val loader = plugin.javaClass.classLoader
            val folia = runCatching { Class.forName(FOLIA_MARKER, false, loader) }.isSuccess
            if (!folia) return BukkitThreading(plugin)

            val implementation = runCatching { Class.forName(FOLIA_THREADING, true, loader) }.getOrNull()
                ?: error("This server is Folia but com.midesprojects.tempo:platform-folia is not in ${plugin.name}'s jar.")
            return implementation.getConstructor(Plugin::class.java).newInstance(plugin) as Threading
        }
    }
}
