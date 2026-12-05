package com.dichgame.app

import java.util.PriorityQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mô phỏng thời gian ảo: mỗi giây có một câu mới, thời gian dịch lúc nhanh lúc có câu chậm, so hàng chờ một-việc với dịch song song. */
class RealtimeFlightSimulationTest {
    private class Result(val deliveredOrder: List<Int>, val lags: List<Long>)

    private val latency = longArrayOf(1_200, 1_500, 1_300, 7_000, 1_400, 1_200, 1_600, 1_300, 1_200, 5_500, 1_500, 1_300, 1_400, 1_200, 1_300,
        1_500, 1_200, 1_400, 1_300, 1_600, 1_200, 1_500, 1_400, 1_300, 1_200, 1_300, 1_500, 1_400, 1_200, 1_300)

    private fun run(cap: Int): Result {
        val flight = OrderedFlight<Int, Boolean>(cap, 25_000L)
        val queue = java.util.ArrayDeque<Int>()
        val slots = HashMap<Int, OrderedFlight.Slot<Int, Boolean>>()
        val events = PriorityQueue<Triple<Long, Int, Int>>(compareBy({ it.first }, { it.second }))
        for (i in latency.indices) events.add(Triple(i * 1_000L, 0, i))
        val order = ArrayList<Int>()
        val lags = ArrayList<Long>()
        fun release(ready: List<OrderedFlight.Ready<Int, Boolean>>, now: Long) {
            for (r in ready) { order.add(r.job); lags.add(now - r.job * 1_000L) }
        }
        while (events.isNotEmpty()) {
            val (now, kind, id) = events.poll()
            if (kind == 0) queue.addLast(id) else release(flight.finish(slots.getValue(id), true), now)
            while (flight.hasRoom() && queue.isNotEmpty()) {
                val job = queue.pollFirst()
                slots[job] = flight.begin(job, now)
                events.add(Triple(now + latency[job], 1, job))
            }
        }
        return Result(order, lags)
    }

    @Test fun parallelFlightLosesNoLineAndKeepsOrder() {
        val r = run(3)
        assertEquals((0 until 30).toList(), r.deliveredOrder)
    }

    @Test fun singleFlightAlsoKeepsEveryLineButLagsMuchMore() {
        val single = run(1)
        val parallel = run(3)
        assertEquals((0 until 30).toList(), single.deliveredOrder)
        assertTrue("một-việc: trễ tích lũy sau câu chậm (${single.lags.max()} ms)", single.lags.max() >= 8_000L)
        assertTrue("song song: trễ tối đa ${parallel.lags.max()} ms", parallel.lags.max() <= 7_500L)
        assertTrue(parallel.lags.max() < single.lags.max())
        val tail = parallel.lags.drop(20)
        assertTrue("sau khi hết câu chậm, độ trễ về mức một lần dịch (${tail.max()} ms)", tail.max() <= 1_700L)
    }
}
