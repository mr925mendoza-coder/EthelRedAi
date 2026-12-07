package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.bridge.ModeLanding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v43 mode-reachability of the Shadow's abilities: the SAME
 * Shadow shelf — including the single-call environment build and
 * the dictionary lookup (the apprenticeship's door) — is offered
 * in AI CONTROL's both brain modes (ELM and EGM), the calls route
 * to the :shadow doll identically, and the mode landing never
 * targets AI MANUAL (it is entered by its own rail button; the
 * dashboard's AI MANUAL command entry, added in v43, reaches the
 * same sendCommand doors — a UI wiring fact the sheet states and
 * Manus checks on device).
 */
class ShadowModeReachabilityTest {

    @Test
    fun shadowShelfIsOfferedIdenticallyInBothBrainModes() {
        val elm = BrainAbilityParity.offeredToolIds(ElmMode.ELM)
        val egm = BrainAbilityParity.offeredToolIds(ElmMode.EGM)
        assertEquals(elm, egm)
        assertTrue(elm.contains("shadow_build_environment"))
        assertTrue(elm.contains("shadow_build_shape"))
        assertTrue(elm.contains("shadow_define_word"))
        assertTrue(elm.contains("shadow_save_to_library"))
    }

    @Test
    fun shadowCallsRouteToTheShadowInBothModes() {
        // The route is a function of the call, never of the mode:
        // CallRouter has no mode input at all.
        val envCall = FunctionCallBridge.parse(
            "<start_function_call>call:shadow_build_environment{}<end_function_call>"
        )
        assertEquals(1, envCall.size)
        assertEquals(CallRouter.Route.SHADOW, CallRouter.route(envCall[0]))

        val defineCall = FunctionCallBridge.parse(
            "<start_function_call>call:shadow_define_word{word:<|\"|>koala<|\"|>}<end_function_call>"
        )
        assertEquals(1, defineCall.size)
        assertEquals(CallRouter.Route.SHADOW, CallRouter.route(defineCall[0]))
    }

    @Test
    fun aiManualIsNeverALandingTarget() {
        // The landing offers exactly her two pre-existing targets;
        // AI MANUAL is entered by its rail button only.
        assertEquals("AI", ModeLanding.landingMode(linked = true, hasKey = true))
        assertEquals("MANUAL", ModeLanding.landingMode(linked = true, hasKey = false))
        assertEquals(null, ModeLanding.landingMode(linked = false, hasKey = true))
        assertEquals(null, ModeLanding.landingMode(linked = false, hasKey = false))
    }
}
