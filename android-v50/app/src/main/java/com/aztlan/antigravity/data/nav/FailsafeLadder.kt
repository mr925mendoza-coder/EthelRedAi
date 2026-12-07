package com.aztlan.antigravity.data.nav

/**
 * Fleet 0.1.31 — the ladder, Mar's doctrine as code (2026-12-02):
 *
 * "Technically there's no reason for the drone to fall out of the sky if
 * the app crashes or the AI loses connection — we already have manual
 * control built into it."
 *
 * He is right, and this is the shape of it. She is flown by FLOORS, and
 * each floor only catches what the floor above it drops:
 *
 *   AGENT    — the AI's hands: FollowMe, TwinPilot. Smartest, frailest.
 *   MANUAL   — the pilot's own thumbs, built in UNDER the agent. A grab
 *              always wins: while the pilot's sticks are fresh, agent
 *              writes are refused at the lane door.
 *   WATCHDOG — the dumb thread at the bottom (0.1.30). It cannot think;
 *              it can only keep the stream alive. During a stall it
 *              forwards the pilot's fresh held sticks if he is holding
 *              them, and neutral otherwise — never a stale command.
 *   LANDING  — somebody (pilot, agent gate, or watchdog) has ordered
 *              her down and the stream is walking her to the ground.
 *   STREAM   — nobody is steering this second, but the lane stream is
 *              alive and holding the last honest state (neutral by the
 *              stick deadlines).
 *   GROUND   — she is down. The ladder's feet.
 *
 * The lower the floor, the dumber and harder to kill. The AI is a
 * passenger, never the pilot of last resort.
 *
 * The one floor no code in this app can provide: if the whole process
 * DIES, nothing on the phone can send, and the drone's own link-loss
 * behaviour is the last floor. That one is named by a bench test (hover,
 * kill the app, watch), not by software.
 *
 * Pure decisions, unit-testable (FailsafeLadderTest). The lanes own the
 * signals; this object owns the verdict and its name, published in each
 * lane's state as `failsafeFloor` so the pilot can SEE who is flying.
 */
object FailsafeLadder {

    enum class Floor { GROUND, STREAM, AGENT, MANUAL, WATCHDOG, LANDING }

    /** The pilot's sticks count as a live grab for this long after the last refresh. */
    const val MANUAL_FRESH_MS = 600L
    /** Agent sticks count as a live agent for this long after the last refresh. */
    const val AGENT_FRESH_MS = 1_000L

    fun floor(
        flying: Boolean,
        landing: Boolean,
        watchdogHolding: Boolean,
        manualAgeMs: Long,
        agentAgeMs: Long
    ): Floor = when {
        landing -> Floor.LANDING
        !flying -> Floor.GROUND
        watchdogHolding -> Floor.WATCHDOG
        manualAgeMs <= MANUAL_FRESH_MS -> Floor.MANUAL
        agentAgeMs <= AGENT_FRESH_MS -> Floor.AGENT
        else -> Floor.STREAM
    }

    /** The pilot is holding the sticks right now — agent writes must yield. */
    fun pilotHasSticks(manualAgeMs: Long): Boolean = manualAgeMs <= MANUAL_FRESH_MS
}
