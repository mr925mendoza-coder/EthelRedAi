package com.aztlan.antigravity.data.brain

/**
 * The "brain status" report (EthelRedAi v40) — ported from Tepeu
 * 3D v12.13's BrainStatusReport.composeTwoBrains, with Ethel's own
 * names (Mar's ruling, 2026-12-06 10:47 PST): ELM is the
 * EthelRedAi Local Model, EGM the EthelRedAi Gemini Model.
 *
 * One honest read of her brain state. Pure composition — the
 * caller gathers the inputs (mode from the Settings → AGENT
 * toggle, model discovery, EGM reachability, the guard marker, the
 * crash black box's headline) and this object renders the words,
 * so the wording is JVM-unit-testable.
 *
 * What it states, always:
 *   - the mode the ELM/EGM toggle currently selects;
 *   - BOTH bundled models: file name + size when found (and their
 *     source — bundled inside the app vs dropped into her brain
 *     folder), "not copied in yet" when a bundled model's first-run
 *     extraction has not completed;
 *   - the last load error for each file, when a load was attempted
 *     and failed — verbatim, never dressed up;
 *   - the crash containment state: the dead-man switch's status
 *     line and the last recorded Java crash (her CrashCatcher black
 *     box), when either exists;
 *   - which brain would answer now;
 *   - for EGM: the model name (gemini-3.5-flash-lite) and its
 *     reachability inputs — key saved? network up? — booleans
 *     only. A key VALUE is never an input to this object and can
 *     never appear in the report.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object BrainStatusReport {

    /**
     * @param mode               the toggle's current selection
     * @param dispatcher         the discovered .litertlm model, or null
     * @param talker             the discovered .task model, or null
     * @param dispatcherLoadError recorded load error for the dispatcher file
     * @param talkerLoadError    recorded load error for the talker file
     * @param dispatcherConfig   the dispatcher's engine config line
     * @param bundledShipWithApp true when the app carries both bundled
     *                           models: a missing role then means its
     *                           extraction has not completed
     * @param wouldAnswerLabel   label of the brain that would answer now
     * @param geminiModelName    the EGM model name, e.g. "gemini-3.5-flash-lite"
     * @param keySet             a Gemini key is saved
     * @param online             the device has a network connection
     * @param egmReason          why Gemini is unreachable, or null when reachable
     * @param guardLine          the dead-man switch's status line, or null
     * @param lastCrashLine      the newest CrashCatcher entry's headline, or null
     */
    fun compose(
        mode: ElmMode,
        dispatcher: BrainModelDiscovery.Found?,
        talker: BrainModelDiscovery.Found?,
        dispatcherLoadError: String?,
        talkerLoadError: String?,
        dispatcherConfig: String?,
        bundledShipWithApp: Boolean,
        wouldAnswerLabel: String?,
        geminiModelName: String,
        keySet: Boolean,
        online: Boolean,
        egmReason: String?,
        guardLine: String?,
        lastCrashLine: String?,
        mlmNodeLine: String? = null
    ): String {
        val out = StringBuilder()
        out.append("Brain status:\n")
        out.append("- Mode: ").append(
            when (mode) {
                ElmMode.EGM -> "EGM"
                ElmMode.MLM -> "MLM"
                else -> "ELM"
            }
        )
            .append(
                when (mode) {
                    ElmMode.EGM ->
                        " — the EGM button is selected, so Gemini answers.\n"
                    ElmMode.MLM ->
                        " — the MLM button is selected, so Merlin answers " +
                            "through the Merlin Node.\n"
                    else -> " — the ELM button is selected, so my local brains answer.\n"
                }
            )
        if (mode == ElmMode.MLM && !mlmNodeLine.isNullOrBlank()) {
            out.append("- Merlin Node: ").append(mlmNodeLine.trim()).append('\n')
        }
        out.append(
            "- Two brains live in ELM: the dispatcher turns words into " +
                "flight tool calls; the talker answers open questions. Each job runs " +
                "the brain it needs.\n"
        )
        appendModelLine(
            out, "Dispatcher (Function Gemma)", dispatcher,
            "LiteRT-LM", dispatcherLoadError, bundledShipWithApp,
            "dispatch jobs are refused in words, and the talker brain still answers questions"
        )
        if (dispatcher != null && !dispatcherConfig.isNullOrBlank()) {
            out.append("  Dispatcher config: ").append(dispatcherConfig).append(".\n")
        }
        appendModelLine(
            out, "Talker (Gemma 3 270M IT)", talker,
            "MediaPipe", talkerLoadError, bundledShipWithApp,
            "open questions fall to my deterministic local answers, and the fall is stated"
        )
        if (!guardLine.isNullOrBlank()) {
            out.append("- Brain guard (dead-man switch): ")
                .append(guardLine.trim()).append('\n')
        }
        if (!lastCrashLine.isNullOrBlank()) {
            out.append("- Last recorded crash: ")
                .append(lastCrashLine.trim()).append('\n')
        }
        out.append("- Would answer now: ")
            .append(wouldAnswerLabel ?: ElmRouter.LABEL_FLOOR)
            .append(".\n")
        out.append("- EGM: Gemini ").append(geminiModelName)
            .append(" — key saved: ").append(if (keySet) "yes" else "no")
            .append("; network: ").append(if (online) "online" else "offline")
            .append(
                if (egmReason == null) ". Reachable when EGM is selected."
                else ". Not reachable right now: $egmReason."
            )
            .append('\n')
        out.append(
            "The buttons rule: ELM never uses Gemini, and EGM never " +
                "silently swaps in a local brain."
        )
        return out.toString()
    }

    /** One model line of the report. */
    private fun appendModelLine(
        out: StringBuilder, roleLabel: String,
        found: BrainModelDiscovery.Found?,
        engine: String, loadError: String?,
        bundledShipWithApp: Boolean,
        fallNote: String
    ) {
        out.append("- ").append(roleLabel).append(": ")
        if (found == null) {
            if (bundledShipWithApp) {
                out.append(
                    "my bundled model for this brain has not been copied " +
                        "into my brain folder yet — that happens on launch, " +
                        "needs no key and no connection, and is retried on the " +
                        "next launch if it was interrupted; until then, "
                ).append(fallNote).append(".\n")
            } else {
                out.append("no model file found; ").append(fallNote).append(".\n")
            }
            return
        }
        out.append(found.describe())
            .append(
                if (found.bundled)
                    ", bundled inside the app — extracted into my brain " +
                        "folder on first run. Fully offline; no key, " +
                        "no connection."
                else ", found in my brain folder."
            )
            .append(" Runs on the ").append(engine).append(" engine.\n")
        if (!loadError.isNullOrBlank()) {
            out.append("  Last load attempt for this file failed: ")
                .append(loadError.trim()).append('\n')
        }
    }
}
