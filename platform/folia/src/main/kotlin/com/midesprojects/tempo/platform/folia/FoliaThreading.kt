package com.midesprojects.tempo.platform.folia

import com.midesprojects.tempo.Threading
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.block.Block
import org.bukkit.entity.Entity
import org.bukkit.plugin.Plugin

/**
 * [Threading] over Folia's region schedulers (and Paper 1.20+, which ships the same ones).
 *
 * Here the owner matters: an entity runs on its region's thread and moves with it, a location
 * belongs to the region containing it, and the global tick thread only owns what is global. That
 * is why [owned] looks at what `owner` is:
 *  - an [Entity] goes through its `EntityScheduler`, which also signals `retired` if the entity was
 *    removed before the task ran;
 *  - a [Location] or a [Block] goes through the `RegionScheduler` of its region;
 *  - anything else falls back to global.
 *
 * And [owns] asks Folia whether the current thread owns that thing, so a hop already on the right
 * region is inline. All of Folia's schedulers accept submissions from any thread.
 */
class FoliaThreading(private val plugin: Plugin) : Threading {

    override val isGlobal: Boolean
        get() = Bukkit.isGlobalTickThread()

    override fun owns(owner: Any): Boolean = when (owner) {
        is Entity -> Bukkit.isOwnedByCurrentRegion(owner)
        is Location -> Bukkit.isOwnedByCurrentRegion(owner)
        is Block -> Bukkit.isOwnedByCurrentRegion(owner)
        else -> isGlobal
    }

    override fun global(block: Runnable) {
        if (isGlobal) block.run() else Bukkit.getGlobalRegionScheduler().execute(plugin, block)
    }

    override fun owned(owner: Any, block: Runnable, retired: Runnable) {
        if (owns(owner)) {
            block.run()
            return
        }
        when (owner) {
            // `run` returns null when the entity is already gone: Folia's own `retired` only covers
            // removal AFTER scheduling, so the null case is handled here. Exactly one of the two runs.
            is Entity -> owner.scheduler.run(plugin, { block.run() }, retired) ?: retired.run()
            is Location -> Bukkit.getRegionScheduler().execute(plugin, owner, block)
            is Block -> Bukkit.getRegionScheduler().execute(plugin, owner.location, block)
            else -> global(block)
        }
    }

    override fun async(block: Runnable) {
        Bukkit.getAsyncScheduler().runNow(plugin) { block.run() }
    }
}
