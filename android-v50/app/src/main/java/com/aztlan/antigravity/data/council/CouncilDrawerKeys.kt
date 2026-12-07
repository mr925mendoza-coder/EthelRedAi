package com.aztlan.antigravity.data.council

/**
 * The COUNCIL compartment of the drawer (EthelRedAi v47; Mar's
 * drawer law, 2026-12-06: "one drawer with compartments — each
 * card gets its own compartment, and each compartment leads
 * back to its own thing"). The council card holds the five
 * ears' mute flags — nothing else:
 *
 *   card.council.* → the council (the five teacher channels)
 *
 * One key per ear: <channel>_enabled. Ears are OPEN by default
 * (an absent key reads open); Mar mutes an ear in Settings →
 * COUNCIL, and the flag is read by AiPreferenceRepository —
 * the main process, the drawer's one owner — into the
 * CouncilState snapshot that crosses to the dolls and the node.
 *
 * WHY THIS LIVES BESIDE DrawerKeys, NOT INSIDE IT: DrawerKeys'
 * four-compartment lists are pinned by the v46 bench exactly as
 * shipped (DrawerKeysTest asserts the four card compartments).
 * The council compartment is declared here, under the same
 * discipline — its own prefix, distinct from all four card
 * prefixes, pinned by CouncilDrawerKeysTest — rather than by
 * editing a pinned v46 assertion. The repository remains the
 * only reader/writer of the whole drawer.
 */
object CouncilDrawerKeys {

    const val COMPARTMENT_COUNCIL = "card.council."

    const val MERLIN_ENABLED = COMPARTMENT_COUNCIL + "merlin_enabled"
    const val GEMINI_ENABLED = COMPARTMENT_COUNCIL + "gemini_enabled"
    const val MIRIL_ENABLED = COMPARTMENT_COUNCIL + "miril_enabled"
    const val RESIDENT_ENABLED = COMPARTMENT_COUNCIL + "resident_enabled"
    const val SELF_ENABLED = COMPARTMENT_COUNCIL + "self_enabled"

    /** The drawer's key for one channel's ear; "" for an unknown channel. */
    fun keyFor(channel: String): String = when (channel) {
        CouncilChannels.MERLIN -> MERLIN_ENABLED
        CouncilChannels.GEMINI -> GEMINI_ENABLED
        CouncilChannels.MIRIL -> MIRIL_ENABLED
        CouncilChannels.RESIDENT -> RESIDENT_ENABLED
        CouncilChannels.SELF -> SELF_ENABLED
        else -> ""
    }

    /** Every key in this compartment. */
    val ALL_KEYS: List<String> = listOf(
        MERLIN_ENABLED, GEMINI_ENABLED, MIRIL_ENABLED, RESIDENT_ENABLED, SELF_ENABLED
    )
}
