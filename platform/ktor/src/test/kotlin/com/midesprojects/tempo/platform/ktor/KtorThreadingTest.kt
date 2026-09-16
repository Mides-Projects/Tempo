package com.midesprojects.tempo.platform.ktor

import io.ktor.server.application.Application
import io.ktor.server.testing.testApplication
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class KtorThreadingTest {

    private fun await(latch: CountDownLatch) = assertTrue(latch.await(5, TimeUnit.SECONDS), "timed out")

    @Test
    fun `one scheduler per application, closed when the application stops`() = testApplication {
        var app: Application? = null
        application {
            app = this
            assertSame(tempo(), tempo(), "the second call returns the first scheduler")
        }
        startApplication()
        val scheduler = app!!.tempo()

        val done = CountDownLatch(1)
        var hopped: String? = null
        scheduler.async {
            hopped = sync { Thread.currentThread().name }
            done.countDown()
        }
        await(done)
        assertFalse(hopped!!.startsWith("Tempo-"), "sync leaves the pool; ran on $hopped")
        assertFalse(scheduler.isClosed)
    }

    @Test
    fun `stopping the application closes its scheduler`() {
        var scheduler: com.midesprojects.tempo.Scheduler? = null
        testApplication {
            application { scheduler = tempo() }
            startApplication()
        }
        assertTrue(scheduler!!.isClosed)
    }
}
