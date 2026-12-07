package com.aztlan.antigravity.data.brain

/**
 * The turn's stated falls (EthelRedAi v42): the pure mapping from
 * (mode, what went wrong) to the exact words the pilot hears, used
 * by BrainRoute for BOTH brains so the law is stated once and
 * pinned on the bench:
 *
 *   - ELM falls are ELM falls: the deterministic-floor line (her
 *     deterministic commands still work), or the brain guard's own
 *     reason while it is latched. EGM is mentioned only as the
 *     pilot's own option in Settings — never as a substitute the
 *     route performs.
 *   - EGM falls are explicit UNAVAILABLE statements
 *     (ElmRouter.egmUnavailableStatement): the reason, the
 *     not-substituted law, and the remedy. A Gemini failure, a
 *     Gemini timeout, or a dead brain doll in EGM mode NEVER
 *     produces a local answer and NEVER swaps the mode.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object BrainTurnFalls {

    /** Why the doll could not answer, in words (either mode). */
    const val DOLL_DOWN_REASON =
        "the brain doll is down — its keeper has written the death in the book and is resurrecting it"

    /** Why the guard blocks the doll's generation in EGM words. */
    const val GUARD_LATCHED_REASON =
        "the brain guard is latched — a brain died mid-wake in the brain doll, " +
            "so the doll's brains stay off until you say 'reset brain'"

    /** The ELM doll-down fall: the deterministic floor line (v41's wording, unchanged). */
    fun elmDollDownStatement(): String =
        "ELM's brain doll is down — the keeper has written the death in the book " +
            "and is resurrecting it. My deterministic commands still work: say " +
            "'take off', 'land', 'come home', or ask me where the drone is. " +
            "Or switch to EGM in Settings → AGENT."

    /**
     * The statement that ends the DISPATCH pass, or null when the
     * pass produced output the turn should dispose normally.
     * [unavailableReason] is the EGM generator's stated reason
     * (ELM never sets one; it is ignored in ELM mode).
     */
    fun dispatchFall(
        mode: ElmMode,
        dollDown: Boolean,
        guardDisabled: Boolean,
        unavailableReason: String?
    ): String? {
        if (dollDown) {
            return if (mode == ElmMode.EGM) {
                ElmRouter.egmUnavailableStatement(DOLL_DOWN_REASON)
            } else {
                elmDollDownStatement()
            }
        }
        if (guardDisabled) {
            return if (mode == ElmMode.EGM) {
                ElmRouter.egmUnavailableStatement(GUARD_LATCHED_REASON)
            } else {
                BrainGuard.disabledReason()
            }
        }
        if (mode == ElmMode.EGM && unavailableReason != null) {
            return ElmRouter.egmUnavailableStatement(unavailableReason)
        }
        return null
    }

    /**
     * The statement that ends the TALK pass when it produced no
     * prose, or null when the ELM floor should answer instead.
     * ELM's talk falls are the turn's own floor logic (v41), so
     * this returns null for ELM in every case.
     */
    fun talkFall(
        mode: ElmMode,
        dollDown: Boolean,
        guardDisabled: Boolean,
        unavailableReason: String?
    ): String? {
        if (mode != ElmMode.EGM) return null
        if (dollDown) return ElmRouter.egmUnavailableStatement(DOLL_DOWN_REASON)
        if (guardDisabled) return ElmRouter.egmUnavailableStatement(GUARD_LATCHED_REASON)
        if (unavailableReason != null) return ElmRouter.egmUnavailableStatement(unavailableReason)
        return ElmRouter.egmUnavailableStatement("Gemini answered with an empty reply")
    }
}
