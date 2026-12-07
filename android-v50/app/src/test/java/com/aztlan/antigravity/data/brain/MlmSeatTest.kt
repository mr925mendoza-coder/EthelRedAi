package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The MLM seat (v46, Mar's order 2026-12-06 20:15 PST): the
 * Settings → AGENT selector holds THREE seats — ELM / EGM / MLM.
 * MLM is Merlin's button, wired to the Merlin Node. The seat's
 * law, pinned here: MLM is present in the selector model in
 * order; it parses from its stored name; it has NO local
 * generator (the provider list is empty whatever the key/network
 * state — Merlin answers through the node, not through a doll
 * brain); and a generation attempt in MLM mode is an explicit
 * unavailable, never a local answer wearing MLM's name.
 */
class MlmSeatTest {

    @Test fun theSelectorHoldsThreeSeatsInOrder() {
        assertEquals(
            listOf(ElmMode.ELM, ElmMode.EGM, ElmMode.MLM),
            ElmRouter.AGENT_SEATS
        )
        assertEquals("MLM — Merlin, through the Merlin Node", ElmRouter.seatName(ElmMode.MLM))
    }

    @Test fun mlmParsesFromItsStoredName() {
        assertEquals(ElmMode.MLM, ElmRouter.parseMode("MLM"))
        assertEquals(ElmMode.EGM, ElmRouter.parseMode("EGM"))
        assertEquals(ElmMode.ELM, ElmRouter.parseMode("ELM"))
        assertEquals(ElmMode.ELM, ElmRouter.parseMode("garbage"))
        assertEquals(ElmMode.ELM, ElmRouter.parseMode(null))
    }

    @Test fun mlmHasNoLocalGeneratorWhateverTheState() {
        // Key saved + online + talker present: EGM would offer
        // Gemini and ELM the talker. MLM offers NOTHING local —
        // its seat is filled through the node or not at all.
        assertTrue(
            ElmRouter.providerIdsForMode(
                ElmMode.MLM, hasTalker = true, geminiKeySet = true, online = true
            ).isEmpty()
        )
    }

    @Test fun aGenerationAttemptInMlmModeStatesUnavailable() {
        val result = ElmRouter.generateForMode(
            providers = emptyList(), prompt = "hello", mode = ElmMode.MLM,
            unavailableReason = null
        )
        assertTrue(result.text.isNullOrBlank())
        assertTrue(
            (result.unavailableReason ?: "").contains("Merlin Node")
        )
    }

    @Test fun theUnavailableStatementNamesTheDoorAndForbidsSubstitution() {
        val statement = ElmRouter.mlmUnavailableStatement("the Merlin Node is off")
        assertTrue(statement.contains("MLM is unavailable"))
        assertTrue(statement.contains("not filled by ELM or EGM"))
    }
}
