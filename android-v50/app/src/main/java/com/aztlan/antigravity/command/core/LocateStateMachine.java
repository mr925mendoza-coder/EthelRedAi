package com.aztlan.antigravity.command.core;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Formal RED EYE Locate state machine (V1.2 — this class was listed in the
 * AI Studio Phase 1 manifest without code; this is the real implementation).
 *
 * States are the LocateStatus values. The machine computes the correct
 * status from evidence (has-fix / connected / fix age vs stale threshold),
 * validates the transition, records it, and NEVER presents a stale or
 * offline unit's location as LIVE.
 *
 * Allowed transitions:
 *   UNKNOWN               -> any (first determination)
 *   LIVE                  -> LIVE, STALE, OFFLINE, LOCATION_UNAVAILABLE
 *   STALE                 -> STALE, LIVE, OFFLINE, LOCATION_UNAVAILABLE
 *   OFFLINE               -> OFFLINE, LIVE, STALE, LOCATION_UNAVAILABLE
 *   LOCATION_UNAVAILABLE  -> LOCATION_UNAVAILABLE, LIVE, STALE, OFFLINE
 */
public final class LocateStateMachine {

    private static final Map<LocateStatus, Set<LocateStatus>> ALLOWED = new EnumMap<>(LocateStatus.class);
    static {
        ALLOWED.put(LocateStatus.UNKNOWN, EnumSet.allOf(LocateStatus.class));
        ALLOWED.put(LocateStatus.LIVE, EnumSet.of(
                LocateStatus.LIVE, LocateStatus.STALE, LocateStatus.OFFLINE, LocateStatus.LOCATION_UNAVAILABLE));
        ALLOWED.put(LocateStatus.STALE, EnumSet.of(
                LocateStatus.STALE, LocateStatus.LIVE, LocateStatus.OFFLINE, LocateStatus.LOCATION_UNAVAILABLE));
        ALLOWED.put(LocateStatus.OFFLINE, EnumSet.of(
                LocateStatus.OFFLINE, LocateStatus.LIVE, LocateStatus.STALE, LocateStatus.LOCATION_UNAVAILABLE));
        ALLOWED.put(LocateStatus.LOCATION_UNAVAILABLE, EnumSet.of(
                LocateStatus.LOCATION_UNAVAILABLE, LocateStatus.LIVE, LocateStatus.STALE, LocateStatus.OFFLINE));
    }

    private LocateStatus current = LocateStatus.UNKNOWN;
    private int transitionCount = 0;

    public LocateStatus current() { return current; }
    public int transitionCount() { return transitionCount; }

    public static boolean isTransitionAllowed(LocateStatus from, LocateStatus to) {
        return ALLOWED.getOrDefault(from, EnumSet.noneOf(LocateStatus.class)).contains(to);
    }

    /** Pure evaluation of the correct status from evidence. */
    public static LocateStatus evaluate(boolean hasLocation, boolean connected,
                                        long fixAgeMillis, long staleThresholdMillis) {
        if (!hasLocation) return LocateStatus.LOCATION_UNAVAILABLE;
        if (!connected) return LocateStatus.OFFLINE;
        if (fixAgeMillis > staleThresholdMillis) return LocateStatus.STALE;
        return LocateStatus.LIVE;
    }

    /**
     * Evaluate evidence and transition. Returns the resulting status.
     * An invalid transition indicates a bug in the caller; it is rejected
     * (current state kept) rather than silently accepted.
     */
    public LocateStatus update(boolean hasLocation, boolean connected,
                               long fixAgeMillis, long staleThresholdMillis) {
        LocateStatus target = evaluate(hasLocation, connected, fixAgeMillis, staleThresholdMillis);
        if (target == current) return current;
        if (!isTransitionAllowed(current, target)) {
            return current;
        }
        current = target;
        transitionCount++;
        return current;
    }
}
