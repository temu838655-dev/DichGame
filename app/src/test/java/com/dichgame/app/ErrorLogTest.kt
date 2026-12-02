package com.dichgame.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ErrorLogTest {
    private class Mem(var text: String = "") : ErrorLog.Store {
        var saves = 0
        override fun load() = text
        override fun save(text: String) { this.text = text; saves++ }
    }

    @Before fun clean() = ErrorLog.resetForTest()
    @After fun clean2() = ErrorLog.resetForTest()

    @Test fun startsEmpty() {
        assertTrue(ErrorLog.isEmpty())
        assertEquals("", ErrorLog.render())
    }

    @Test fun newestEntryComesFirstAndKeepsAreaAndCode() {
        ErrorLog.add(ErrorLog.AREA_TRANSLATE, "mạng chập chờn", 503, now = 1_000)
        ErrorLog.add(ErrorLog.AREA_VOICE, "giọng AI lỗi", 0, now = 2_000)
        val s = ErrorLog.snapshot()
        assertEquals(ErrorLog.AREA_VOICE, s[0].area)
        assertEquals(503, s[1].code)
        val text = ErrorLog.render()
        assertTrue(text.lines()[0].contains("Giọng đọc"))
        assertTrue(text.lines()[1].contains("mã 503"))
    }

    @Test fun repeatedErrorsAreMergedIntoOneLineWithCount() {
        for (i in 0 until 5) ErrorLog.add(ErrorLog.AREA_TRANSLATE, "hết lượt", 429, now = 1_000L + i * 1_000)
        assertEquals(1, ErrorLog.size())
        assertEquals(5, ErrorLog.snapshot()[0].count)
        assertTrue(ErrorLog.render().contains("×5"))
    }

    @Test fun sameErrorLongAfterwardsIsANewLine() {
        ErrorLog.add(ErrorLog.AREA_TRANSLATE, "hết lượt", 429, now = 0)
        ErrorLog.add(ErrorLog.AREA_TRANSLATE, "hết lượt", 429, now = ErrorLog.DEDUPE_MS + 1)
        assertEquals(2, ErrorLog.size())
    }

    @Test fun differentCodesAreNotMerged() {
        ErrorLog.add(ErrorLog.AREA_TRANSLATE, "lỗi", 429, now = 0)
        ErrorLog.add(ErrorLog.AREA_TRANSLATE, "lỗi", 500, now = 1)
        assertEquals(2, ErrorLog.size())
    }

    @Test fun apiKeysAndTokensAreMaskedBeforeStoring() {
        val key = "AIzaSyD" + "a".repeat(32)
        ErrorLog.add(ErrorLog.AREA_KEY, "request lỗi https://x/y?key=$key và Authorization: Bearer abcdef1234567890 và $key", 400, now = 0)
        val text = ErrorLog.render()
        assertFalse(text.contains(key))
        assertFalse(text.contains("abcdef1234567890"))
        assertFalse(text.contains("aaaaaaaa"))
    }

    @Test fun skKeysAreMasked() {
        ErrorLog.add(ErrorLog.AREA_KEY, "sai khóa sk-proj-1234567890abcdefghij", 401, now = 0)
        assertFalse(ErrorLog.render().contains("1234567890abcdefghij"))
    }

    @Test fun messageIsSingleLineAndBounded() {
        ErrorLog.add(ErrorLog.AREA_SYSTEM, "dòng 1\ndòng 2\t" + "x".repeat(1000), 0, now = 0)
        val e = ErrorLog.snapshot()[0]
        assertFalse(e.message.contains('\n'))
        assertTrue(e.message.length <= ErrorLog.MAX_MESSAGE + 1)
        assertEquals(1, ErrorLog.render().lines().size)
    }

    @Test fun blankMessagesAreIgnored() {
        ErrorLog.add(ErrorLog.AREA_SYSTEM, "   ", 0, now = 0)
        assertTrue(ErrorLog.isEmpty())
    }

    @Test fun keepsOnlyTheNewestEntries() {
        for (i in 0 until ErrorLog.MAX_ENTRIES + 30) ErrorLog.add(ErrorLog.AREA_SYSTEM, "lỗi số $i", 0, now = i * 1_000L)
        assertEquals(ErrorLog.MAX_ENTRIES, ErrorLog.size())
        assertTrue(ErrorLog.snapshot()[0].message.endsWith("${ErrorLog.MAX_ENTRIES + 29}"))
    }

    @Test fun survivesRestartThroughTheStore() {
        val mem = Mem()
        ErrorLog.store = mem
        ErrorLog.add(ErrorLog.AREA_OCR, "không đọc được khung hình", 0, now = 5_000)
        ErrorLog.add(ErrorLog.AREA_OCR, "không đọc được khung hình", 0, now = 6_000)
        val saved = mem.text
        ErrorLog.resetForTest()
        ErrorLog.store = Mem(saved)
        val s = ErrorLog.snapshot()
        assertEquals(1, s.size)
        assertEquals(2, s[0].count)
        assertEquals(5_000L, s[0].first)
        assertEquals(6_000L, s[0].last)
        assertEquals("không đọc được khung hình", s[0].message)
    }

    @Test fun brokenStoredLinesAreSkipped() {
        ErrorLog.store = Mem("rác\n1\t2\t3\t4\tKhóa API\tlỗi thật\nvài\ttab")
        assertEquals(1, ErrorLog.size())
    }

    @Test fun clearEmptiesMemoryAndStore() {
        val mem = Mem()
        ErrorLog.store = mem
        ErrorLog.add(ErrorLog.AREA_SYSTEM, "x", 0, now = 0)
        ErrorLog.clear()
        assertTrue(ErrorLog.isEmpty())
        assertEquals("", mem.text)
    }

    @Test fun aFailingStoreNeverBreaksLogging() {
        ErrorLog.store = object : ErrorLog.Store {
            override fun load(): String = throw IllegalStateException("đọc hỏng")
            override fun save(text: String) { throw IllegalStateException("ghi hỏng") }
        }
        ErrorLog.add(ErrorLog.AREA_SYSTEM, "vẫn ghi được", 0, now = 0)
        assertEquals(1, ErrorLog.size())
    }

    @Test fun throwableOverloadUsesAiExceptionCode() {
        ErrorLog.add(ErrorLog.AREA_TRANSLATE, AiException(429, "Mọi khóa Gemini đều hết lượt"), now = 0)
        assertEquals(429, ErrorLog.snapshot()[0].code)
    }
}
