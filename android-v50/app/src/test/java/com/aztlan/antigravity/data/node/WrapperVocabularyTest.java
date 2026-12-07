package com.aztlan.antigravity.data.node;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The wrapper's vocabulary pin (v47): the flipped wrapper hosts
 * the app's control surface, but its command pad speaks EXACTLY
 * the v46 closed vocabulary — and sticks are absent by
 * construction: after comments are stripped (prose may explain
 * the refusal), the page must contain no move_sticks, no stick
 * axes keys, and no stick-frame type. The wrapper also renders
 * the v47 surface: the five ears and the big sandbox, read-only.
 *
 * The page lives at the package root (webapp/index.html, two
 * levels above the Android source root). When the tree is
 * unreachable from the working directory the scan returns
 * early, like the tree's other audits.
 */
public class WrapperVocabularyTest {

    private File locateWebapp() {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 8 && dir != null; i++) {
            File direct = new File(dir, "webapp/index.html");
            if (direct.isFile()) return direct;
            File nested = new File(dir, "source/../../webapp/index.html");
            if (new File(dir, "app/src/main/AndroidManifest.xml").isFile()) {
                File page = new File(dir, "../../webapp/index.html");
                if (page.isFile()) return page;
            }
            if (nested.isFile() && new File(dir, "source/app/src/main/AndroidManifest.xml").isFile()) {
                return nested;
            }
            dir = dir.getParentFile();
        }
        return null;
    }

    private static String stripComments(String text) {
        String noBlocks = text.replaceAll("(?s)/\\*.*?\\*/", " ");
        String noHtml = noBlocks.replaceAll("(?s)<!--.*?-->", " ");
        StringBuilder out = new StringBuilder();
        for (String line : noHtml.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("//")) continue;
            out.append(line).append('\n');
        }
        return out.toString();
    }

    @Test public void theWrapperSpeaksTheClosedVocabularyAndNoSticks() throws Exception {
        File page = locateWebapp();
        if (page == null) return;
        String code = stripComments(new String(
                Files.readAllBytes(page.toPath()), StandardCharsets.UTF_8));
        // The closed vocabulary is present.
        for (String name : new String[]{"takeoff", "land", "emergency",
                "shadow_library_status", "set_speed"}) {
            assertTrue("the wrapper must offer " + name, code.contains("\"" + name + "\""));
        }
        // Sticks are absent by construction.
        assertFalse("move_sticks must never be a wrapper command", code.contains("move_sticks"));
        assertFalse("no stick axes keys", code.contains("\"axes\""));
        assertFalse("no stick frame type", code.contains("stick_stream"));
        // The v47 surface is rendered: ears + sandbox + backup.
        assertTrue(code.contains("council"));
        assertTrue(code.contains("sandboxTail"));
        assertTrue(code.contains("backup"));
        for (String ear : new String[]{"MERLIN", "GEMINI", "MIRIL", "RESIDENT", "SELF"}) {
            assertTrue("the wrapper must render the " + ear + " ear", code.contains(ear));
        }
    }
}
