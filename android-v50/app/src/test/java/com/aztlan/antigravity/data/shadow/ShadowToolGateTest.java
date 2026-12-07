package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The Shadow's gate discipline: shadow tools run in the Shadow;
 * flight proposals are NEVER disposed there — they forward back
 * toward the one apply door; unknown names are refused in words.
 */
public class ShadowToolGateTest {

    @Test
    public void shadowToolsRun() {
        ShadowToolGate.Decision decision = ShadowToolGate.decide("shadow_define_word", null);
        assertTrue(decision instanceof ShadowToolGate.Run);
        assertEquals("shadow_define_word", ((ShadowToolGate.Run) decision).toolId);
    }

    @Test
    public void shadowAliasesResolve() {
        ShadowToolGate.Decision decision = ShadowToolGate.decide("save_to_library", null);
        assertTrue(decision instanceof ShadowToolGate.Run);
        assertEquals("shadow_save_to_library", ((ShadowToolGate.Run) decision).toolId);
        ShadowToolGate.Decision define = ShadowToolGate.decide("Define", null);
        assertTrue(define instanceof ShadowToolGate.Run);
    }

    @Test
    public void flightProposalsForwardNeverRun() {
        for (String flight : new String[]{"takeoff", "land", "emergency", "move_sticks", "rtl"}) {
            ShadowToolGate.Decision decision = ShadowToolGate.decide(flight, null);
            assertTrue(flight + " must forward, not run",
                    decision instanceof ShadowToolGate.ForwardFlight);
            assertEquals(flight, ((ShadowToolGate.ForwardFlight) decision).toolId);
        }
        assertTrue(ShadowToolGate.forwardFlightLine("takeoff")
                .contains("one apply door"));
    }

    @Test
    public void unknownNamesAreRefusedInWords() {
        ShadowToolGate.Decision decision = ShadowToolGate.decide("launch_missiles", null);
        assertTrue(decision instanceof ShadowToolGate.Refuse);
        assertTrue(((ShadowToolGate.Refuse) decision).reason.contains("no tool named"));
    }

    @Test
    public void shelfDeclaresEveryToolInNativeFormat() {
        String prompt = ShadowToolShelf.buildNativeDeclarationPrompt();
        for (ShadowToolShelf.Tool tool : ShadowToolShelf.tools()) {
            assertTrue(prompt.contains("\"name\":\"" + tool.id + "\""));
        }
        assertEquals(7, ShadowToolShelf.tools().size());
    }

    @Test
    public void noShadowToolIsAFlightTool() {
        for (ShadowToolShelf.Tool tool : ShadowToolShelf.tools()) {
            assertTrue(!ShadowToolGate.FLIGHT_TOOL_IDS.contains(tool.id));
        }
    }
}
