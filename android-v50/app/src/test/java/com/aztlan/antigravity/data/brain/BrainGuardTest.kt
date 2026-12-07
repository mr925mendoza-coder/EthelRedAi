package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The dead-man switch (ported whole from Tepeu v12.13): the marker
 * transitions that keep a native brain death from stranding the
 * app — or being walked into twice.
 *
 *   ATTEMPTING at launch → the previous process died
 *   mid-generation → CRASHED, persisted, and the brains stay off
 *   until "reset brain". A generation that ends alive → OK.
 */
class BrainGuardTest {

    private lateinit var root: File

    @Before fun setUp() {
        root = Files.createTempDirectory("brainguard-test").toFile()
        BrainGuard.attach(root)
        // Start every test unlatched with a clean marker.
        BrainGuard.resetBrain(root, 1_000L)
    }

    @Test fun markerRoundTrips() {
        val text = BrainGuard.formatMarker(BrainGuard.State.ATTEMPTING, "LiteRT-LM (x.litertlm)", 42L)
        val marker = BrainGuard.parseMarker(text)
        assertEquals(BrainGuard.State.ATTEMPTING, marker.state)
        assertEquals("LiteRT-LM (x.litertlm)", marker.brain)
        assertEquals(42L, marker.sinceMs)
    }

    @Test fun garbageMarkersReadAsNone_neverAsCrash() {
        assertEquals(BrainGuard.State.NONE, BrainGuard.parseMarker(null).state)
        assertEquals(BrainGuard.State.NONE, BrainGuard.parseMarker("").state)
        assertEquals(BrainGuard.State.NONE, BrainGuard.parseMarker("not json at all").state)
        assertEquals(BrainGuard.State.NONE, BrainGuard.parseMarker("{\"state\":\"bogus\"}").state)
    }

    @Test fun launchTransitionOnlyMovesAttemptingToCrashed() {
        assertEquals(BrainGuard.State.CRASHED, BrainGuard.launchTransition(BrainGuard.State.ATTEMPTING))
        assertEquals(BrainGuard.State.OK, BrainGuard.launchTransition(BrainGuard.State.OK))
        assertEquals(BrainGuard.State.NONE, BrainGuard.launchTransition(BrainGuard.State.NONE))
        assertEquals(BrainGuard.State.CRASHED, BrainGuard.launchTransition(BrainGuard.State.CRASHED))
    }

    @Test fun disabledForOnlyCrashed() {
        assertTrue(BrainGuard.disabledFor(BrainGuard.Marker(BrainGuard.State.CRASHED, "b", 1L)))
        assertFalse(BrainGuard.disabledFor(BrainGuard.Marker(BrainGuard.State.OK, "b", 1L)))
        assertFalse(BrainGuard.disabledFor(BrainGuard.Marker(BrainGuard.State.ATTEMPTING, "b", 1L)))
        assertFalse(BrainGuard.disabledFor(BrainGuard.Marker.none()))
        assertFalse(BrainGuard.disabledFor(null))
    }

    @Test fun attemptingAtLaunchBecomesCrashedAndLatches() {
        BrainGuard.writeMarker(root, BrainGuard.State.ATTEMPTING, "MediaPipe (x.task)", 500L)
        val marker = BrainGuard.checkLaunch(root, 600L)
        assertEquals(BrainGuard.State.CRASHED, marker.state)
        assertEquals("MediaPipe (x.task)", marker.brain)
        assertTrue(BrainGuard.isDisabled())
        // Persisted: a second launch reads CRASHED, not ATTEMPTING.
        assertEquals(BrainGuard.State.CRASHED, BrainGuard.readMarker(root).state)
    }

    @Test fun okAtLaunchStaysEnabled() {
        BrainGuard.writeMarker(root, BrainGuard.State.OK, "tag", 500L)
        val marker = BrainGuard.checkLaunch(root, 600L)
        assertEquals(BrainGuard.State.OK, marker.state)
        assertFalse(BrainGuard.isDisabled())
    }

    @Test fun beginAttemptRefusesWhileLatched_andResetReenables() {
        BrainGuard.writeMarker(root, BrainGuard.State.ATTEMPTING, "tag", 500L)
        BrainGuard.checkLaunch(root, 600L)
        assertFalse(BrainGuard.beginAttempt("tag"))
        val before = BrainGuard.resetBrain(root, 700L)
        assertEquals(BrainGuard.State.CRASHED, before.state)
        assertFalse(BrainGuard.isDisabled())
        assertTrue(BrainGuard.beginAttempt("tag"))
        assertEquals(BrainGuard.State.ATTEMPTING, BrainGuard.readMarker(root).state)
        BrainGuard.endAttempt("tag")
        assertEquals(BrainGuard.State.OK, BrainGuard.readMarker(root).state)
    }

    @Test fun statusLinesStateTheRemedy() {
        val crashed = BrainGuard.statusLine(BrainGuard.Marker(BrainGuard.State.CRASHED, "tag", 1L))
        assertTrue(crashed.contains("reset brain"))
        assertTrue(crashed.contains("EGM (Gemini) is unaffected"))
        val none = BrainGuard.statusLine(BrainGuard.Marker.none())
        assertTrue(none.contains("armed"))
        assertTrue(BrainGuard.disabledReason().contains("reset brain"))
        assertTrue(BrainGuard.disabledReason().contains("ELM"))
    }
}
