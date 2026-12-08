package com.assistant.domain.common

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class AppDispatchersTest {

    private val dispatchers = AppDispatchers(io = Dispatchers.IO, default = Dispatchers.Default, main = Dispatchers.Main)

    @Test
    fun nativeEngineDispatcherNeverRunsTwoCallsAtOnce() = runBlocking {
        val native = dispatchers.newNativeEngineDispatcher()
        val running = AtomicInteger(0)
        val mostAtOnce = AtomicInteger(0)

        (1..8).map {
            async(Dispatchers.Default) {
                withContext(native) {
                    val now = running.incrementAndGet()
                    mostAtOnce.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                    Thread.sleep(20) // a blocking native call
                    running.decrementAndGet()
                }
            }
        }.awaitAll()

        assertEquals(1, mostAtOnce.get())
    }

    @Test
    fun twoEnginesDoNotWaitForEachOther() = runBlocking {
        val first = dispatchers.newNativeEngineDispatcher()
        val second = dispatchers.newNativeEngineDispatcher()
        val running = AtomicInteger(0)
        val mostAtOnce = AtomicInteger(0)
        val bothStarted = java.util.concurrent.CountDownLatch(2)

        listOf(first, second).map { engine ->
            async(Dispatchers.Default) {
                withContext(engine) {
                    mostAtOnce.accumulateAndGet(running.incrementAndGet()) { a, b -> maxOf(a, b) }
                    bothStarted.countDown()
                    bothStarted.await(2, java.util.concurrent.TimeUnit.SECONDS)
                    running.decrementAndGet()
                }
            }
        }.awaitAll()

        assertEquals(2, mostAtOnce.get())
    }
}
