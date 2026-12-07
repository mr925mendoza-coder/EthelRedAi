package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Gemini containment at the generation layer (v42): the EGM
 * generator NEVER throws and never returns silence — every failure
 * shape (no key, IO failure, timeout-shaped IO failure, HTTP
 * error, malformed body, empty body) becomes a stated
 * unavailableReason the route delivers as an explicit UNAVAILABLE.
 * A well-formed reply still parses into the same RawTurn shape the
 * ELM half produces, so main disposes both brains identically.
 */
class GeminiGenerationTest {

    private fun transport(status: Int, body: String) = GeminiGeneration.Transport { _, _, _, _ ->
        GeminiGeneration.HttpResult(status, body)
    }

    private val goodBody = """{"candidates":[{"content":{"parts":[{"text":"Climbing to cruise."}]}}]}"""

    @Test fun noKeyIsAStatedFallNotAThrow() {
        val r = GeminiGeneration.generate(transport(200, goodBody), null, BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNotNull(r.unavailableReason)
        assertTrue(r.unavailableReason!!.contains("no Gemini key"))
    }

    @Test fun blankKeyIsAStatedFall() {
        val r = GeminiGeneration.generate(transport(200, goodBody), "   ", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNotNull(r.unavailableReason)
    }

    @Test fun ioFailureBecomesAStatedFall() {
        val throwing = GeminiGeneration.Transport { _, _, _, _ -> throw IOException("socket timed out") }
        val r = GeminiGeneration.generate(throwing, "key", BrainGeneration.PHASE_EGM_DISPATCH, "take off", "take off")
        assertNotNull(r.unavailableReason)
        assertTrue(r.unavailableReason!!.contains("couldn't reach Gemini"))
    }

    @Test fun unexpectedThrowBecomesAStatedFall() {
        val throwing = GeminiGeneration.Transport { _, _, _, _ -> throw IllegalStateException("boom") }
        val r = GeminiGeneration.generate(throwing, "key", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNotNull(r.unavailableReason)
    }

    @Test fun httpErrorBecomesAStatedFall() {
        val r = GeminiGeneration.generate(transport(503, "down"), "key", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNotNull(r.unavailableReason)
        assertTrue(r.unavailableReason!!.contains("503"))
    }

    @Test fun malformedBodyBecomesAStatedFall() {
        val r = GeminiGeneration.generate(transport(200, "this is not json"), "key", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNotNull(r.unavailableReason)
        assertNull(r.talkerText)
    }

    @Test fun emptyBodyBecomesAStatedFall() {
        val r = GeminiGeneration.generate(transport(200, ""), "key", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNotNull(r.unavailableReason)
    }

    @Test fun wellFormedTalkReplyParses() {
        val r = GeminiGeneration.generate(transport(200, goodBody), "key", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertNull(r.unavailableReason)
        assertEquals("Climbing to cruise.", r.talkerText)
    }

    @Test fun wellFormedDispatchReplyCarriesRawForMainToParse() {
        val callBody = """{"candidates":[{"content":{"parts":[{"text":"ACT:{\"name\":\"takeoff\",\"args\":{}}"}]}}]}"""
        val r = GeminiGeneration.generate(transport(200, callBody), "key", BrainGeneration.PHASE_EGM_DISPATCH, "take off", "take off")
        assertNull(r.unavailableReason)
        assertTrue(r.dispatcherRaw.contains("takeoff"))
    }

    @Test fun statedTimeoutsAreTheContract() {
        assertEquals(15_000, GeminiGeneration.CONNECT_TIMEOUT_MS)
        assertEquals(45_000, GeminiGeneration.READ_TIMEOUT_MS)
    }

    @Test fun transportReceivesTheStatedTimeouts() {
        var seenConnect = -1
        var seenRead = -1
        val spy = GeminiGeneration.Transport { _, _, c, r -> seenConnect = c; seenRead = r; GeminiGeneration.HttpResult(200, goodBody) }
        GeminiGeneration.generate(spy, "key", BrainGeneration.PHASE_EGM_TALK, "hi", "hi")
        assertEquals(GeminiGeneration.CONNECT_TIMEOUT_MS, seenConnect)
        assertEquals(GeminiGeneration.READ_TIMEOUT_MS, seenRead)
    }
}
