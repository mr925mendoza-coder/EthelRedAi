package com.aztlan.antigravity.data.wifiuav

/**
 * The WifiUav lane's step decisions (EthelRedAi v42 button fix).
 *
 * This drone (LH-X77PRO / FLOW-WIFI) has ONE key for unlock →
 * liftoff → land: each press of the toggle bit steps it to the
 * NEXT state, and it sends NO acknowledgement. The app tracks the
 * step with its own armed/flying flags, so the flags and the
 * pulses must never disagree — when they do, every button does
 * the NEXT step's job, which is exactly the rotation Mar reported
 * from v39 (LAND takes off, TAKEOFF only arms, ARM does nothing).
 *
 * v39–v41's disagreements, found by the v42 audit:
 *   - land() queued a pulse UNCONDITIONALLY — no connected check,
 *     no flying check. Any land call while grounded or merely
 *     armed (the bridge word, the watchdog, a stale UI state) sent
 *     the pulse the drone reads as its next step: a liftoff.
 *   - queueToggle() DEFERRED pulses through a fire-and-forget
 *     coroutine while arm()/takeoff()/land() flipped the flags
 *     immediately; a deferred pulse lost to a cancel or a socket
 *     close left the flags one step ahead of the drone for the
 *     rest of the session, with no resync anywhere.
 *
 * This object is the one place the step is decided, in pure code
 * the bench can pin: an action sends a pulse ONLY when the step
 * it names is the step the flags say is next. LAND while not
 * flying sends NOTHING. EMERGENCY_LAND is a landing step, never a
 * stop: this machine has no motor-kill output at all — the kill
 * lives in WifiUavPilotManager.motorKill(), reachable only
 * through Mar's explicit emergency words (the intent door).
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object WifiUavStep {

    enum class Action { ARM, TAKEOFF, LAND, EMERGENCY_LAND }

    /** The decision: whether a pulse goes on the wire, the flags after it, and the words for the pilot. */
    class Decision(
        val sendPulse: Boolean,
        val armed: Boolean,
        val flying: Boolean,
        val note: String
    )

    fun decide(armed: Boolean, flying: Boolean, action: Action): Decision = when (action) {
        Action.ARM ->
            if (!armed && !flying) Decision(
                sendPulse = true, armed = true, flying = false,
                note = "Unlock sent. Motors idle until TAKEOFF."
            ) else Decision(
                sendPulse = false, armed = armed, flying = flying,
                note = if (flying) "Already flying — ARM not sent."
                    else "Already armed — ARM not sent."
            )
        Action.TAKEOFF ->
            if (armed && !flying) Decision(
                sendPulse = true, armed = true, flying = true,
                note = "Takeoff sent."
            ) else Decision(
                sendPulse = false, armed = armed, flying = flying,
                note = if (flying) "Already flying — TAKEOFF not sent."
                    else "Not armed. Press ARM first (motors idle), then TAKEOFF."
            )
        Action.LAND ->
            if (flying) Decision(
                sendPulse = true, armed = false, flying = false,
                note = "Landing: the drone lands itself, sticks held neutral. " +
                    "EMERGENCY LAND brings her down fast — motors stop only after touchdown."
            ) else Decision(
                sendPulse = false, armed = armed, flying = flying,
                note = "Not flying — LAND not sent. On this drone the same key " +
                    "takes off, so a land pulse now would lift her."
            )
        Action.EMERGENCY_LAND ->
            if (flying) Decision(
                sendPulse = true, armed = false, flying = false,
                note = "Emergency landing: fastest safe descent, sticks neutral — " +
                    "the motors keep running until she is on the ground."
            ) else Decision(
                sendPulse = false, armed = armed, flying = flying,
                note = "Already on the ground — emergency land not sent, and no pulse " +
                    "goes out: on this drone a pulse now would lift her."
            )
    }
}
