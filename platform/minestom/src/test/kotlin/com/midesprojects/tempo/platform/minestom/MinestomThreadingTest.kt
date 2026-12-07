package com.midesprojects.tempo.platform.minestom

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import net.minestom.testing.Env
import net.minestom.testing.EnvTest

@EnvTest
class MinestomThreadingTest {

    @Test
    fun `global from another thread waits for the next tick`(env: Env) {
        val threading = MinestomThreading(env.process().scheduler())
        val ran = mutableListOf<String>()

        assertFalse(threading.isGlobal)
        threading.global { ran += "global" }
        threading.owned(Any(), { ran += "owned" })
        assertTrue(ran.isEmpty())

        env.tick()
        assertEquals(listOf("global", "owned"), ran)
    }

    @Test
    fun `async runs off the calling thread and is dropped after close`(env: Env) {
        val threading = MinestomThreading(env.process().scheduler())
        val ranOn = AtomicReference<Thread>()
        val done = CountDownLatch(1)

        threading.async { ranOn.set(Thread.currentThread()); done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertNotSame(Thread.currentThread(), ranOn.get())
        assertTrue(ranOn.get().isVirtual)

        threading.close()
        threading.async { error("ran after close") }
    }
}
