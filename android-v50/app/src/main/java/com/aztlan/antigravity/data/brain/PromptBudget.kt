package com.aztlan.antigravity.data.brain

/**
 * The prompt budget (EthelRedAi v46): the pre-flight check that
 * keeps an over-budget prompt from ever reaching the local
 * engine.
 *
 * THE FIELD FACT (Mar's own film, 2026-12-06 19:02 PST): the
 * bundled dispatcher's purse — its KV cache, baked in at
 * conversion — is 1,024 tokens, input and reply together. v45's
 * dispatcher prompt stuffed BOTH native JSON declaration shelves
 * into every call (≈6,300 chars ≈ 1,600–2,100 tokens), so every
 * ELM dispatch died inside the engine with "Input token ids are
 * too long" — including plain commands like "arm" and "land",
 * which carried the same paperwork. The bench pinned the shelf's
 * CONTENTS; nothing pinned the prompt's SIZE. This object is
 * that missing pin, as runtime law:
 *
 *   1. The dispatcher prompt is composed from the COMPACT
 *      one-line-per-tool shelves (BrainPrompts).
 *   2. Before any local dispatch call, the composed prompt is
 *      measured here. Over the cap → the call is REFUSED IN
 *      WORDS (a stated fall in the turn), never sent to the
 *      engine to die there.
 *
 * THE ESTIMATOR: tokens are estimated conservatively from
 * characters — ceil(chars / 3) — deliberately over-counting for
 * the JSON-ish, punctuation-dense text these prompts carry
 * (measured English prose runs ~4 chars/token; shelf text runs
 * denser). Over-counting is the safe direction: a prompt the
 * estimator calls 800 is smaller in the engine's real tokenizer.
 *
 * THE CAP: 800 estimated tokens against the bundled model's
 * 1,024 budget — the remaining room is the reply's (a dispatch
 * answer is a few short call blocks). When a future model file
 * declares a bigger purse (the ekv4096 re-conversion), the cap
 * scales from the SAME declared budget the engine is opened
 * with (LiteRtLmBrain.tokenBudgetFor), minus the same reply
 * reserve.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object PromptBudget {

    /** The reply reserve: tokens of the model's budget never offered to a prompt. */
    const val REPLY_RESERVE_TOKENS = 224

    /** The hard cap for a dispatcher prompt against the bundled 1,024-token purse. */
    const val DISPATCH_CAP_TOKENS = 800

    /** Conservative chars-per-token divisor for the estimator (see class doc). */
    const val CHARS_PER_TOKEN = 3

    /** Estimated tokens in [text] — always rounds UP (the safe direction). */
    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
    }

    /** The prompt cap for a model whose declared budget is [modelBudgetTokens]. */
    fun capFor(modelBudgetTokens: Int): Int =
        (modelBudgetTokens - REPLY_RESERVE_TOKENS).coerceAtLeast(1)

    /**
     * The budget a model file DECLARES in its name: the KV-cache
     * length baked in at conversion rides as "ekvNNNN" (the
     * bundled dispatcher is ekv1024; the ARM bench's future
     * re-conversion will be ekv4096). No marker → the field-proven
     * default, 1024. LiteRtLmBrain.tokenBudgetFor delegates here
     * so the rule has one home — and so the bench can pin it
     * (LiteRtLmBrain's class is JDK 21 bytecode and cannot load
     * on the bench's JDK 17 test JVM).
     */
    fun budgetDeclaredBy(fileName: String?): Int {
        if (fileName.isNullOrEmpty()) return 1024
        val match = Regex("ekv(\\d+)").find(fileName) ?: return 1024
        val budget = match.groupValues[1].toIntOrNull() ?: return 1024
        return if (budget > 0) budget else 1024
    }

    /** The verdict of a pre-flight check. */
    sealed class Verdict {
        /** The prompt fits: [estimatedTokens] against [capTokens]. */
        data class Fits(val estimatedTokens: Int, val capTokens: Int) : Verdict()

        /** The prompt is over: [estimatedTokens] against [capTokens]. It must NOT be sent. */
        data class Over(val estimatedTokens: Int, val capTokens: Int) : Verdict()
    }

    /** Measures [prompt] against [capTokens] (the dispatch cap by default). */
    fun check(prompt: String, capTokens: Int = DISPATCH_CAP_TOKENS): Verdict {
        val estimated = estimateTokens(prompt)
        return if (estimated <= capTokens) Verdict.Fits(estimated, capTokens)
        else Verdict.Over(estimated, capTokens)
    }

    /**
     * The stated refusal for an over-budget dispatch prompt —
     * the words the turn delivers instead of an engine death.
     */
    fun overBudgetStatement(verdict: Verdict.Over): String =
        "ELM's dispatcher prompt is too big for the local brain's purse: " +
            "about ${verdict.estimatedTokens} tokens of paperwork against a " +
            "${verdict.capTokens}-token dispatch cap. I refused the call here " +
            "instead of letting the engine die on it. My deterministic commands " +
            "still work — or switch to EGM in Settings → AGENT."
}
