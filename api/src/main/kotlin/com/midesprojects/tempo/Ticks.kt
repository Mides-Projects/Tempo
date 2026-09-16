package com.midesprojects.tempo

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Server ticks as a [Duration]: `20.ticks` is one second. */
val Int.ticks: Duration get() = (this * 50L).milliseconds

/** Server ticks as a [Duration]: `20L.ticks` is one second. */
val Long.ticks: Duration get() = (this * 50L).milliseconds
