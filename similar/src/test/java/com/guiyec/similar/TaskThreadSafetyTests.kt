package com.guiyec.similar

import org.junit.Assert
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class TaskThreadSafetyTests {

    private fun response() = Response(ResponseData("ok".toByteArray()), 200, emptyMap())

    @Test
    fun testBlocksAttachedWhileTheTaskCompletesOnAnotherThreadRunExactlyOnce() {
        repeat(2_000) {
            val task = Task<Int>()
            val calls = AtomicInteger()
            val start = CountDownLatch(1)
            val completer = thread { start.await(); task.complete(1) }
            start.countDown()
            repeat(50) {
                task.sink { calls.incrementAndGet() }
                task.always { calls.incrementAndGet() }
            }
            completer.join()
            Assert.assertEquals(100, calls.get())
        }
    }

    @Test
    fun testBlocksAttachedAfterANullOutputStillRun() {
        val task = Task<String?>()
        task.complete(null)
        var sinkCalled = false
        var alwaysCalled = false
        task.sink { sinkCalled = true }
        task.always { alwaysCalled = true }
        Assert.assertTrue(sinkCalled)
        Assert.assertTrue(alwaysCalled)
    }

    @Test
    fun testFailedTaskRunsLateCatchAndAlways() {
        val task = Task<Int>()
        task.fail(RequestError.LocalError(Exception("offline")))
        var caught = false
        var always = false
        task.catch { caught = true }.always { always = true }
        Assert.assertTrue(caught)
        Assert.assertTrue(always)
    }

    @Test
    fun testRepositoryWithSynchronousResponsesFetchesAgainOnForceUpdate() {
        var requests = 0
        val repository = Repository({ requests++; Task(response()) }) { it.string }
        var first: String? = null
        var second: String? = null
        repository.fetch().sink { first = it }
        repository.fetch(forceUpdate = true).sink { second = it }
        Assert.assertEquals("ok", first)
        Assert.assertEquals("ok", second)
        Assert.assertEquals(2, requests)
    }

    @Test
    fun testRepositoryCompletesFetchesMadeWhileAResponseArrivesOnAnotherThread() {
        repeat(500) {
            val pending = Task<Response>()
            val repository = Repository({ pending }) { it.string }
            val completed = AtomicInteger()
            repository.fetch().sink { completed.incrementAndGet() }
            val start = CountDownLatch(1)
            val responder = thread { start.await(); pending.complete(response()) }
            start.countDown()
            repeat(20) { repository.fetch().sink { completed.incrementAndGet() } }
            responder.join()
            Assert.assertEquals(21, completed.get())
        }
    }
}
