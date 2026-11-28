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

}
