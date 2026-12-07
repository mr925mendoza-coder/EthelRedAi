package com.aztlan.antigravity.data.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Drawn track layer: the line written down — round-trip through disk, the deviation maths, and the corrupt-file fail-safe. */
class DrawnTrackTest {

    private fun tempDir(): File = Files.createTempDirectory("drawn-track-test").toFile()

    /** A point [northM] north and [eastM] east of the base, as a TrackPoint. */
    private fun point(baseLat: Double, baseLon: Double, northM: Double, eastM: Double, atMs: Long, headingDeg: Double = 0.0): TrackPoint {
        val p = DeadReckoner.offset(baseLat, baseLon, northM, eastM)
        return TrackPoint(atMs, p.first, p.second, headingDeg)
    }

    @Test fun appendAndLoadRoundTripsThroughDisk() {
        val dir = tempDir()
        try {
            val store = DrawnTrackStore(dir)
            store.beginTrack("solo")
            assertTrue(store.append("solo", point(37.0, -121.0, 0.0, 0.0, 1_000L, 90.0)))
            assertTrue(store.append("solo", point(37.0, -121.0, 0.0, 5.0, 2_000L, 90.0)))
            assertTrue(store.append("solo", point(37.0, -121.0, 5.0, 5.0, 3_000L, 0.0)))

            // A fresh store over the same folder is the wake: the line is already drawn.
            val woken = DrawnTrackStore(dir)
            val line = woken.track("solo")
            assertEquals(3, line.size)
            assertEquals(1_000L, line[0].atMs)
            assertEquals(90.0, line[0].headingDeg, 0.001)
            val last = woken.lastPoint("solo")
            assertNotNull(last)
            assertEquals(3_000L, last!!.atMs)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun tracksAreKeyedPerDroneWithStableColours() {
        val dir = tempDir()
        try {
            val store = DrawnTrackStore(dir)
            store.append("alpha", point(37.0, -121.0, 0.0, 0.0, 1_000L))
            store.append("bravo", point(37.0, -121.0, 50.0, 50.0, 1_000L))
            assertEquals(1, store.track("alpha").size)
            assertEquals(1, store.track("bravo").size)
            assertEquals(37.0, store.lastPoint("alpha")!!.lat, 0.0001)
            // A drone's colour is assigned once and stays hers.
            assertEquals(store.colorFor("alpha"), store.colorFor("alpha"))
            assertTrue(store.colorFor("alpha").startsWith("#"))
            // Clearing one drone's line leaves the other's standing.
            store.beginTrack("alpha")
            assertTrue(store.track("alpha").isEmpty())
            assertEquals(1, store.track("bravo").size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun standingStillDoesNotDraw() {
        val dir = tempDir()
        try {
            val store = DrawnTrackStore(dir)
            val here = point(37.0, -121.0, 0.0, 0.0, 1_000L)
            assertTrue(store.append("solo", here))
            // Same spot again (and a hair beside it): not new line.
            assertFalse(store.append("solo", point(37.0, -121.0, 0.1, 0.0, 2_000L)))
            assertEquals(1, store.track("solo").size)
            // A real step draws.
            assertTrue(store.append("solo", point(37.0, -121.0, 0.0, 2.0, 3_000L)))
            assertEquals(2, store.track("solo").size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun deviationMeasuresDistanceOffTheLine() {
        val baseLat = 37.0; val baseLon = -121.0
        // The line runs due east for 20 m along the base latitude.
        val line = listOf(
            point(baseLat, baseLon, 0.0, 0.0, 1_000L),
            point(baseLat, baseLon, 0.0, 10.0, 2_000L),
            point(baseLat, baseLon, 0.0, 20.0, 3_000L)
        )
        // A point ON the line has no deviation.
        val on = point(baseLat, baseLon, 0.0, 7.0, 4_000L)
        assertEquals(0.0, DrawnTrackStore.deviationM(line, on.lat, on.lon)!!, 0.05)
        // Five metres north of the line's middle: five metres off, wherever along it you measure.
        val off = point(baseLat, baseLon, 5.0, 7.0, 4_000L)
        assertEquals(5.0, DrawnTrackStore.deviationM(line, off.lat, off.lon)!!, 0.05)
        // Past the end, the nearest point is the end itself: 3 m east of it is 3 m off.
        val past = point(baseLat, baseLon, 0.0, 23.0, 4_000L)
        assertEquals(3.0, DrawnTrackStore.deviationM(line, past.lat, past.lon)!!, 0.05)
        // No line, no measurement.
        assertNull(DrawnTrackStore.deviationM(emptyList(), baseLat, baseLon))
    }

    @Test fun lineHeadingFollowsTheLastSegment() {
        val baseLat = 37.0; val baseLon = -121.0
        val east = listOf(
            point(baseLat, baseLon, 0.0, 0.0, 1_000L, headingDeg = 0.0),
            point(baseLat, baseLon, 0.0, 10.0, 2_000L, headingDeg = 0.0)
        )
        // The points' own headings say north; the LINE travels east, and the line wins.
        assertEquals(90.0, DrawnTrackStore.lineHeadingDeg(east)!!, 0.5)
        // A single point has no segment: its own heading is the answer.
        assertEquals(42.0, DrawnTrackStore.lineHeadingDeg(listOf(point(baseLat, baseLon, 0.0, 0.0, 1_000L, 42.0)))!!, 0.001)
        assertNull(DrawnTrackStore.lineHeadingDeg(emptyList()))
    }

    @Test fun sameFamilyDifferentAircraftGetSeparateLinesAndColours() {
        val dir = tempDir()
        try {
            // Two Tellos: same family, different aircraft ids (their AP MACs).
            val keyA = DrawnTrackStore.keyFor("TELLO", "aa:bb:cc:dd:ee:01")
            val keyB = DrawnTrackStore.keyFor("TELLO", "aa:bb:cc:dd:ee:02")
            assertEquals("TELLO:aa:bb:cc:dd:ee:01", keyA)
            assertNotEquals(keyA, keyB)

            val store = DrawnTrackStore(dir)
            // One string per drone means one COLOUR per drone, even inside one family.
            assertNotEquals(store.colorFor(keyA), store.colorFor(keyB))

            assertTrue(store.append(keyA, point(37.0, -121.0, 0.0, 0.0, 1_000L)))
            assertTrue(store.append(keyA, point(37.0, -121.0, 0.0, 5.0, 2_000L)))
            assertTrue(store.append(keyB, point(37.0, -121.0, 50.0, 50.0, 1_000L)))

            // Each aircraft's line lives in its own file on disk (the key, filename-sanitised).
            assertTrue(File(dir, "drawn_track_TELLO_aa_bb_cc_dd_ee_01.csv").exists())
            assertTrue(File(dir, "drawn_track_TELLO_aa_bb_cc_dd_ee_02.csv").exists())

            // And a fresh store (the wake) reads each bird's line back separately.
            val woken = DrawnTrackStore(dir)
            assertEquals(2, woken.track(keyA).size)
            assertEquals(1, woken.track(keyB).size)
            assertEquals(2_000L, woken.lastPoint(keyA)!!.atMs)
            assertEquals(1_000L, woken.lastPoint(keyB)!!.atMs)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun familyOnlyFallbackKeyStillWorks() {
        // No readable aircraft id — or Android's placeholder BSSID — is no identity:
        // the key is the family alone.
        assertEquals("TELLO", DrawnTrackStore.keyFor("TELLO", null))
        assertEquals("TELLO", DrawnTrackStore.keyFor("TELLO", ""))
        assertEquals("TELLO", DrawnTrackStore.keyFor("TELLO", "02:00:00:00:00:00"))
        // A read id is normalised (case, stray spaces) before it becomes part of the key.
        assertEquals("TELLO:aa:bb:cc:dd:ee:01", DrawnTrackStore.keyFor("TELLO", " AA:BB:CC:DD:EE:01 "))

        val dir = tempDir()
        try {
            val store = DrawnTrackStore(dir)
            assertTrue(store.append("TELLO", point(37.0, -121.0, 0.0, 0.0, 1_000L)))
            assertTrue(File(dir, "drawn_track_TELLO.csv").exists())
            assertEquals(1, DrawnTrackStore(dir).track("TELLO").size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun corruptTrackFileStartsEmptyAndNeverCrashes() {
        val dir = tempDir()
        try {
            File(dir, "drawn_track_solo.csv").writeText("garbage,not,a,track\n\u0000\u0001 broken\n1,2\n")
            val store = DrawnTrackStore(dir)
            assertTrue(store.track("solo").isEmpty())
            assertNull(store.lastPoint("solo"))
            assertNull(store.deviationM("solo", 37.0, -121.0))
            // And the store still works afterwards: the next honest point draws a fresh line.
            assertTrue(store.append("solo", point(37.0, -121.0, 0.0, 0.0, 1_000L)))
            assertEquals(1, DrawnTrackStore(dir).track("solo").size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
