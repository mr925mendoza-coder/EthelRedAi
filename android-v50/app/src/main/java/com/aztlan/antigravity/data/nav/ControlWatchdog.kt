package com.aztlan.antigravity.data.nav

/**
 * Fleet 0.1.30 (watchdog pass) — the dead man's switch, as pure decisions.
 *
 * Why this exists (Mar's flight, 2026-12-02): Follow Me flying, everything
 * switched on at once, the phone's computer overloaded — the app stayed
 * alive, the battery stayed alive, and the bird fell out of the sky. On
 * the streaming toy lanes (LH-X / KY), the drone stays up because a
 * 20–25 Hz packet stream tells it to. Stall the stream and there is
 * nothing left to hold her.
 *
 * The watchdog is a plain thread inside each streaming lane manager —
 * deliberately NOT a coroutine, so a stalled dispatcher cannot stall the
 * watcher too. It watches the timestamp of the last control packet the
 * normal loop actually sent, and decides:
 *
 *   gap > [HOVER_AFTER_MS]  -> HOVER: the watchdog sends neutral packets
 *                              itself. She hovers instead of falling.
 *   gap > [LAND_AFTER_MS]   -> LAND: the watchdog calls the lane's own
 *                              land path and keeps the stream alive
 *                              until she is down.
 *   loop recovers           -> NONE: stand down, and say so in the state
 *                              (watchdogEvents) so the pilot hears it.
 *
 * The Tello lane needs no watchdog: a Tello hovers on its own when
 * commands stop and auto-lands shortly after. This class is the decision
 * brain only — the lanes own the sockets. Pure Kotlin, unit-testable.
 */
class ControlWatchdog {

    enum class Action { NONE, HOVER, LAND }

    fun decide(flying: Boolean, gapMs: Long): Action = when {
        !flying -> Action.NONE
        gapMs > LAND_AFTER_MS -> Action.LAND
        gapMs > HOVER_AFTER_MS -> Action.HOVER
        else -> Action.NONE
    }

    companion object {
        /** A healthy 25 Hz loop sends every 40 ms; 600 ms of silence is a stall, not a hiccup. */
        const val HOVER_AFTER_MS = 600L
        /** Four seconds of stall is not a stall any more — bring her down while there is still a stream to land on. */
        const val LAND_AFTER_MS = 4_000L
        /** Agent-written sticks (FollowMe / TwinPilot) expire this long after the last refresh. */
        const val AGENT_STICK_TTL_MS = 800L
    }
}
