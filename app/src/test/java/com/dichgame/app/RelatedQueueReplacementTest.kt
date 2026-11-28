package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque

class RelatedQueueReplacementTest {
    @Test fun replacementStaysAtOldDialoguePosition() {
        val queue = ArrayDeque<String>()
        queue.addLast("A-partial")
        queue.addLast("B")
        queue.addLast("C")

        assertTrue(queue.replaceRelatedPreservingPosition("A-full") { it.startsWith("A-") })
        assertEquals(listOf("A-full", "B", "C"), queue.toList())
    }

    @Test fun allRelatedPartialsAreRemovedButUnrelatedOrderIsKept() {
        val queue = ArrayDeque<String>()
        queue.addLast("A-partial-1")
        queue.addLast("B")
        queue.addLast("A-partial-2")
        queue.addLast("C")

        assertTrue(queue.replaceRelatedPreservingPosition("A-full") { it.startsWith("A-") })
        assertEquals(listOf("A-full", "B", "C"), queue.toList())
    }

    @Test fun unrelatedReplacementDoesNotChangeQueue() {
        val queue = ArrayDeque(listOf("A", "B"))
        assertFalse(queue.replaceRelatedPreservingPosition("C") { it == "X" })
        assertEquals(listOf("A", "B"), queue.toList())
    }

    @Test fun matchPredicateIsEvaluatedOnlyOncePerQueuedItem() {
        val queue = ArrayDeque(listOf("A-partial", "B", "A-tail"))
        val calls = HashMap<String, Int>()

        assertTrue(queue.replaceRelatedPreservingPosition("A-full") { item ->
            calls[item] = (calls[item] ?: 0) + 1
            item.startsWith("A-")
        })

        assertEquals(mapOf("A-partial" to 1, "B" to 1, "A-tail" to 1), calls)
        assertEquals(listOf("A-full", "B"), queue.toList())
    }
    @Test fun knownDifferentSpeakersMustNotBeMerged() {
        assertFalse(subtitleSpeakersMayMatch("Anna", "Geralt"))
    }

    @Test fun speakerComparisonIsCaseInsensitive() {
        assertTrue(subtitleSpeakersMayMatch("Anna", "ANNA"))
    }

    @Test fun unknownSpeakerDoesNotBlockTextBasedMatching() {
        assertTrue(subtitleSpeakersMayMatch(null, "Anna"))
        assertTrue(subtitleSpeakersMayMatch("Anna", null))
        assertTrue(subtitleSpeakersMayMatch(null, null))
    }

    @Test fun overflowEvictionRemovesOldestTimestampNotSimplyHead() {
        val queue = ArrayDeque(listOf("recent-correction", "middle", "oldest"))
        val times = mapOf("recent-correction" to 9_000L, "middle" to 5_000L, "oldest" to 1_000L)

        assertEquals("oldest", queue.removeOldestBy { times.getValue(it) })
        assertEquals(listOf("recent-correction", "middle"), queue.toList())
    }

    @Test fun equalTimestampsEvictFirstOccurrenceDeterministically() {
        val queue = ArrayDeque(listOf("first", "second", "third"))

        assertEquals("first", queue.removeOldestBy { 100L })
        assertEquals(listOf("second", "third"), queue.toList())
    }

    @Test fun removingOldestFromEmptyQueueReturnsNull() {
        val queue = ArrayDeque<String>()

        assertEquals(null, queue.removeOldestBy { 0L })
        assertTrue(queue.isEmpty())
    }

    @Test fun staleJobIsSkippedOnlyWhenNewerWorkIsWaiting() {
        assertTrue(shouldSkipStaleQueuedJob(8_001L, hasNewerJobs = true))
        assertFalse(shouldSkipStaleQueuedJob(8_001L, hasNewerJobs = false))
    }

    @Test fun staleJobAtBoundaryIsNotSkipped() {
        assertFalse(shouldSkipStaleQueuedJob(8_000L, hasNewerJobs = true))
    }

    @Test fun freshJobIsNeverSkipped() {
        assertFalse(shouldSkipStaleQueuedJob(1_000L, hasNewerJobs = true))
    }

    @Test fun stalePolicyRequiresAnActuallyNewerTimestamp() {
        assertTrue(hasNewerQueuedJob(100L, listOf(90L, 101L)))
        assertFalse(hasNewerQueuedJob(100L, listOf(90L, 100L)))
        assertFalse(hasNewerQueuedJob(100L, emptyList()))
    }

}
