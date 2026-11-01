package com.midesprojects.tempo

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Tempo's debug switch and its one way to say something.
 *
 * Off by default, and cheap while off: [debug] takes its message as a lambda, so a disabled call costs
 * one volatile read and builds no string. While on, every line goes to the `java.util.logging` logger
 * named `"Tempo"` at [Level.INFO], prefixed with its category.
 *
 * ```kotlin
 * TempoDebug.enabled = true                       // everything
 * TempoDebug.enable("task", "repeat")             // or only some categories
 * TempoDebug.debug("task") { "launched ${id}" }
 * ```
 *
 * It starts from the `tempo.debug` system property: `-Dtempo.debug=true` turns everything on, and
 * `-Dtempo.debug=task,repeat` turns on only those categories. Jarvis wires `/jarvis debug tempo` to
 * [enabled] and [enable]/[disable].
 *
 * Categories Tempo itself uses: [TASK] (launch, cancel, close), [REPEAT] (missed periods, failing
 * iterations) and [REPORT] (every failure, even those [warnEvery] would hold back).
 *
 * Outside debug mode Tempo only writes through a scheduler's `report` (the plugin's logger, or this
 * logger at `SEVERE` by default), and a repeating task that keeps failing says so once a minute.
 *
 * Thread-safe: every member can be called from any thread.
 */
object TempoDebug {

    const val TASK: String = "task"
    const val REPEAT: String = "repeat"
    const val REPORT: String = "report"

    /** Where Tempo writes: the JUL logger `"Tempo"`. A platform can attach its own handler or parent. */
    @JvmStatic
    val logger: Logger = Logger.getLogger("Tempo")

    private val categories: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * The master switch. `true` logs every category, whatever [enable] says. Starts from
     * `-Dtempo.debug=true` (or `1`, `on`, `all`, `*`).
     */
    @Volatile
    @JvmStatic
    var enabled: Boolean = false

    /** Whether any category was turned on with [enable]; keeps [isEnabled] a single read when none is. */
    @Volatile
    private var anyCategory: Boolean = false

    init {
        val property = System.getProperty("tempo.debug")?.trim().orEmpty()
        when (property.lowercase()) {
            "", "false", "0", "off" -> Unit
            "true", "1", "on", "all", "*" -> enabled = true
            else -> enable(*property.split(',').map(String::trim).filter(String::isNotEmpty).toTypedArray())
        }
    }

    /** Turns on only these [names]; [enabled] stays as it is. */
    @JvmStatic
    fun enable(vararg names: String) {
        categories += names.map(String::lowercase)
        anyCategory = categories.isNotEmpty()
    }

    /** Turns these [names] off again; with no arguments, every category. */
    @JvmStatic
    fun disable(vararg names: String) {
        if (names.isEmpty()) categories.clear() else categories -= names.map(String::lowercase).toSet()
        anyCategory = categories.isNotEmpty()
    }

    /** The categories turned on one by one, for a `/debug` status line. */
    @JvmStatic
    fun enabledCategories(): Set<String> = categories.toSet()

    /** Whether [category] would be logged right now. */
    @JvmStatic
    fun isEnabled(category: String): Boolean =
        enabled || (anyCategory && category.lowercase() in categories)

    /** Logs [message] under [category] when that category is on. Free when it is off. */
    inline fun debug(category: String, message: () -> String) {
        if (isEnabled(category)) log(category, message(), null)
    }

    /** Same as [debug], with the [cause]'s stack trace. */
    inline fun debug(category: String, cause: Throwable?, message: () -> String) {
        if (isEnabled(category)) log(category, message(), cause)
    }

    /** Writes one debug line. Public only because [debug] is inline; call [debug]. */
    @JvmStatic
    fun log(category: String, message: String, cause: Throwable?) {
        logger.log(Level.INFO, "[$category] $message", cause)
    }

    private val lastWarnings = ConcurrentHashMap<String, AtomicLong>()
    private val suppressed = ConcurrentHashMap<String, AtomicLong>()

    /**
     * A real error that may repeat on every message: logged at [Level.WARNING] the first time and then
     * at most once per [intervalMillis] per [key], with how many were held back in between. In debug
     * mode for [category] every occurrence is logged.
     *
     * The key table is bounded (old keys are dropped past a few thousand), so per-subject keys are fine.
     */
    @JvmStatic
    @JvmOverloads
    fun warnEvery(
        key: String,
        category: String,
        message: String,
        cause: Throwable? = null,
        intervalMillis: Long = 60_000,
    ) {
        if (isEnabled(category)) {
            logger.log(Level.WARNING, "[$category] $message", cause)
            return
        }
        val now = System.currentTimeMillis()
        val last = lastWarnings.computeIfAbsent(key) {
            if (lastWarnings.size > MAX_KEYS) {
                lastWarnings.clear()
                suppressed.clear()
            }
            AtomicLong(0)
        }
        val previous = last.get()
        if (previous != 0L && now - previous < intervalMillis) {
            suppressed.computeIfAbsent(key) { AtomicLong() }.incrementAndGet()
            return
        }
        if (!last.compareAndSet(previous, now)) {
            suppressed.computeIfAbsent(key) { AtomicLong() }.incrementAndGet()
            return
        }
        val held = suppressed[key]?.getAndSet(0) ?: 0
        val suffix = if (held > 0) " ($held more like this in the last ${intervalMillis / 1000}s)" else ""
        logger.log(Level.WARNING, "[$category] $message$suffix", cause)
    }

    private const val MAX_KEYS = 4_096
}
