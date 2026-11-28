package com.dichgame.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationWatchdogPolicyTest {
    @Test fun requestIsNotExpiredBeforeFullWindow() {
        assertFalse(TranslationWatchdogPolicy.isExpired(10_000L, 79_999L))
    }

    @Test fun requestExpiresAtExactBoundary() {
        assertTrue(TranslationWatchdogPolicy.isExpired(10_000L, 80_000L))
    }

    @Test fun elapsedClockMovingBackwardsDoesNotExpireRequest() {
        assertFalse(TranslationWatchdogPolicy.isExpired(20_000L, 19_999L))
    }
}
