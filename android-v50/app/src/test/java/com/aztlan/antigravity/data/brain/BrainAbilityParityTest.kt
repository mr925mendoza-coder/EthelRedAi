package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ability parity (v42): whichever brain the ELM/EGM toggle
 * selects is offered the FULL ability set — the 17-tool flight
 * shelf AND the 7-tool Shadow shelf — and the boundary phases are
 * the only thing the mode changes. In v41 EGM offered NO shelf at
 * all (a prose-only call from main); this test fails if a future
 * build ever offers one brain less than the other again.
 */
class BrainAbilityParityTest {

    @Test fun bothModesAreOfferedTheIdenticalToolSet() {
        assertEquals(
            BrainAbilityParity.offeredToolIds(ElmMode.ELM),
            BrainAbilityParity.offeredToolIds(ElmMode.EGM)
        )
    }

    @Test fun theOfferedSetIsBothShelvesWhole() {
        val offered = BrainAbilityParity.offeredToolIds(ElmMode.EGM)
        assertEquals(17, BrainAbilityParity.flightToolIds().size)
        assertEquals(7, BrainAbilityParity.shadowToolIds().size)
        assertEquals(24, offered.size)
        assertTrue(offered.containsAll(BrainAbilityParity.flightToolIds()))
        assertTrue(offered.containsAll(BrainAbilityParity.shadowToolIds()))
    }

    @Test fun shadowAbilitiesAreOfferedToGeminiToo() {
        val offered = BrainAbilityParity.offeredToolIds(ElmMode.EGM)
        assertTrue(offered.contains("shadow_build_shape"))
        assertTrue(offered.contains("shadow_define_word"))
        assertTrue(offered.contains("shadow_build_environment"))
    }

    @Test fun phasesDifferByModeAndOnlyByMode() {
        assertEquals(BrainGeneration.PHASE_DISPATCH, BrainAbilityParity.dispatchPhase(ElmMode.ELM))
        assertEquals(BrainGeneration.PHASE_TALK, BrainAbilityParity.talkPhase(ElmMode.ELM))
        assertEquals(BrainGeneration.PHASE_EGM_DISPATCH, BrainAbilityParity.dispatchPhase(ElmMode.EGM))
        assertEquals(BrainGeneration.PHASE_EGM_TALK, BrainAbilityParity.talkPhase(ElmMode.EGM))
        assertNotEquals(BrainAbilityParity.dispatchPhase(ElmMode.ELM), BrainAbilityParity.dispatchPhase(ElmMode.EGM))
    }

    @Test fun theDispatcherPromptNamesBothShelves() {
        val prompt = BrainPrompts.dispatcherPrompt("take off")
        for (id in BrainAbilityParity.offeredToolIds(ElmMode.EGM)) {
            assertTrue("prompt must offer $id", prompt.contains(id))
        }
    }
}
