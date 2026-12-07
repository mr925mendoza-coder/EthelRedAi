package com.aztlan.antigravity.data.council;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/**
 * THE WALL, PINNED (v47; Mar's correction, 2026-12-06 21:12
 * PST): the talk lives in the sandbox, NOT on the line — "it's
 * not that one little guy stops the line, because that would
 * make the app crash."
 *
 * The council's pure core (the registry, the snapshot, the
 * sandbox store, the book gate) must hold NO road to the flight
 * path: no imports from the brain/bridge/node/command packages,
 * and no reference to the apply machinery (the gate, the router,
 * the executors) at all. An entry may leave the sandbox only
 * through the two existing doors — the learn gate (the book
 * gate's one import: FlightLogbook) or the apply gate, which
 * lives elsewhere and is never named here.
 *
 * Source scans follow the tree's audit pattern: comments are
 * stripped first (prose may discuss the wall; code may not cross
 * it), and the scan returns early when the tree is unreachable.
 */
public class CouncilWallTest {

    private static final String[] PURE_FILES = {
        "CouncilChannels.java", "CouncilState.java",
        "CouncilSandbox.java", "CouncilBookGate.java"
    };

    private static final String[] FORBIDDEN = {
        "data.brain", "data.bridge", "data.node", "data.dolls",
        "antigravity.command", "FlightToolGate", "FlightToolExec",
        "BrainRoute", "CallRouter", "FunctionCallBridge",
        "FlightBridge", "BridgeClient", "MerlinNode"
    };

    private static String stripComments(String text) {
        String noBlocks = text.replaceAll("(?s)/\\*.*?\\*/", " ");
        StringBuilder out = new StringBuilder();
        for (String line : noBlocks.split("\n")) {
            int cut = line.indexOf("//");
            out.append(cut >= 0 ? line.substring(0, cut) : line).append('\n');
        }
        return out.toString();
    }

    private File locateSourceRoot() {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 8 && dir != null; i++) {
            if (new File(dir, "app/src/main/AndroidManifest.xml").isFile()) return dir;
            if (new File(dir, "source/app/src/main/AndroidManifest.xml").isFile()) {
                return new File(dir, "source");
            }
            dir = dir.getParentFile();
        }
        return null;
    }

    @Test public void theCouncilCoreHasNoRoadToTheFlightPath() throws Exception {
        File root = locateSourceRoot();
        if (root == null) return;
        File dir = new File(root,
                "app/src/main/java/com/aztlan/antigravity/data/council");
        for (String name : PURE_FILES) {
            File file = new File(dir, name);
            assertTrue("council core file missing: " + name, file.isFile());
            String code = stripComments(new String(
                    Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (String token : FORBIDDEN) {
                assertFalse(name + " must not reference " + token
                        + " — the wall: talk never touches the line", code.contains(token));
            }
        }
    }

    @Test public void theBookGatesOnlyDoorIsTheLearnGate() throws Exception {
        File root = locateSourceRoot();
        if (root == null) return;
        File gate = new File(root,
                "app/src/main/java/com/aztlan/antigravity/data/council/CouncilBookGate.java");
        assertTrue(gate.isFile());
        String code = stripComments(new String(
                Files.readAllBytes(gate.toPath()), StandardCharsets.UTF_8));
        // The one flight-adjacent import the council may hold:
        // the logbook's learn gate (door (a) of the wall).
        assertTrue(code.contains("import com.aztlan.antigravity.data.shadow.FlightLogbook;"));
        assertTrue(code.contains("FlightLogbook.recordLesson"));
    }

    @Test public void theSandboxStoreIsPureFileWork() throws Exception {
        File root = locateSourceRoot();
        if (root == null) return;
        File store = new File(root,
                "app/src/main/java/com/aztlan/antigravity/data/council/CouncilSandbox.java");
        assertTrue(store.isFile());
        String code = stripComments(new String(
                Files.readAllBytes(store.toPath()), StandardCharsets.UTF_8));
        List<String> lines = java.util.Arrays.asList(code.split("\n"));
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("import ")) {
                assertTrue("the sandbox may import only java.* and org.json: " + trimmed,
                        trimmed.startsWith("import java.")
                                || trimmed.startsWith("import org.json."));
            }
        }
    }
}
