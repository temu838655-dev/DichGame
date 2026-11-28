package com.dichgame.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentLinesTest {
    @Test fun newestFirstAndCapped() {
        RecentLines.clear()
        for (i in 1..60) RecentLines.add("Line number $i here", "Câu số $i", null, false, i.toLong())
        val s = RecentLines.snapshot()
        assertEquals(40, s.size)
        assertEquals("Line number 60 here", s.first().orig)
        assertEquals("Line number 21 here", s.last().orig)
    }

    @Test fun sameOriginalReplacesOlderEntry() {
        RecentLines.clear()
        RecentLines.add("Stay close to me.", "Ở gần tôi.", null, true, 1)
        RecentLines.add("Something else entirely.", "Chuyện khác.", "Anna", false, 2)
        RecentLines.add("stay close to me", "Đứng gần tôi.", null, false, 3)
        val s = RecentLines.snapshot()
        assertEquals(2, s.size)
        assertEquals("Đứng gần tôi.", s[0].vi)
        assertTrue(!s[0].unsure)
        assertEquals("Anna", s[1].speaker)
    }


    @Test fun identicalOriginalFromDifferentSpeakersKeepsSeparateEntries() {
        RecentLines.clear()
        RecentLines.add("I will remember this.", "Tôi sẽ nhớ điều này.", "Anna", false, 1)
        RecentLines.add("I will remember this.", "Tôi sẽ ghi nhớ.", "Ben", false, 2)

        val s = RecentLines.snapshot()
        assertEquals(2, s.size)
        assertEquals("Ben", s[0].speaker)
        assertEquals("Anna", s[1].speaker)
    }

    @Test fun sameSpeakerCorrectionReplacesOnlyThatSpeakersEntry() {
        RecentLines.clear()
        RecentLines.add("Stay close to me.", "Ở gần tôi.", "Anna", true, 1)
        RecentLines.add("Stay close to me.", "Hãy ở sát bên tôi.", "Ben", false, 2)
        RecentLines.add("stay close to me", "Đừng rời xa tôi.", "Anna", false, 3)

        val s = RecentLines.snapshot()
        assertEquals(2, s.size)
        assertEquals("Đừng rời xa tôi.", s[0].vi)
        assertEquals("Anna", s[0].speaker)
        assertEquals("Hãy ở sát bên tôi.", s[1].vi)
        assertEquals("Ben", s[1].speaker)
    }

    @Test fun unknownSpeakerDoesNotOverwriteSeveralKnownSpeakerEntries() {
        RecentLines.clear()
        RecentLines.add("We are not leaving.", "Chúng ta không đi.", "Anna", false, 1)
        RecentLines.add("We are not leaving.", "Chúng ta sẽ ở lại.", "Ben", false, 2)
        RecentLines.add("We are not leaving.", "Không ai rời đi.", null, false, 3)

        val s = RecentLines.snapshot()
        assertEquals(3, s.size)
        assertEquals(null, s[0].speaker)
        assertEquals("Ben", s[1].speaker)
        assertEquals("Anna", s[2].speaker)
    }


    @Test fun knownSpeakerCorrectionDoesNotEraseAmbiguousUnknownEntry() {
        RecentLines.clear()
        RecentLines.add("We are not leaving.", "Chúng ta không đi.", "Anna", false, 1)
        RecentLines.add("We are not leaving.", "Chúng ta sẽ ở lại.", "Ben", false, 2)
        RecentLines.add("We are not leaving.", "Không ai rời đi.", null, false, 3)
        RecentLines.add("We are not leaving.", "Anna: Chúng ta sẽ không đi.", "Anna", false, 4)

        val s = RecentLines.snapshot()
        assertEquals(3, s.size)
        assertEquals("Anna: Chúng ta sẽ không đi.", s[0].vi)
        assertEquals("Anna", s[0].speaker)
        assertEquals(null, s[1].speaker)
        assertEquals("Ben", s[2].speaker)
    }

    @Test fun unknownSpeakerCanRefreshSingleUnambiguousEntry() {
        RecentLines.clear()
        RecentLines.add("Keep moving.", "Tiếp tục di chuyển.", "Anna", true, 1)
        RecentLines.add("Keep moving.", "Cứ tiếp tục.", null, false, 2)

        val s = RecentLines.snapshot()
        assertEquals(1, s.size)
        assertEquals("Cứ tiếp tục.", s.single().vi)
        assertEquals(null, s.single().speaker)
    }

    @Test fun sameOriginalAndSpeakerInDifferentLanguagesRemainSeparate() {
        RecentLines.clear()
        RecentLines.add("We are ready.", "Chúng ta sẵn sàng.", "Anna", false, 1, "en")
        RecentLines.add("We are ready.", "Chúng ta đã chuẩn bị.", "Anna", false, 2, "fr")

        val s = RecentLines.snapshot()
        assertEquals(2, s.size)
        assertEquals("fr", s[0].lang)
        assertEquals("en", s[1].lang)
    }

    @Test fun blanksAreIgnoredAndClearWorks() {
        RecentLines.clear()
        RecentLines.add("  ", "x", null, false, 1)
        RecentLines.add("Hello there friend", "", null, false, 1)
        RecentLines.add("...", "chấm", null, false, 1)
        assertTrue(RecentLines.snapshot().isEmpty())
        RecentLines.add("Hello there friend", "Chào bạn", null, false, 1)
        RecentLines.clear()
        assertTrue(RecentLines.snapshot().isEmpty())
    }
}
