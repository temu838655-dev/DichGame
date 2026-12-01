package com.dichgame.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookupBackoffTest {
    private var clock = -5_000_000L
    private val backoff = LookupBackoff { clock }

    private fun pass(millis: Long) { clock += millis }

    @Test fun startsReadyEvenWithNegativeClock() {
        assertTrue(backoff.ready())
    }

    @Test fun missingServiceIsLeftAloneForTenMinutes() {
        backoff.failed(404)
        assertFalse(backoff.ready())
        pass(LookupBackoff.MISSING_MILLIS - 1)
        assertFalse(backoff.ready())
        pass(1)
        assertTrue(backoff.ready())
    }

    @Test fun oneNetworkHiccupDoesNotStopLookups() {
        backoff.failed(null)
        assertTrue(backoff.ready())
    }

    @Test fun repeatedFailuresPauseForAMinute() {
        backoff.failed(null)
        backoff.failed(503)
        assertFalse(backoff.ready())
        pass(LookupBackoff.PAUSE_MILLIS)
        assertTrue(backoff.ready())
        backoff.failed(null)
        assertFalse(backoff.ready())
    }

    @Test fun anAnswerResetsTheCount() {
        backoff.failed(null)
        backoff.answered()
        backoff.failed(null)
        assertTrue(backoff.ready())
    }

    @Test fun rejectedSingleSentenceDoesNotCount() {
        repeat(5) { backoff.failed(400) }
        assertTrue(backoff.ready())
    }
}
