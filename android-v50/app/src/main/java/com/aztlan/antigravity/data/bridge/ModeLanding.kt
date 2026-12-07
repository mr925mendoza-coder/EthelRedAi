package com.aztlan.antigravity.data.bridge

/**
 * Mode landing after linking (EthelRedAi v42 wiring fix).
 *
 * Mar's law (2026-12-03, the interface consolidation): after the
 * two phones link, roles land in modes that already exist —
 *
 *   the phone WITHOUT the API key → manual CONTROLLER mode
 *   the phone WITH the API key    → AI CONTROL mode
 *
 * The key phone is her seat (the brain lives there); the keyless
 * phone is the radio — the manual controller. AI MANUAL is never
 * a landing target: it is entered by its own rail button, where
 * the PHONE A / PHONE B place is set.
 *
 * In v39–v41 this landing existed NOWHERE in code: controlMode
 * changed only from the rail buttons, so after linking both
 * phones sat in whatever mode they were last left in and the
 * law's landing never happened. v42 wires it in the dashboard:
 * on the link's rising edge (either direction — this phone
 * linked out as the commander, or a commander linked to this
 * phone's ear), the mode lands ONCE. It does not re-land while
 * the link merely stays up: after landing, the pilot's own mode
 * switches are his, until the next link.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object ModeLanding {

    /** Her existing mode names (the dashboard's controlMode values). */
    const val MODE_MANUAL = "MANUAL"
    const val MODE_AI = "AI"

    /**
     * The mode this phone lands in when the chain links, or null
     * when the chain is not linked (no landing happens).
     * [hasKey] is "a Gemini key is saved on THIS phone" — the
     * same input BrainRoute's EGM reachability check reads.
     */
    fun landingMode(linked: Boolean, hasKey: Boolean): String? = when {
        !linked -> null
        hasKey -> MODE_AI
        else -> MODE_MANUAL
    }

    /** True only on the link's rising edge — land once per link, never repeatedly. */
    fun shouldLand(wasLinked: Boolean, linkedNow: Boolean): Boolean =
        linkedNow && !wasLinked

    /** What the landing must do to the fleet manual handoff (v43). */
    enum class Handoff { GRANT_MANUAL, RELEASE_MANUAL, NONE }

    /**
     * The handoff that must move WITH a landing (v43 stick-path
     * fix). The gamepad's gate (GamepadGate) reads the FleetNodes
     * manual handoff, not controlMode — so a landing that changes
     * only the mode word leaves the pad's gate wherever it was:
     * landing in MANUAL with no handoff granted leaves the
     * physical sticks (and the stick-push takeover) dead behind a
     * panel that says MANUAL, and landing in AI with a stale
     * handoff leaves the pad live under AI CONTROL. The landing
     * and the handoff are one act:
     *   MANUAL landing → grant the manual handoff (FleetNodes'
     *     own LIVE rule still disposes: a node that is not LIVE
     *     refuses, and the dashboard's drone-link effect grants
     *     on the drone link's rise while MANUAL shows);
     *   AI landing → release it (sticks zeroed by makeSafe —
     *     a release, never a landing).
     */
    fun handoffFor(landedMode: String?): Handoff = when (landedMode) {
        MODE_MANUAL -> Handoff.GRANT_MANUAL
        MODE_AI -> Handoff.RELEASE_MANUAL
        else -> Handoff.NONE
    }
}
