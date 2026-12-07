package com.aztlan.antigravity.data.brain

/**
 * EthelRedAi v40 — the two-brain plug and the ELM / EGM mode law.
 *
 * Ported from Tepeu 3D v12.5–v12.13 (BrainProvider / BrainRouter),
 * where the same stack is field-proven on Mar's phone (2026-12-06:
 * the Manus-built v12.13 generated cube / sphere / pyramid /
 * airplane fully offline). The names are Ethel's own (Mar's ruling,
 * 2026-12-06 10:47 PST):
 *
 *   ELM = EthelRedAi Local Model — the two bundled on-device brains
 *         (the MobileActions-270M Function Gemma dispatcher on
 *         LiteRT-LM, and the Gemma 3 270M IT talker on MediaPipe).
 *   EGM = EthelRedAi Gemini Model — Gemini 3.5 Flash Lite, reached
 *         by API key through the existing BrainPlug door.
 *
 * MAR'S LAW (Tepeu's buttons rule, verbatim in effect): the button
 * Mar presses IS the brain, and the router NEVER overrides it.
 *
 *   - ELM mode: the on-device talker, then the deterministic local
 *     floor (always available; it produces no free prose, so callers
 *     deliver their deterministic text). Gemini is NEVER in this
 *     list — not even with a key saved and the network up.
 *   - EGM mode: Gemini ONLY. When Gemini is not reachable (no key,
 *     no network, or the request fails), the result is an explicit
 *     UNAVAILABLE outcome — never a silent local substitute.
 *
 * [ElmRouter.providerIdsForMode] is the pure, testable decision:
 * given the mode and the availability inputs it returns the ordered
 * provider ids for that mode (empty in EGM mode means the mode is
 * unavailable). The glue builds the actual brain objects in exactly
 * that order.
 *
 * Pure Kotlin (no Android imports): JVM-unit-testable with fakes.
 */

/**
 * Which brain the Settings → AGENT toggle selects.
 *
 * v46 adds the third seat (Mar's order, 2026-12-06 20:15 PST):
 * MLM = Merlin's seat. ELM and EGM are generators inside the
 * :brain doll; MLM is not a generator at all — selecting it puts
 * MERLIN in the agent seat through the Merlin Node (data.node):
 * commands arriving through the node are treated as the selected
 * agent's output and routed through the SAME gate discipline as
 * an ELM/EGM turn. MLM never falls back to ELM or EGM: with the
 * node off or unreachable, MLM states its unavailability in
 * words, exactly as an unreachable EGM does.
 */
enum class ElmMode { ELM, EGM, MLM }

/** One brain she can think with. */
interface ElmBrain {
    /** Stable id recorded in status reports, e.g. "on-device-talker". */
    fun id(): String

    /** Human label for status reports. */
    fun label(): String

    /** Cheap availability check — must not block or do IO beyond a file stat. */
    fun isAvailable(): Boolean

    /**
     * Generates an answer for the prompt, or "" when this brain has
     * no prose to offer (the deterministic floor). Blocking: call on
     * a background thread only.
     */
    fun generate(prompt: String): String
}

object ElmRouter {

    /** Provider ids, matching the ElmBrain implementations. */
    const val PROVIDER_DISPATCHER = "on-device-dispatcher"
    const val PROVIDER_TALKER = "on-device-talker"
    const val PROVIDER_DETERMINISTIC = DeterministicBrain.ID
    const val PROVIDER_GEMINI = "gemini-egm"

    const val LABEL_LOCAL = "ELM (local brains)"
    const val LABEL_GEMINI = "EGM (Gemini 3.5 Flash Lite)"
    const val LABEL_MERLIN = "MLM (Merlin, via the Merlin Node)"
    const val LABEL_FLOOR = "Ethel local (deterministic)"

    /**
     * The explicit unavailable statement for MLM — what she says
     * when Merlin's seat is selected but the node cannot carry
     * him (off, unconfigured, or unreachable). ELM/EGM are never
     * substituted, and the remedy is named.
     */
    fun mlmUnavailableStatement(reason: String): String =
        "MLM is unavailable: $reason. Merlin's seat is not filled by ELM or EGM — " +
            "no local brain is substituted. Enable the Merlin Node in Settings → LINK, " +
            "or switch to ELM or EGM in Settings → AGENT."

