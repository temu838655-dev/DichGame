package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceLangAutoTest {
    @Test fun japaneseTextSwitchesAtOnceFromEnglish() {
        val a = SourceLangAuto("en")
        assertEquals("ja", a.observe("どこへ行くの？今夜はそばにいて。"))
        assertEquals("ja", a.current)
    }

    @Test fun koreanAndRussianSwitchAtOnce() {
        assertEquals("ko", SourceLangAuto("en").observe("오늘 밤 어디로 가니? 내 곁에 있어."))
        assertEquals("ru", SourceLangAuto("en").observe("Куда ты идёшь сегодня вечером?"))
    }

    @Test fun cjkBackToEnglishNeedsRepeatedEvidence() {
        val a = SourceLangAuto("ja")
        val line = "Where are you going tonight? Stay close to me."
        assertNull(a.observe(line))
        assertNull(a.observe(line))
        assertEquals("en", a.observe(line))
    }

    @Test fun latinToLatinNeedsThreeInARow() {
        val a = SourceLangAuto("en")
        val fr = "Je ne sais pas où tu vas, mais reste avec moi ce soir."
        assertNull(a.observe(fr))
        assertNull(a.observe(fr))
        assertEquals("fr", a.observe(fr))
    }

    @Test fun oneStrayLineDoesNotSwitch() {
        val a = SourceLangAuto("en")
        assertNull(a.observe("Je ne sais pas où tu vas, mais reste avec moi ce soir."))
        assertNull(a.observe("Where are you going tonight? Stay close to me."))
        assertNull(a.observe("Je ne sais pas où tu vas, mais reste avec moi ce soir."))
        assertEquals("en", a.current)
    }

    @Test fun vietnameseSubtitlesNeverSwitchTheSourceLanguage() {
        val a = SourceLangAuto("en")
        repeat(6) { assertNull(a.observe("Bạn đang đi đâu vào tối nay? Hãy ở gần tôi.")) }
        assertEquals("en", a.current)
    }

    @Test fun kanjiOnlyLineDoesNotFlipJapaneseToChinese() {
        val a = SourceLangAuto("ja")
        assertNull(a.observe("本当に大丈夫"))
        assertEquals("ja", a.current)
    }

    @Test fun sameLanguageStaysPut() {
        val a = SourceLangAuto("en")
        assertNull(a.observe("Where are you going tonight? Stay close to me."))
    }

    @Test fun tooShortOrEmptyTextIsIgnored() {
        val a = SourceLangAuto("en")
        assertNull(a.observe(""))
        assertNull(a.observe("あ"))
        assertNull(a.observe("12:30"))
    }

    @Test fun resetChangesTheBaseline() {
        val a = SourceLangAuto("en")
        a.reset("ja")
        assertEquals("ja", a.current)
        assertNull(a.observe("どこへ行くの？今夜はそばにいて。"))
    }
}
