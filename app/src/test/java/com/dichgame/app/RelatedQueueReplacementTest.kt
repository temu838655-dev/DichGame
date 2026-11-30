package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayDeque

class RelatedQueueReplacementTest {
    @Test fun replacementStaysAtOldDialoguePosition() {
        val queue = ArrayDeque(listOf("A-partial", "B", "C"))
        assertTrue(queue.replaceRelatedPreservingPosition("A-full") { it.startsWith("A-") })
        assertEquals(listOf("A-full", "B", "C"), queue.toList())
    }

    @Test fun allRelatedPartialsAreRemovedAndOtherOrderIsKept() {
        val queue = ArrayDeque(listOf("A-1", "B", "A-2", "C"))
        assertTrue(queue.replaceRelatedPreservingPosition("A-full") { it.startsWith("A-") })
        assertEquals(listOf("A-full", "B", "C"), queue.toList())
    }

    @Test fun unrelatedReplacementDoesNotChangeQueue() {
        val queue = ArrayDeque(listOf("A", "B"))
        assertFalse(queue.replaceRelatedPreservingPosition("C") { it == "X" })
        assertEquals(listOf("A", "B"), queue.toList())
    }

    @Test fun knownDifferentSpeakersAreNotMerged() {
        assertFalse(subtitleSpeakersMayMatch("Anna", "Geralt"))
        assertTrue(subtitleSpeakersMayMatch("Anna", "ANNA"))
        assertTrue(subtitleSpeakersMayMatch(null, "Anna"))
        assertTrue(subtitleSpeakersMayMatch("Anna", null))
    }
}
