package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The buttons law at the fall layer (v42): a fall in EGM mode is
 * an explicit UNAVAILABLE statement — never a local answer, never
 * a silent mode swap. A fall in ELM mode is the ELM floor line —
 * it names EGM only as the pilot's own Settings option, never as
 * something the route performs. A healthy pass produces NO fall.
 */
class BrainTurnFallsTest {

    @Test fun egmDollDownIsAnExplicitUnavailable() {
        val fall = BrainTurnFalls.dispatchFall(ElmMode.EGM, dollDown = true, guardDisabled = false, unavailableReason = null)
        assertNotNull(fall)
        assertTrue(fall!!.contains("EGM is unavailable"))
        assertTrue(fall.contains("brain doll is down"))
    }

    @Test fun elmDollDownIsTheElmFloorLine() {
        val fall = BrainTurnFalls.dispatchFall(ElmMode.ELM, dollDown = true, guardDisabled = false, unavailableReason = null)
        assertEquals(BrainTurnFalls.elmDollDownStatement(), fall)
        assertTrue(fall!!.contains("deterministic commands still work"))
    }

    @Test fun egmUnavailableReasonPassesThroughAsUnavailable() {
        val fall = BrainTurnFalls.dispatchFall(ElmMode.EGM, dollDown = false, guardDisabled = false, unavailableReason = "couldn't reach Gemini (timeout)")
        assertNotNull(fall)
        assertTrue(fall!!.contains("EGM is unavailable"))
        assertTrue(fall.contains("timeout"))
    }

    @Test fun elmIgnoresAnEgmReason() {
        // ELM never sets an unavailableReason; if one ever arrived it
        // must not turn an ELM turn into a Gemini statement.
        val fall = BrainTurnFalls.dispatchFall(ElmMode.ELM, dollDown = false, guardDisabled = false, unavailableReason = "couldn't reach Gemini")
        assertNull(fall)
    }

    @Test fun guardLatchedIsStatedInBothModes() {
        val egm = BrainTurnFalls.dispatchFall(ElmMode.EGM, dollDown = false, guardDisabled = true, unavailableReason = null)
        assertNotNull(egm)
        assertTrue(egm!!.contains("EGM is unavailable"))
        assertTrue(egm.contains("reset brain"))
        val elm = BrainTurnFalls.dispatchFall(ElmMode.ELM, dollDown = false, guardDisabled = true, unavailableReason = null)
        assertEquals(BrainGuard.disabledReason(), elm)
    }

    @Test fun healthyDispatchProducesNoFall() {
        assertNull(BrainTurnFalls.dispatchFall(ElmMode.ELM, dollDown = false, guardDisabled = false, unavailableReason = null))
        assertNull(BrainTurnFalls.dispatchFall(ElmMode.EGM, dollDown = false, guardDisabled = false, unavailableReason = null))
    }

    @Test fun egmTalkFallIsAlwaysAnUnavailable() {
        val down = BrainTurnFalls.talkFall(ElmMode.EGM, dollDown = true, guardDisabled = false, unavailableReason = null)
        assertTrue(down!!.contains("EGM is unavailable"))
        val empty = BrainTurnFalls.talkFall(ElmMode.EGM, dollDown = false, guardDisabled = false, unavailableReason = null)
        assertTrue(empty!!.contains("EGM is unavailable"))
        assertTrue(empty.contains("empty reply"))
    }

    @Test fun elmTalkFallIsNullSoTheElmFloorAnswers() {
        assertNull(BrainTurnFalls.talkFall(ElmMode.ELM, dollDown = true, guardDisabled = false, unavailableReason = null))
        assertNull(BrainTurnFalls.talkFall(ElmMode.ELM, dollDown = false, guardDisabled = false, unavailableReason = null))
    }
}
