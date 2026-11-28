package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashRescueTest {
    private fun u(text: String, speaker: String? = null, nameLike: Boolean = false) = Utterance(speaker, text, nameLike)
    private val line = listOf(u("Stay close to me."))

    @Test fun scanDelayIsCappedOnlyWhenOn() {
        assertEquals(250L, FlashRescue.scanDelay(400L, true))
        assertEquals(250L, FlashRescue.scanDelay(800L, true))
        assertEquals(150L, FlashRescue.scanDelay(150L, true))
        assertEquals(400L, FlashRescue.scanDelay(400L, false))
        assertEquals(800L, FlashRescue.scanDelay(800L, false))
    }

    @Test fun singleReadLineThatVanishesIsRescued() {
        assertTrue(FlashRescue.worthRescuing(line, reads = 1, need = 2, lastReadAt = 1_000, now = 1_300, next = null))
    }

    @Test fun singleReadLineReplacedByUnrelatedLineIsRescued() {
        assertTrue(FlashRescue.worthRescuing(line, 1, 2, 1_000, 1_300, listOf(u("Where are you going?"))))
    }

    @Test fun lineAlreadyReadEnoughOrNeverReadIsNotRescued() {
        // đủ lần đọc thì đã được dịch bằng đường thường; chưa đọc lần nào thì không có gì để cứu
        assertFalse(FlashRescue.worthRescuing(line, reads = 2, need = 2, lastReadAt = 1_000, now = 1_300, next = null))
        assertFalse(FlashRescue.worthRescuing(line, reads = 0, need = 2, lastReadAt = 1_000, now = 1_300, next = null))
        assertFalse(FlashRescue.worthRescuing(emptyList(), 1, 2, 1_000, 1_300, null))
    }

    @Test fun nameCardAloneIsNotRescued() {
        assertFalse(FlashRescue.worthRescuing(listOf(u("Commander Shepard", nameLike = true)), 1, 2, 1_000, 1_300, null))
    }

    @Test fun shortLineIsNotRescued() {
        assertFalse(FlashRescue.worthRescuing(listOf(u("Hi!")), 1, 2, 1_000, 1_300, null))
        assertFalse(FlashRescue.worthRescuing(listOf(u("Run!")), 1, 2, 1_000, 1_300, null))
        assertTrue(FlashRescue.worthRescuing(listOf(u("Stop!")), 1, 2, 1_000, 1_300, null))
    }

    @Test fun oneShortPartAmongSeveralBlocksTheRescue() {
        val two = listOf(u("Stay close to me."), u("No"))
        assertFalse(FlashRescue.worthRescuing(two, 1, 2, 1_000, 1_300, null))
    }

    @Test fun staleCandidateIsNotRescued() {
        assertTrue(FlashRescue.worthRescuing(line, 1, 2, 1_000, 1_000 + FlashRescue.MAX_GAP_MS, null))
        assertFalse(FlashRescue.worthRescuing(line, 1, 2, 1_000, 1_001 + FlashRescue.MAX_GAP_MS, null))
    }

    @Test fun typewriterGrowthIsNotRescued() {
        // "Hello wor" -> "Hello world": bản sau mới là câu đầy đủ, không dịch bản dở
        assertFalse(FlashRescue.worthRescuing(listOf(u("Hello wor")), 1, 2, 1_000, 1_300, listOf(u("Hello world"))))
        assertFalse(FlashRescue.worthRescuing(listOf(u("Hello there.")), 1, 2, 1_000, 1_300, listOf(u("Hello there. Who are you?"))))
    }

    @Test fun ocrJitterOfSameLineIsNotRescued() {
        assertFalse(FlashRescue.worthRescuing(listOf(u("Where are you going?")), 1, 2, 1_000, 1_300, listOf(u("Wherc are you going?"))))
    }

    @Test fun similarButDifferentSentencesAreBothKept() {
        assertTrue(FlashRescue.worthRescuing(listOf(u("I don't know.")), 1, 2, 1_000, 1_300, listOf(u("I don't care."))))
    }

    @Test fun sameLineChangingDetectsPrefixesBothWays() {
        assertTrue(FlashRescue.sameLineChanging(listOf(u("Hello world")), listOf(u("Hello"))))
        assertTrue(FlashRescue.sameLineChanging(listOf(u("Hello")), listOf(u("Hello world"))))
        assertFalse(FlashRescue.sameLineChanging(listOf(u("Hello world")), listOf(u("Goodbye now"))))
        assertFalse(FlashRescue.sameLineChanging(emptyList(), listOf(u("Hello"))))
    }
}
