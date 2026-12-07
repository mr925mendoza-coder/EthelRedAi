package com.aztlan.antigravity.command.core;

/** RED EYE Locate states (spec section 15). A stale location is never shown as live. */
public enum LocateStatus {
    LIVE,
    STALE,
    OFFLINE,
    UNKNOWN,
    LOCATION_UNAVAILABLE
}
