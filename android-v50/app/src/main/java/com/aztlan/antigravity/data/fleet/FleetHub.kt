package com.aztlan.antigravity.data.fleet

/** Lets Activity-level input (physical gamepad) see the same FleetNodes the tabs use. Set by the dashboard, cleared when it leaves. */
object FleetHub {
    @Volatile var nodes: FleetNodes? = null
    fun manualSlot(): Int? = nodes?.manualSlot
}

/**
 * Fleet 0.1.11: a physical gamepad may only fly the phone's radio node while that node is in MANUAL.
 * Under AI control, or with no node selected, sticks and flight buttons are ignored.
 * The emergency key is always allowed: stopping must never depend on the handoff state.
 */
object GamepadGate {
    const val PHONE_SLOT = 0
    fun sticksAllowed(manualSlot: Int?): Boolean = manualSlot == PHONE_SLOT
    fun keyAllowed(isEmergencyKey: Boolean, manualSlot: Int?): Boolean = isEmergencyKey || manualSlot == PHONE_SLOT
}
