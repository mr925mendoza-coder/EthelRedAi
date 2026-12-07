package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.shadow.ShadowToolShelf

/**
 * The brain prompts (EthelRedAi v42; the purse fix v46): the two
 * prompt compositions of the master-command turn, lifted out of
 * BrainGeneration into a pure object so the parity law is
 * testable on the bench: THERE IS ONE DISPATCHER PROMPT. Whichever
 * brain the ELM/EGM button selects — the bundled Function Gemma
 * in the :brain doll, or Gemini in the same doll — the dispatch
 * pass reads the pilot's words against the SAME declaration text
 * (her flight shelf + the Shadow's shelf), and the main process
 * parses the raw output with the SAME tolerant parser
 * (FunctionCallBridge), routes it through the SAME CallRouter,
 * and disposes it through the SAME gates. Ability parity is
 * therefore a property of the wiring, not of the model.
 *
 * v46 — THE PURSE FIX (Mar's film, 2026-12-06 19:02 PST): through
 * v45 the dispatcher prompt carried BOTH shelves as native JSON
 * function declarations — ≈6,300 chars ≈ 1,600–2,100 tokens
 * against the bundled dispatcher's 1,024-token purse (KV cache,
 * input + reply). Every ELM dispatch call was over budget before
 * it began and died in the engine ("Input token ids are too
 * long"), plain commands included. The prompt now carries the
 * COMPACT one-line-per-tool form of both shelves (the
 * buildFunctionPrompt form the tree already had), plus — when
 * the main process composes one — the flight-manual CONTRACT
 * (FlightContract: role & authority, a compact telemetry
 * snapshot, the allowed vocabulary, the hard safety rules, a
 * small logbook slice). The whole composition is pinned on the
 * bench under PromptBudget's dispatch cap, and BrainGeneration
 * refuses an over-budget prompt in words rather than feeding it
 * to the engine.
 *
 * MEASURED ON THE BENCH, not assumed: the prose compact form
 * (buildFunctionPrompt, capability sentences included) still
 * measured 2,818 chars ≈ 940 estimated tokens — over the cap
 * before the contract even rides. So the dispatcher prompt
 * carries the shelves' CALL-LIST form (buildCallListPrompt):
 * one line per tool, name + argument shape, no prose. The
 * dispatcher is a button-presser; the names are its vocabulary,
 * and the gate keeps the calls honest.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object BrainPrompts {

    /** The dispatcher's prompt: the compact shelves + the pilot's words. */
    fun dispatcherPrompt(command: String): String = dispatcherPrompt(command, "")

    /**
     * The same, with the flight contract the main process
     * composed for this call (FlightContract.assemble) riding
     * between the shelves and the pilot's words. An empty
     * contract composes exactly the v46 base prompt.
     */
    fun dispatcherPrompt(command: String, contract: String): String {
        val out = StringBuilder()
        out.append(
            "You are the flight dispatcher inside Ethel Red, a drone command app. " +
                "Turn the pilot's words into function calls using ONLY the functions " +
                "declared below. Most pilot messages need one call; emit no call for " +
                "plain conversation.\n"
        )
        out.append(FlightToolShelf.buildCallListPrompt())
        out.append(ShadowToolShelf.buildCallListPrompt())
        if (contract.isNotBlank()) {
            out.append(contract.trim()).append('\n')
        }
        out.append("\nPilot: ").append(command).append("\nEthel Red:")
        return out.toString()
    }

    /**
     * The ELM talker's prompt: the dashboard's composed master
     * prompt, with her offline framing on top (v40's wording).
     * EGM's talk pass does NOT use this framing — Gemini receives
     * the dashboard's composed prompt as v39/v41 sent it (it is
     * online by definition; an offline framing would be a lie).
     */
    fun talkerPrompt(dashboardPrompt: String): String =
        "You are running fully offline on the pilot's phone. Answer from " +
            "the state given below only — never invent drone positions, " +
            "battery levels, or events.\n\n" + dashboardPrompt
}
