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
}
