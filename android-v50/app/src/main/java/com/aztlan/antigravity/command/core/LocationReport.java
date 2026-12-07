package com.aztlan.antigravity.command.core;

/** A single location report (spec sections 15-17). Never fabricate values. */
public final class LocationReport {
    public final double latitude;
    public final double longitude;
    public final long timestampMillis;
    /** e.g. "SIMULATED", "GPS", "NETWORK", "EXTERNAL_TRACKER" */
    public final String source;
    public final float accuracyMeters;

    public LocationReport(double latitude, double longitude, long timestampMillis,
                          String source, float accuracyMeters) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.timestampMillis = timestampMillis;
        this.source = source;
        this.accuracyMeters = accuracyMeters;
    }

    public long ageMillis(long nowMillis) {
        return Math.max(0, nowMillis - timestampMillis);
    }
}
