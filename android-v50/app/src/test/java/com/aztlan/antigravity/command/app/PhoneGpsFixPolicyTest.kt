package com.aztlan.antigravity.command.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneGpsFixPolicyTest {
    private val now = 1_800_000_000_000L

    @Test fun rejectsAndroidNoFixOrigin() {
        val fix = PhoneGpsFix(0.0, 0.0, 5f, now)
        assertEquals(PhoneGpsFixProblem.NO_FIX_ORIGIN, PhoneGpsFixPolicy.problem(fix, now))
        assertFalse(PhoneGpsFixPolicy.isUsable(fix, now))
    }

    @Test fun rejectsAndroidMockLocation() {
        val fix = PhoneGpsFix(47.6062, -122.3321, 3f, now, provider = "gps", isMock = true)
        assertEquals(PhoneGpsFixProblem.MOCK_LOCATION, PhoneGpsFixPolicy.problem(fix, now))
    }

    @Test fun acceptsFreshAccurateFixInAfricaWithoutAssumingCountry() {
        val fix = PhoneGpsFix(-1.2864, 36.8172, 25f, now)
        assertTrue(PhoneGpsFixPolicy.isUsable(fix, now))
    }

    @Test fun rejectsStaleFix() {
        val fix = PhoneGpsFix(47.6062, -122.3321, 15f, now - PhoneGpsFixPolicy.MAX_AGE_MILLIS - 1)
        assertEquals(PhoneGpsFixProblem.STALE, PhoneGpsFixPolicy.problem(fix, now))
    }

    @Test fun rejectsFixWithoutAccuracyEstimate() {
        val fix = PhoneGpsFix(47.6062, -122.3321, null, now)
        assertEquals(PhoneGpsFixProblem.MISSING_ACCURACY, PhoneGpsFixPolicy.problem(fix, now))
    }

    @Test fun rejectsVeryLowConfidenceFix() {
        val fix = PhoneGpsFix(47.6062, -122.3321, PhoneGpsFixPolicy.MAX_ACCURACY_METERS + 1f, now)
        assertEquals(PhoneGpsFixProblem.ACCURACY_TOO_LOW, PhoneGpsFixPolicy.problem(fix, now))
    }

    @Test fun acceptsAccuracyAtConfiguredLimit() {
        val fix = PhoneGpsFix(47.6062, -122.3321, PhoneGpsFixPolicy.MAX_ACCURACY_METERS, now)
        assertTrue(PhoneGpsFixPolicy.isUsable(fix, now))
    }

    @Test fun rejectsMissingOrFutureTimestamp() {
        assertEquals(PhoneGpsFixProblem.INVALID_TIMESTAMP,
            PhoneGpsFixPolicy.problem(PhoneGpsFix(47.6062, -122.3321, 10f, 0L), now))
        assertEquals(PhoneGpsFixProblem.FUTURE_TIMESTAMP,
            PhoneGpsFixPolicy.problem(PhoneGpsFix(47.6062, -122.3321, 10f, now + 1L), now))
    }
}
