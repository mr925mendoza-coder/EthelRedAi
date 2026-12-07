package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ELM / EGM mode law (Mar's button ruling, Ethel's names —
 * 2026-12-06): the button Mar presses IS the brain.
 *
 *   - ELM's candidate list NEVER contains Gemini — not with a key
 *     saved, not with the network up, not ever.
 *   - EGM's candidate list contains ONLY Gemini; unreachable means
 *     an EMPTY list and an explicit UNAVAILABLE outcome — never a
 *     silent local substitute, even if a local brain is handed to
 *     the router by mistake.
 */
class ElmModeLawTest {

    /** A fake brain with a scripted answer. */
    private class FakeBrain(
        private val fakeId: String,
        private val answer: String = "",
        private val available: Boolean = true,
        private val throws: Boolean = false
    ) : ElmBrain {
        override fun id(): String = fakeId
        override fun label(): String = "Fake ($fakeId)"
        override fun isAvailable(): Boolean = available
        override fun generate(prompt: String): String {
            if (throws) throw RuntimeException("fake brain failure")
            return answer
        }
    }

    // --- providerIdsForMode: the pure decision ----------------------

    @Test fun elmWithTalkerListsTalkerThenDeterministicFloor() {
        val ids = ElmRouter.providerIdsForMode(ElmMode.ELM, hasTalker = true, geminiKeySet = true, online = true)
        assertEquals(
            listOf(ElmRouter.PROVIDER_TALKER, ElmRouter.PROVIDER_DETERMINISTIC), ids
        )
    }

    @Test fun elmWithoutTalkerListsOnlyTheDeterministicFloor() {
        val ids = ElmRouter.providerIdsForMode(ElmMode.ELM, hasTalker = false, geminiKeySet = false, online = false)
        assertEquals(listOf(ElmRouter.PROVIDER_DETERMINISTIC), ids)
    }

    @Test fun elmNeverContainsGeminiUnderAnyKeyOrNetworkState() {
        for (key in listOf(false, true)) {
            for (online in listOf(false, true)) {
                for (talker in listOf(false, true)) {
                    val ids = ElmRouter.providerIdsForMode(ElmMode.ELM, talker, key, online)
                    assertFalse(
                        "ELM list contained Gemini (key=$key online=$online talker=$talker)",
                        ElmRouter.PROVIDER_GEMINI in ids
                    )
                }
            }
        }
    }

    @Test fun egmReachableListsGeminiOnly() {
        val ids = ElmRouter.providerIdsForMode(ElmMode.EGM, hasTalker = true, geminiKeySet = true, online = true)
        assertEquals(listOf(ElmRouter.PROVIDER_GEMINI), ids)
    }

    @Test fun egmUnreachableListsNothing_neverALocalSubstitute() {
        for (case in listOf(false to true, true to false, false to false)) {
            val ids = ElmRouter.providerIdsForMode(
                ElmMode.EGM, hasTalker = true, geminiKeySet = case.first, online = case.second
            )
            assertTrue("EGM unreachable must list nothing (key=${case.first} online=${case.second})", ids.isEmpty())
        }
    }

    // --- geminiUnavailableReason -------------------------------------

    @Test fun unavailableReasonNamesTheKeyFirst() {
        assertEquals("no Gemini key saved", ElmRouter.geminiUnavailableReason(geminiKeySet = false, online = false))
        assertEquals("no Gemini key saved", ElmRouter.geminiUnavailableReason(geminiKeySet = false, online = true))
    }

    @Test fun unavailableReasonNamesTheNetworkSecond() {
        assertEquals("no network connection", ElmRouter.geminiUnavailableReason(geminiKeySet = true, online = false))
    }

    @Test fun unavailableReasonIsNullWhenReachable() {
        assertNull(ElmRouter.geminiUnavailableReason(geminiKeySet = true, online = true))
    }

    @Test fun unavailableStatementIsExplicitAndRefusesSubstitution() {
        val statement = ElmRouter.egmUnavailableStatement("no Gemini key saved")
        assertTrue(statement.contains("EGM is unavailable"))
        assertTrue(statement.contains("no Gemini key saved"))
        assertTrue(statement.contains("ELM is not substituted"))
    }

    // --- generateForMode: the law enforced at generation time --------

    @Test fun egmModeNeverSubstitutesALocalBrainHandedInByMistake() {
        val local = FakeBrain(ElmRouter.PROVIDER_TALKER, answer = "local words")
        val result = ElmRouter.generateForMode(
            listOf(local), "hello", ElmMode.EGM, "no network connection"
        )
        assertTrue(result.isModeUnavailable())
        assertNull(result.text)
        assertEquals("no network connection", result.unavailableReason)
    }

    @Test fun egmModeAnswersFromTheGeminiBrainOnly() {
        val gemini = FakeBrain(ElmRouter.PROVIDER_GEMINI, answer = "gemini words")
        val local = FakeBrain(ElmRouter.PROVIDER_TALKER, answer = "local words")
        val result = ElmRouter.generateForMode(
            listOf(local, gemini), "hello", ElmMode.EGM, null
        )
        assertFalse(result.isModeUnavailable())
        assertEquals("gemini words", result.text)
        assertEquals(ElmRouter.PROVIDER_GEMINI, result.brainId)
    }

    @Test fun egmModeGeminiFailureIsAnExplicitUnavailable() {
        val gemini = FakeBrain(ElmRouter.PROVIDER_GEMINI, throws = true)
        val result = ElmRouter.generateForMode(
            listOf(gemini), "hello", ElmMode.EGM, "Gemini did not answer"
        )
        assertTrue(result.isModeUnavailable())
        assertNull(result.text)
    }

    // --- generate: the ELM fall is stated, never silent --------------

    @Test fun elmGenerateFallsToTheFloorWithTheErrorKept() {
        val talker = FakeBrain(ElmRouter.PROVIDER_TALKER, throws = true)
        val result = ElmRouter.generate(listOf(talker, DeterministicBrain), "hello")
        assertNull(result.text)
        assertEquals("fake brain failure", result.errorNote)
        assertEquals(DeterministicBrain.ID, result.brainId)
    }

    @Test fun elmGenerateUsesTheTalkerWhenItAnswers() {
        val talker = FakeBrain(ElmRouter.PROVIDER_TALKER, answer = "  on-device words  ")
        val result = ElmRouter.generate(listOf(talker, DeterministicBrain), "hello")
        assertEquals("on-device words", result.text)
        assertEquals(ElmRouter.PROVIDER_TALKER, result.brainId)
    }

    @Test fun deterministicFloorIsAlwaysAvailableAndNeverInventsProse() {
        assertTrue(DeterministicBrain.isAvailable())
        assertEquals("", DeterministicBrain.generate("anything"))
        assertEquals(ElmRouter.PROVIDER_DETERMINISTIC, DeterministicBrain.id())
    }
}
