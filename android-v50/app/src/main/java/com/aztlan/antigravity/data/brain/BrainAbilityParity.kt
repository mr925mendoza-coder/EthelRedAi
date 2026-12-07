package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.shadow.ShadowToolShelf

/**
 * Ability parity between the two brains (EthelRedAi v42).
 *
 * v41's audit, stated plainly: ELM's turn offered the full shelf —
 * the dispatch pass read the pilot's words against BOTH shelves
 * (FlightToolShelf's 17 + ShadowToolShelf's 7) and the main
 * process disposed every call through CallRouter and the gates.
 * EGM's turn offered NO shelf at all: it was a prose-only call from
 * the main process, so in EGM mode Gemini could talk about the
 * drone but could not propose a single tool — no flight tools, no
 * Shadow tools, no dictionary lookups through shadow_define_word.
 *
 * v42 closes that by construction: there is ONE turn shape
 * (BrainRoute.runTurn) and ONE dispatcher prompt (BrainPrompts).
 * The mode selects only WHICH GENERATOR fills the two passes
 * inside the :brain doll and WHICH PHASE NAMES ride the boundary:
 *
 *   ELM → PHASE_DISPATCH / PHASE_TALK     (the bundled brains)
 *   EGM → PHASE_EGM_DISPATCH / PHASE_EGM_TALK (Gemini, in the doll)
 *
 * This object is the pure, testable statement of that parity: the
 * offered tool set is a function of the shelves, never of the
 * mode. If a future build offers a shelf to one brain and not the
 * other, the bench parity test fails here first.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object BrainAbilityParity {

    /** Her flight shelf's tool ids (17 in v42). */
    fun flightToolIds(): Set<String> =
        FlightToolShelf.tools().map { it.id }.toSet()

    /** The Shadow's tool ids (7 in v42). */
    fun shadowToolIds(): Set<String> =
        ShadowToolShelf.tools().map { it.id }.toSet()

    /**
     * The tool ids offered to the selected brain's dispatch pass.
     * THE PARITY LAW: identical for ELM and EGM — both shelves,
     * always. The mode changes the generator, never the abilities.
     */
    fun offeredToolIds(mode: ElmMode): Set<String> =
        flightToolIds() + shadowToolIds()

    /** The boundary phase for the mode's dispatch pass. */
    fun dispatchPhase(mode: ElmMode): String =
        if (mode == ElmMode.EGM) BrainGeneration.PHASE_EGM_DISPATCH
        else BrainGeneration.PHASE_DISPATCH

    /** The boundary phase for the mode's talk pass. */
    fun talkPhase(mode: ElmMode): String =
        if (mode == ElmMode.EGM) BrainGeneration.PHASE_EGM_TALK
        else BrainGeneration.PHASE_TALK
}
