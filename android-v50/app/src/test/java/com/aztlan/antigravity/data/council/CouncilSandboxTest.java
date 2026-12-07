package com.aztlan.antigravity.data.council;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.aztlan.antigravity.data.backup.MemoryBundle;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * The big sandbox (v47): an append-only deliberation file in the
 * Shadow's workspace. Entries carry speaker, channel, text and
 * the channel's stamp; a torn line never kills the read; the
 * tail is newest-last; and the file is BOOK — the memory bundle
 * packs it with the rest of her distilled model.
 */
public class CouncilSandboxTest {

    private File workspace() throws Exception {
        return Files.createTempDirectory("council-sandbox").toFile();
    }

    @Test public void entriesAppendInOrderAndCarryTheirStamps() throws Exception {
        File root = workspace();
        assertTrue(CouncilSandbox.append(root, "Merlin (the node)",
                CouncilChannels.MERLIN, "node command 'takeoff' → ran", null));
        assertTrue(CouncilSandbox.append(root, "Teach (Gemini)",
                CouncilChannels.GEMINI, "looked up 'yaw' and shelved it", null));
        List<CouncilSandbox.Entry> all = CouncilSandbox.readAll(root);
        assertEquals(2, all.size());
        assertEquals(CouncilChannels.MERLIN, all.get(0).channel);
        assertEquals("merlin_node", all.get(0).provenance);
        assertEquals("teach", all.get(1).provenance);
        assertTrue(all.get(0).line().contains("[MERLIN]"));
    }

    @Test public void anonymousOrUnknownTalkIsRefused() throws Exception {
        File root = workspace();
        assertFalse(CouncilSandbox.append(root, "x", "ORACLE", "hello", null));
        assertFalse(CouncilSandbox.append(root, "x", CouncilChannels.MIRIL, "  ", null));
        assertEquals(0, CouncilSandbox.readAll(root).size());
    }

    @Test public void aTornLineNeverKillsTheRead() throws Exception {
        File root = workspace();
        assertTrue(CouncilSandbox.append(root, "Miril",
                CouncilChannels.MIRIL, "the corridor is narrow", null));
        File file = CouncilSandbox.storeFile(root);
        Files.write(file.toPath(), "{torn\n".getBytes(StandardCharsets.UTF_8),
                java.nio.file.StandardOpenOption.APPEND);
        assertTrue(CouncilSandbox.append(root, "Miril",
                CouncilChannels.MIRIL, "climb first", null));
        List<CouncilSandbox.Entry> all = CouncilSandbox.readAll(root);
        assertEquals(2, all.size());
        assertEquals("climb first", all.get(1).text);
    }

    @Test public void theTailIsNewestLastAndCapped() throws Exception {
        File root = workspace();
        for (int i = 0; i < 5; i++) {
            assertTrue(CouncilSandbox.append(root, "s",
                    CouncilChannels.SELF, "entry " + i, null));
        }
        List<String> tail = CouncilSandbox.tailLines(root, 2);
        assertEquals(2, tail.size());
        assertTrue(tail.get(0).contains("entry 3"));
        assertTrue(tail.get(1).contains("entry 4"));
    }

    @Test public void theSandboxRidesTheMemoryBundle() throws Exception {
        File root = workspace();
        assertTrue(CouncilSandbox.append(root, "s",
                CouncilChannels.SELF, "a word", null));
        assertTrue(MemoryBundle.bookPaths(root).contains(CouncilSandbox.FILE_NAME));
        assertEquals(1, MemoryBundle.countBook(root).sandboxEntries);
    }
}
