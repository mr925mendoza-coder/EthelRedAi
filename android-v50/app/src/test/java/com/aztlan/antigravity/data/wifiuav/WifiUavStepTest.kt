package com.aztlan.antigravity.data.wifiuav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The button fix, pinned end to end at the step layer (v42).
 *
 * Mar's v39 report: LAND takes off, TAKEOFF only arms, ARM does
 * nothing, EMERGENCY drops her. On this one-key drone every press
 * is a step, so the mapping holds only if a pulse goes out
 * exactly when the named step is next — and never otherwise.
 * These tests walk the whole button sequence the way a pilot
 * presses it, and pin the two v39–v41 defects shut:
 *   - LAND while not flying sends NO pulse (it was unguarded, and
 *     the pulse it sent was a takeoff step);
 *   - EMERGENCY_LAND is a landing step from the air and silence on
 *     the ground — it has no motor-kill output at all (the kill
 *     lives behind Mar's explicit words, in motorKill()).
 */
class WifiUavStepTest {

    private fun decide(armed: Boolean, flying: Boolean, a: WifiUavStep.Action) =
        WifiUavStep.decide(armed, flying, a)

    @Test fun armFromTheGroundSendsOnePulseAndArmsOnly() {
        val d = decide(armed = false, flying = false, WifiUavStep.Action.ARM)
        assertTrue(d.sendPulse)
        assertTrue(d.armed)
        assertFalse(d.flying)
    }

    @Test fun armWhileArmedOrFlyingSendsNothing() {
        assertFalse(decide(true, false, WifiUavStep.Action.ARM).sendPulse)
        assertFalse(decide(true, true, WifiUavStep.Action.ARM).sendPulse)
    }

    @Test fun takeoffFromArmedSendsOnePulseAndFlies() {
        val d = decide(armed = true, flying = false, WifiUavStep.Action.TAKEOFF)
        assertTrue(d.sendPulse)
        assertTrue(d.armed)
        assertTrue(d.flying)
    }

    @Test fun takeoffUnarmedSendsNothingAndSaysArmFirst() {
        val d = decide(armed = false, flying = false, WifiUavStep.Action.TAKEOFF)
        assertFalse(d.sendPulse)
        assertFalse(d.flying)
        assertTrue(d.note.contains("ARM first"))
    }

    @Test fun landFromTheAirSendsOnePulseAndClearsBothFlags() {
        val d = decide(armed = true, flying = true, WifiUavStep.Action.LAND)
        assertTrue(d.sendPulse)
        assertFalse(d.armed)
        assertFalse(d.flying)
    }

    @Test fun landWhileNotFlyingSendsNoPulse_theRotationKiller() {
        // The v39–v41 defect: this pulse WAS sent, and the drone
        // read it as a takeoff. Grounded or merely armed: silence.
        assertFalse(decide(false, false, WifiUavStep.Action.LAND).sendPulse)
        assertFalse(decide(true, false, WifiUavStep.Action.LAND).sendPulse)
    }

    @Test fun emergencyLandFromTheAirIsALandingStep() {
        val d = decide(armed = true, flying = true, WifiUavStep.Action.EMERGENCY_LAND)
        assertTrue(d.sendPulse)
        assertFalse(d.flying)
        assertFalse(d.armed)
        assertTrue(d.note.contains("motors keep running"))
    }

    @Test fun emergencyLandOnTheGroundSendsNoPulse() {
        // A pulse on the ground would lift her — the opposite of landing.
        assertFalse(decide(false, false, WifiUavStep.Action.EMERGENCY_LAND).sendPulse)
        assertFalse(decide(true, false, WifiUavStep.Action.EMERGENCY_LAND).sendPulse)
    }

    @Test fun theFullPilotSequenceStepsExactlyOncePerPress() {
        var armed = false
        var flying = false
        var pulses = 0
        fun press(a: WifiUavStep.Action) {
            val d = decide(armed, flying, a)
            if (d.sendPulse) pulses++
            armed = d.armed; flying = d.flying
        }
        press(WifiUavStep.Action.ARM);       assertTrue(armed); assertFalse(flying)
        press(WifiUavStep.Action.TAKEOFF);   assertTrue(flying)
        press(WifiUavStep.Action.LAND);      assertFalse(flying); assertFalse(armed)
        press(WifiUavStep.Action.LAND);      assertFalse(flying)   // second LAND: no pulse, no takeoff
        assertEquals(3, pulses)
    }

    @Test fun aStrayLandBetweenArmAndTakeoffCannotRotateTheMapping() {
        var armed = false
        var flying = false
        fun press(a: WifiUavStep.Action): Boolean {
            val d = decide(armed, flying, a)
            armed = d.armed; flying = d.flying
            return d.sendPulse
        }
        assertTrue(press(WifiUavStep.Action.ARM))
        assertFalse(press(WifiUavStep.Action.LAND))     // refused: not flying
        assertTrue(press(WifiUavStep.Action.TAKEOFF))   // still the liftoff step
        assertTrue(flying)
    }
}
