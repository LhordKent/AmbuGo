package com.example.eldroid_draft.driver

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletopDemoResetTest {
    @Test fun cachedRedCannotConfirmResetAfterSendingPriority() {
        assertFalse(isDemoResetConfirmed(true, true, 100L, 100L, false))
        assertFalse(isDemoResetConfirmed(true, true, null, 100L, false))
        assertTrue(isDemoResetConfirmed(true, true, 101L, 100L, false))
    }

    @Test fun partialRedReportCannotConfirmWhileGreenOutputIsOnOrUnknown() {
        assertFalse(isDemoResetConfirmed(true, true, 101L, 100L, true))
        assertFalse(isDemoResetConfirmed(true, true, 101L, 100L, null))
    }

    @Test fun firebaseWriteAndHardwareRedAreBothRequired() {
        assertFalse(isDemoResetConfirmed(false, true, 101L, 100L, false))
        assertFalse(isDemoResetConfirmed(true, false, 101L, 100L, false))
    }

    @Test fun stopBeforePriorityCanUseExistingRed() {
        assertTrue(isDemoResetConfirmed(true, true, 100L, null, false))
    }
}
