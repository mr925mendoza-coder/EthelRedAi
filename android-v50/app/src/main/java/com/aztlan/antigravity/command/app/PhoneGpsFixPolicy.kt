package com.aztlan.antigravity.command.app

internal data class PhoneGpsFix(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val recordedAtMillis: Long,
    val provider: String? = null,
    val isMock: Boolean = false
)

internal enum class PhoneGpsFixProblem {
    NO_FIX,
    INVALID_COORDINATES,
    MOCK_LOCATION,
    NO_FIX_ORIGIN,
    INVALID_TIMESTAMP,
    FUTURE_TIMESTAMP,
    STALE,
    MISSING_ACCURACY,
    INVALID_ACCURACY,
    ACCURACY_TOO_LOW
}

/** Rejects platform placeholders and low-confidence/stale fixes before camera movement. */
internal object PhoneGpsFixPolicy {
    const val MAX_AGE_MILLIS = 30_000L
    const val MAX_ACCURACY_METERS = 25_000f

    fun problem(fix: PhoneGpsFix?, nowMillis: Long): PhoneGpsFixProblem? {
        if (fix == null) return PhoneGpsFixProblem.NO_FIX
        if (!fix.latitude.isFinite() || !fix.longitude.isFinite() ||
            fix.latitude !in -90.0..90.0 || fix.longitude !in -180.0..180.0) {
            return PhoneGpsFixProblem.INVALID_COORDINATES
        }
        if (fix.isMock) return PhoneGpsFixProblem.MOCK_LOCATION
        // Android providers can surface the no-fix origin. Do not jump to Null Island.
        if (fix.latitude == 0.0 && fix.longitude == 0.0) return PhoneGpsFixProblem.NO_FIX_ORIGIN
        if (fix.recordedAtMillis <= 0L) return PhoneGpsFixProblem.INVALID_TIMESTAMP
        val ageMillis = nowMillis - fix.recordedAtMillis
        if (ageMillis < 0L) return PhoneGpsFixProblem.FUTURE_TIMESTAMP
        if (ageMillis > MAX_AGE_MILLIS) return PhoneGpsFixProblem.STALE
        val accuracy = fix.accuracyMeters ?: return PhoneGpsFixProblem.MISSING_ACCURACY
        if (!accuracy.isFinite() || accuracy < 0f) return PhoneGpsFixProblem.INVALID_ACCURACY
        if (accuracy > MAX_ACCURACY_METERS) return PhoneGpsFixProblem.ACCURACY_TOO_LOW
        return null
    }

    fun isUsable(fix: PhoneGpsFix?, nowMillis: Long): Boolean = problem(fix, nowMillis) == null
}
