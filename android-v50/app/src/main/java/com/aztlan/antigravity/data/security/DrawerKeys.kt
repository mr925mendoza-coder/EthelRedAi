package com.aztlan.antigravity.data.security

/**
 * The drawer's compartments (EthelRedAi v46 — Mar's design,
 * 2026-12-06 19:14–19:16 PST): ONE drawer, ONE owner (the main
 * process), and every saved thing is a little CARD in its OWN
 * compartment, each compartment leading back to its own thing:
 *
 *   card.gemini.*     → the brain (the one Gemini key)
 *   card.firebase.*   → backup (the Firebase card)
 *   card.drive.*      → backup / Drive (the connected account)
 *   card.merlin_node.*→ the Merlin Node (its fleet id + switch)
 *
 * Every preference key the repository writes lives under exactly
 * one compartment prefix, so saving one card can never touch
 * another — the v45 disease was three processes each caching
 * their own copy of the drawer; the cure is the single owner
 * (AiPreferenceRepository's class doc), and the compartments
 * keep the cards separate inside it.
 *
 * Pure Kotlin (constants only): JVM-unit-testable — the bench
 * pins that the four prefixes are distinct and every key the
 * repository uses is namespaced under one of them (or is the
 * agent selection, which is a switch, not a card).
 */
object DrawerKeys {

    const val COMPARTMENT_GEMINI = "card.gemini."
    const val COMPARTMENT_FIREBASE = "card.firebase."
    const val COMPARTMENT_DRIVE = "card.drive."
    const val COMPARTMENT_MERLIN_NODE = "card.merlin_node."

    /** Every compartment prefix, for the bench pin. */
    val COMPARTMENTS: List<String> = listOf(
        COMPARTMENT_GEMINI, COMPARTMENT_FIREBASE, COMPARTMENT_DRIVE, COMPARTMENT_MERLIN_NODE
    )

    // The Gemini card → the brain.
    const val GEMINI_API_KEY = COMPARTMENT_GEMINI + "api_key"
    const val SELECTED_ENGINE = COMPARTMENT_GEMINI + "selected_engine"

    // The agent selection: a switch on the drawer's front, not a card.
    const val BRAIN_MODE = "agent.brain_mode"

    // The Firebase card → backup.
    const val FIREBASE_PROJECT_ID = COMPARTMENT_FIREBASE + "project_id"
    const val FIREBASE_APP_ID = COMPARTMENT_FIREBASE + "app_id"
    const val FIREBASE_API_KEY = COMPARTMENT_FIREBASE + "api_key"
    const val FIREBASE_BUCKET = COMPARTMENT_FIREBASE + "bucket"

    // The Drive card → backup / Drive.
    const val DRIVE_GOOGLE_ACCOUNT = COMPARTMENT_DRIVE + "google_account"

    // The Merlin Node card → the node.
    const val NODE_ID = COMPARTMENT_MERLIN_NODE + "node_id"
    const val NODE_ENABLED = COMPARTMENT_MERLIN_NODE + "enabled"

    /** Every key the drawer holds, for the bench pin. */
    val ALL_KEYS: List<String> = listOf(
        GEMINI_API_KEY, SELECTED_ENGINE, BRAIN_MODE,
        FIREBASE_PROJECT_ID, FIREBASE_APP_ID, FIREBASE_API_KEY, FIREBASE_BUCKET,
        DRIVE_GOOGLE_ACCOUNT, NODE_ID, NODE_ENABLED
    )

    /** True when [key] lives inside one of the four compartments. */
    fun inCompartment(key: String): Boolean =
        COMPARTMENTS.any { key.startsWith(it) }
}
