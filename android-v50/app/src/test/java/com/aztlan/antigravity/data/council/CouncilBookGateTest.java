package com.aztlan.antigravity.data.council;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.aztlan.antigravity.data.shadow.FlightLogbook;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/**
 * The council's gate-into-book (v47): a channel's lesson lands
 * in the pilot's logbook ONLY through the existing learn gate,
 * wearing the channel's own stamp; a muted ear files NOTHING
 * (neither lessons nor sandbox talk); an action outside the
 * aircraft's language is refused by the gate itself — proof the
 * council goes through the gate, never around it.
 */
public class CouncilBookGateTest {

    private File workspace() throws Exception {
        return Files.createTempDirectory("council-book").toFile();
    }

    @Test public void aBaseLessonFilesWearingItsChannelsStamp() throws Exception {
        File root = workspace();
        String line = CouncilBookGate.fileLesson(root, new CouncilState(),
                CouncilChannels.MIRIL, FlightLogbook.PROFILE_TELLO,
                "hovering, the corridor ahead is narrow", "forward 100",
                "Miril walked this one through");
        assertTrue(line, line.contains("lesson shelved"));
        List<FlightLogbook.Entry> entries = FlightLogbook.readAll(root);
        assertEquals(1, entries.size());
        assertEquals("council_miril", entries.get(0).provenance);
        assertEquals("forward 100", entries.get(0).action);
    }

    @Test public void merlinFilesWearingTheNodesOwnStamp() throws Exception {
        File root = workspace();
        String line = CouncilBookGate.fileLesson(root, new CouncilState(),
                CouncilChannels.MERLIN, FlightLogbook.PROFILE_TELLO,
                "on the ground, motors off, pilot orders launch", "takeoff", "");
        assertTrue(line, line.contains("lesson shelved"));
        assertEquals("merlin_node", FlightLogbook.readAll(root).get(0).provenance);
    }

    @Test public void aMutedEarFilesNothing() throws Exception {
        File root = workspace();
        CouncilState state = new CouncilState();
        state.setEnabled(CouncilChannels.RESIDENT, false);
        String line = CouncilBookGate.fileLesson(root, state,
                CouncilChannels.RESIDENT, FlightLogbook.PROFILE_TELLO,
                "hovering", "forward 100", "");
        assertTrue(line, line.contains("MUTED"));
        assertEquals(0, FlightLogbook.readAll(root).size());

        String talk = CouncilBookGate.deliberate(root, state,
                CouncilChannels.RESIDENT, "The Resident", "a word for the pilot");
        assertTrue(talk, talk.contains("MUTED"));
        assertEquals(0, CouncilSandbox.readAll(root).size());
    }

    @Test public void theLearnGateItselfRefusesWhatIsNotTheAircraftsLanguage() throws Exception {
        File root = workspace();
        String line = CouncilBookGate.fileLesson(root, new CouncilState(),
                CouncilChannels.GEMINI, FlightLogbook.PROFILE_TELLO,
                "hovering", "self_destruct", "");
        assertTrue(line, line.contains("not in the tello command language"));
        assertEquals(0, FlightLogbook.readAll(root).size());
    }

    @Test public void anUnknownChannelFilesNothing() throws Exception {
        File root = workspace();
        String line = CouncilBookGate.fileLesson(root, new CouncilState(),
                "ORACLE", FlightLogbook.PROFILE_TELLO, "hovering", "takeoff", "");
        assertTrue(line, line.contains("not one of the five ears"));
        assertEquals(0, FlightLogbook.readAll(root).size());
    }

    @Test public void deliberationLandsInTheSandboxWearingTheStamp() throws Exception {
        File root = workspace();
        String line = CouncilBookGate.deliberate(root, new CouncilState(),
                CouncilChannels.SELF, CouncilSandbox.SPEAKER_SELF,
                "debriefed herself into the logbook: hovering → forward 100");
        assertTrue(line, line.contains("big sandbox"));
        List<CouncilSandbox.Entry> entries = CouncilSandbox.readAll(root);
        assertEquals(1, entries.size());
        assertEquals(CouncilChannels.SELF, entries.get(0).channel);
        assertEquals("council_self", entries.get(0).provenance);
    }
}