    /** The label an unavailable-mode result carries: "none — EGM unavailable (<reason>)". */
    fun unavailableLabel(reason: String): String = "none — EGM unavailable ($reason)"

    /**
     * The explicit unavailable statement for EGM mode — what she
     * says when the EGM button is pressed but Gemini cannot be
     * reached. A local brain is never substituted, and the remedy
     * is named.
     */
    fun egmUnavailableStatement(reason: String): String =
        "EGM is unavailable: $reason. ELM is not substituted — " +
            "switch the brain to ELM in SETTINGS → AGENT if you want my local brains to answer."

    data class Result(
        /** Provider id of the brain that answered / was selected. */
        val brainId: String,
        /** Human label of that brain, for status reports. */
        val brainLabel: String,
        /** The generated text, or null when no brain produced prose. */
        val text: String?,
        /** True when the selected mode itself is unavailable (EGM pressed, Gemini unreachable). */
        val modeUnavailable: Boolean = false,
        /** Why the mode is unavailable, when [modeUnavailable]. */
        val unavailableReason: String? = null,
        /**
         * The first error a brain threw while trying to answer, when
         * no brain produced prose — e.g. the on-device model file's
         * load error. Callers surface it instead of letting the
         * failure vanish; null when nothing threw.
         */
        val errorNote: String? = null
    ) {
        fun hasText(): Boolean = !text.isNullOrBlank()
        fun isModeUnavailable(): Boolean = modeUnavailable

        companion object {
            /** The explicit unavailable outcome for a mode: no brain ran. */
            fun unavailable(reason: String?): Result {
                val safe = reason?.trim()?.takeIf { it.isNotEmpty() } ?: "Gemini did not answer"
                return Result("none", unavailableLabel(safe), null, true, safe)
            }
        }
    }

    /**
     * THE mode decision (Mar's button ruling), as pure logic: which
     * provider ids may answer, in order, for the pressed button.
     *
     * @param mode        the Settings → AGENT toggle's selection
     * @param hasTalker   an on-device talker model file is present
     * @param geminiKeySet a Gemini key is saved (settings or build config)
     * @param online      the device currently has a network
     * @return ordered provider ids; EMPTY in EGM mode means Gemini
     *         is not reachable and the mode is unavailable — the
     *         caller must surface the unavailable statement, never
     *         substitute a local brain.
     */
    /** The three seats of the Settings → AGENT selector, in display order (v46: MLM joins ELM/EGM). */
    val AGENT_SEATS: List<ElmMode> = listOf(ElmMode.ELM, ElmMode.EGM, ElmMode.MLM)

    /** Parses a stored mode name; anything unknown is ELM, the default seat. */
    fun parseMode(raw: String?): ElmMode = when (raw) {
        ElmMode.EGM.name -> ElmMode.EGM
        ElmMode.MLM.name -> ElmMode.MLM
        else -> ElmMode.ELM
    }

    /** The full name a seat answers to (Mar's naming; MLM is Merlin's). */
    fun seatName(mode: ElmMode): String = when (mode) {
        ElmMode.ELM -> "ELM — EthelRedAi Local Model"
        ElmMode.EGM -> "EGM — EthelRedAi Gemini Model"
        ElmMode.MLM -> "MLM — Merlin, through the Merlin Node"
    }

    fun providerIdsForMode(
        mode: ElmMode,
        hasTalker: Boolean,
        geminiKeySet: Boolean,
        online: Boolean
    ): List<String> {
        if (mode == ElmMode.MLM) {
            // MLM has NO doll generator: Merlin answers through
            // the node, not through a provider in this list. An
            // empty list here means exactly what it means for an
            // unreachable EGM — the seat cannot be filled by a
            // local substitute.
            return emptyList()
        }
        if (mode == ElmMode.EGM) {
            return if (geminiUnavailableReason(geminiKeySet, online) == null)
                listOf(PROVIDER_GEMINI)
            else emptyList()
        }
        // ELM mode: the local brains only. Gemini is never added,
        // whatever key/network state exists.
        val ids = mutableListOf<String>()
        if (hasTalker) ids.add(PROVIDER_TALKER)
        ids.add(PROVIDER_DETERMINISTIC)
        return ids
    }

