package com.dichgame.app

import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class OrderedFlightTest {
    private fun flight(max: Int = 3, stall: Long = 25_000L) = OrderedFlight<String, String>(max, stall)

    @Test fun laterFinishingFirstWaitsForEarlierAndNothingIsDropped() {
        val f = flight()
        val a = f.begin("A", 0); val b = f.begin("B", 10); val c = f.begin("C", 20)
        assertTrue(f.finish(c, "c").isEmpty())
        assertTrue(f.finish(b, "b").isEmpty())
        val ready = f.finish(a, "a")
        assertEquals(listOf("A", "B", "C"), ready.map { it.job })
        assertEquals(listOf("a", "b", "c"), ready.map { it.result })
        assertEquals(0, f.inFlight)
    }

    @Test fun respectsInFlightLimit() {
        val f = flight(max = 2)
        assertTrue(f.hasRoom())
        val a = f.begin("A", 0); f.begin("B", 0)
        assertFalse(f.hasRoom())
        f.finish(a, "a")
        assertTrue(f.hasRoom())
    }

    @Test fun finishedJobsWaitingForAnEarlierOneDoNotBlockNewRequests() {
        val f = flight(max = 2)
        val a = f.begin("A", 0); val b = f.begin("B", 0)
        assertFalse(f.hasRoom())
        assertTrue(f.finish(b, "b").isEmpty())
        assertTrue("B đã dịch xong, chỉ chờ tới lượt hiện, không được chiếm chỗ của câu mới", f.hasRoom())
        f.begin("C", 100)
        assertFalse(f.hasRoom())
        assertEquals(3, f.inFlight)
        assertEquals(listOf("A", "B"), f.finish(a, "a").map { it.job })
    }

    @Test fun failedTranslationKeepsItsPlaceInOrder() {
        val f = flight()
        val a = f.begin("A", 0); val b = f.begin("B", 0)
        assertTrue(f.finish(b, "b").isEmpty())
        val ready = f.finish(a, null)
        assertEquals(listOf("A", "B"), ready.map { it.job })
        assertEquals(null, ready[0].result)
        assertFalse(ready[0].abandoned)
    }

    @Test fun stalledJobIsAbandonedAndFollowersAreReleased() {
        val f = flight(stall = 25_000L)
        val a = f.begin("A", 0); val b = f.begin("B", 1_000)
        assertTrue(f.finish(b, "b").isEmpty())
        assertTrue(f.reap(24_000L).isEmpty())
        val ready = f.reap(25_000L)
        assertEquals(listOf("A", "B"), ready.map { it.job })
        assertTrue(ready[0].abandoned)
        assertFalse(ready[1].abandoned)
        assertTrue("trả lời muộn của việc đã bỏ phải bị bỏ qua", f.finish(a, "late").isEmpty())
    }

    @Test fun clearIgnoresEveryLateResult() {
        val f = flight()
        val a = f.begin("A", 0); val b = f.begin("B", 0)
        f.clear()
        assertEquals(0, f.inFlight)
        assertTrue(f.finish(a, "a").isEmpty())
        assertTrue(f.finish(b, "b").isEmpty())
    }

    @Test fun finishingTwiceDeliversOnce() {
        val f = flight()
        val a = f.begin("A", 0)
        assertEquals(1, f.finish(a, "a").size)
        assertTrue(f.finish(a, "again").isEmpty())
    }

    @Test fun orderedJoinKeepsLineOrderAndFiresOnce() {
        var got: List<String?>? = null
        var fired = 0
        val j = OrderedJoin<String>(3) { got = it; fired++ }
        j.put(2, "c"); j.put(0, "a")
        assertEquals(0, fired)
        j.put(1, null)
        assertEquals(listOf<String?>("a", null, "c"), got)
        j.put(1, "dup"); j.put(5, "out of range")
        assertEquals(1, fired)
    }

    @Test fun orderedJoinIgnoresRepeatedIndex() {
        var fired = 0
        val j = OrderedJoin<String>(2) { fired++ }
        j.put(0, "a"); j.put(0, "a2")
        assertEquals(0, fired)
        j.put(1, "b")
        assertEquals(1, fired)
    }

    @Test fun liveRetryPlanGivesUpOnSlowFailureButRetriesFastOnes() {
        val plan = AiRetry.Plan.live()
        var t = 0L
        var slow = 0
        try {
            AiRetry.run(plan, { t += it }, { t }) { slow++; t += 10_000L; throw SocketTimeoutException("read timed out") }
            fail("phải ném lỗi")
        } catch (_: SocketTimeoutException) { }
        assertEquals("lần đọc quá thời gian đã tốn 10 giây thì không thử thêm", 1, slow)

        t = 0L
        var fast = 0
        val r = AiRetry.run(plan, { t += it }, { t }) { fast++; t += 200L; if (fast < 3) throw AiException(503, "x") else "ok" }
        assertEquals("ok", r)
        assertEquals(3, fast)
        assertTrue("tổng thời gian chờ thử lại ngắn", t < 3_000L)
    }
}
