package com.aztlan.antigravity.data.shadow;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/**
 * The pilot's logbook (v46): the SDK seed writes the Tello
 * curriculum once; the learn gate refuses lessons outside the
 * profile's command language, without a state, or with an
 * unknown provenance; a failed drill becomes a lesson and a
 * passed one does not; debriefs append; the same lesson is never
 * written twice.
 */
public class FlightLogbookTest {

    private File freshRoot() throws Exception {
        return Files.createTempDirectory("v46-logbook").toFile();
    }

    @Test public void theSeedWritesTheSdkCurriculumOnce() throws Exception {
        File root = freshRoot();
        int written = FlightLogbook.seedTelloIfEmpty(root);
        assertEquals(20, written);
        assertEquals(0, FlightLogbook.seedTelloIfEmpty(root));
        List<FlightLogbook.Entry> all = FlightLogbook.readAll(root);
        assertEquals(20, all.size());
        for (FlightLogbook.Entry entry : all) {
            assertEquals(FlightLogbook.PROFILE_TELLO, entry.profile);
            assertEquals(FlightLogbook.PROVENANCE_SDK_SEED, entry.provenance);
        }
        // The curriculum covers the SDK command language.
        assertTrue(FlightLogbook.knownActions("tello").contains("takeoff"));
        assertTrue(FlightLogbook.knownActions("tello").contains("land"));
        assertTrue(FlightLogbook.knownActions("tello").contains("emergency"));
        assertTrue(FlightLogbook.knownActions("tello").contains("battery?"));
        assertTrue(FlightLogbook.knownActions("tello").contains("up 100"));
        assertTrue(FlightLogbook.knownActions("tello").contains("cw 90"));
        assertTrue(FlightLogbook.knownActions("tello").contains("flip l"));
        assertTrue(FlightLogbook.knownActions("tello").contains("speed 60"));
    }

    @Test public void theGateRefusesWhatTheAircraftDoesNotSpeak() throws Exception {
        File root = freshRoot();
        String refusal = FlightLogbook.gateRefusal(
                "tello", "hovering", "do a barrel roll", "drill");
        assertTrue(refusal.contains("not in the tello command language"));
        assertTrue(FlightLogbook.gateRefusal("tello", "", "land", "drill")
                .contains("no state given"));
        assertTrue(FlightLogbook.gateRefusal("tello", "hovering", "land", "a dream")
                .contains("unknown provenance"));
        assertTrue(FlightLogbook.gateRefusal("", "hovering", "land", "drill")
                .contains("no drone profile"));
        assertEquals("", FlightLogbook.gateRefusal("tello", "hovering", "land", "drill"));
    }

    @Test public void aFailedDrillBecomesALessonAPassedOneDoesNot() throws Exception {
        File root = freshRoot();
        String passed = FlightLogbook.recordDrillOutcome(
                root, "tello", "drill: low battery in a hover", "land", true, "");
        assertTrue(passed.contains("no logbook entry"));
        assertEquals(0, FlightLogbook.readAll(root).size());

        String failed = FlightLogbook.recordDrillOutcome(
                root, "tello", "drill: low battery in a hover", "land", false,
                "the drill pilot kept hovering");
        assertTrue(failed.contains("lesson shelved"));
        List<FlightLogbook.Entry> all = FlightLogbook.readAll(root);
        assertEquals(1, all.size());
        assertEquals(FlightLogbook.PROVENANCE_DRILL, all.get(0).provenance);
        assertEquals("land", all.get(0).action);
    }

    @Test public void aDebriefAppendsAndTheSameLessonIsNeverTwice() throws Exception {
        File root = freshRoot();
        String first = FlightLogbook.recordDebrief(
                root, "tello", "wind pushed her toward the fence", "back 100",
                "replay of the 19:02 flight");
        assertTrue(first.contains("lesson shelved"));
        String again = FlightLogbook.recordDebrief(
                root, "tello", "wind pushed her toward the fence", "back 100",
                "replay of the 19:02 flight");
        assertTrue(again.contains("already stands"));
        assertEquals(1, FlightLogbook.readAll(root).size());
        assertEquals(FlightLogbook.PROVENANCE_DEBRIEF,
                FlightLogbook.readAll(root).get(0).provenance);
    }
}