    /**
     * Why Gemini cannot be reached right now, or null when it can.
     * The first failing requirement is named, in the order Mar can
     * act on them: key, network.
     */
    fun geminiUnavailableReason(geminiKeySet: Boolean, online: Boolean): String? = when {
        !geminiKeySet -> "no Gemini key saved"
        !online -> "no network connection"
        else -> null
    }

    /**
     * Mode-ruled generation. In ELM mode this is exactly [generate].
     * In EGM mode only the supplied (Gemini-only) list may answer;
     * when none of it produces prose the result is the explicit
     * UNAVAILABLE outcome for the mode — a local brain is never
     * substituted, even if one was handed in by mistake.
     */
    fun generateForMode(
        providers: List<ElmBrain>?,
        prompt: String,
        mode: ElmMode,
        unavailableReason: String?
    ): Result {
        if (mode == ElmMode.ELM) return generate(providers, prompt)
        if (mode == ElmMode.MLM) {
            // Defensive: production never routes a pilot turn to a
            // generator in MLM mode (BrainRoute intercepts the
            // seat first). If one ever arrives, it is an explicit
            // unavailable — never a local answer wearing MLM's name.
            return Result.unavailable(
                "MLM is Merlin's seat — it answers through the Merlin Node, not a local generator"
            )
        }
        if (providers != null) {
            for (provider in providers) {
                if (provider.id() != PROVIDER_GEMINI) continue
                try {
                    if (!provider.isAvailable()) continue
                } catch (ignored: Exception) {
                    continue
                }
                try {
                    val text = provider.generate(prompt)
                    if (!text.isNullOrBlank()) {
                        return Result(provider.id(), provider.label(), text.trim())
                    }
                } catch (ignored: Exception) {
                    // Gemini failed mid-request: the mode is
                    // unavailable for this answer, stated plainly.
                }
            }
        }
        return Result.unavailable(unavailableReason)
    }

    /** The first available provider in priority order, or null. */
    fun select(providers: List<ElmBrain>?): ElmBrain? {
        if (providers == null) return null
        for (provider in providers) {
            try {
                if (provider.isAvailable()) return provider
            } catch (ignored: Exception) {
                // A provider that cannot even answer isAvailable() is
                // treated as unavailable, never as a crash.
            }
        }
        return null
    }

    /**
     * Runs the prompt through the best brain that produces prose.
     * Blocking: call on a background thread only.
     *
     * When no brain produces prose, the Result names the best
     * available brain that did NOT throw while trying — a model
     * whose file failed to load is not credited with the
     * deterministic floor's answer — and carries the first thrown
     * error as [Result.errorNote] so the caller can state it.
     */
    fun generate(providers: List<ElmBrain>?, prompt: String): Result {
        val selected = select(providers)
        var lastTriedClean: ElmBrain? = null
        var firstError: String? = null
        if (providers != null) {
            for (provider in providers) {
                try {
                    if (!provider.isAvailable()) continue
                } catch (ignored: Exception) {
                    continue
                }
                try {
                    val text = provider.generate(prompt)
                    lastTriedClean = provider
                    if (!text.isNullOrBlank()) {
                        return Result(provider.id(), provider.label(), text.trim())
                    }
                } catch (error: Exception) {
                    // Fall through to the next brain — a failed brain
                    // must never fail the job. The error is kept for
                    // the report instead of vanishing.
                    if (firstError == null) firstError = error.message ?: error.toString()
                }
            }
        }
        val named = lastTriedClean ?: selected
        return Result(
            named?.id() ?: DeterministicBrain.ID,
            named?.label() ?: LABEL_FLOOR,
            null, false, null, firstError
        )
    }
}

/**
 * The deterministic floor brain: Ethel's existing local flows,
 * wrapped as an ElmBrain. Always available, needs no key, no model
 * file and no network — this is what guarantees she can always
 * work. For open prose questions it has nothing generated to say,
 * so [generate] returns "" and the caller delivers its
 * deterministic reply instead. It never pretends to be a language
 * model.
 */
object DeterministicBrain : ElmBrain {
    const val ID = "deterministic-local"
    override fun id(): String = ID
    override fun label(): String = ElmRouter.LABEL_FLOOR
    override fun isAvailable(): Boolean = true
    override fun generate(prompt: String): String = ""
}
