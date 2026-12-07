package com.aztlan.antigravity.data.shadow;

import org.junit.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import static org.junit.Assert.*;

/**
 * JVM tests for the v12.3 reference library: seed completeness (the
 * dictionary / thesaurus / encyclopedia shelf), honest picture state,
 * JSON round-trip, and thesaurus-driven lookup on a real temp shelf.
 */
public class ReferenceLibraryTest {

    @Test public void seedSetIsCompleteAndHonestAboutPictures() {
        List<ReferenceLibrary.Entry> seeds = ReferenceLibrary.seedEntries();
        assertEquals("one seed entry per standard archetype", 8, seeds.size());
        for (ReferenceLibrary.Entry entry : seeds) {
            assertFalse("definition (dictionary) must be present for " + entry.key,
                    entry.definition.isEmpty());
            assertFalse("summary (encyclopedia) must be present for " + entry.key,
                    entry.summary.isEmpty());
            assertFalse("synonyms (thesaurus) must be present for " + entry.key,
                    entry.synonyms.isEmpty());
            assertTrue("seed entries carry typical dimensions for " + entry.key,
                    entry.hasDimensions());
            assertEquals("seed pictures are never faked",
                    ReferenceLibrary.PICTURE_NOT_FETCHED, entry.pictureStatus);
            assertNull("seed entries hold no picture file", entry.pictureFileName);
            assertNull("seed entries hold no clip", entry.clipFileName);
            assertTrue(entry.summary.contains("Typical size: about"));
        }
    }

    @Test public void entryJsonRoundTrip() throws Exception {
        ReferenceLibrary.Entry entry = ReferenceLibrary.seedEntries().get(1); // bottle
        entry.pictureFileName = "bottle_picture.jpg";
        entry.pictureStatus = ReferenceLibrary.PICTURE_CACHED;
        entry.pictureSourceUrl = "https://example.org/bottle.jpg";
        entry.fetchedAtMs = 123456789L;
        ReferenceLibrary.Entry back = ReferenceLibrary.Entry.fromJson(entry.toJson());
        assertNotNull(back);
        assertEquals(entry.key, back.key);
        assertEquals(entry.title, back.title);
        assertEquals(entry.definition, back.definition);
        assertEquals(entry.synonyms, back.synonyms);
        assertEquals(entry.related, back.related);
        assertEquals(entry.summary, back.summary);
        assertEquals(entry.typicalHeightMm, back.typicalHeightMm, 0.001f);
        assertEquals(entry.typicalWidthMm, back.typicalWidthMm, 0.001f);
        assertEquals(entry.typicalDepthMm, back.typicalDepthMm, 0.001f);
        assertEquals(entry.dimensionSource, back.dimensionSource);
        assertEquals("bottle_picture.jpg", back.pictureFileName);
        assertEquals(ReferenceLibrary.PICTURE_CACHED, back.pictureStatus);
        assertEquals(123456789L, back.fetchedAtMs);
    }

    @Test public void seededShelfSupportsThesaurusLookup() throws Exception {
        File dir = Files.createTempDirectory("tepeu-reference-test").toFile();
        ReferenceLibrary.ensureSeeded(dir);
        assertEquals(8, ReferenceLibrary.listAll(dir).size());

        assertEquals("bottle", ReferenceLibrary.find(dir, "bottle").key);
        assertEquals("thesaurus: flacon finds the bottle",
                "bottle", ReferenceLibrary.find(dir, "flacon").key);
        assertEquals("thesaurus: loudspeaker finds the speaker",
                "speaker", ReferenceLibrary.find(dir, "loudspeaker").key);
        assertEquals("thesaurus: coffee machine finds the espresso machine",
                "espresso", ReferenceLibrary.find(dir, "coffee machine").key);
        assertEquals("title lookup", "lamp", ReferenceLibrary.find(dir, "Lamp").key);
        assertNull("unknown things are absent, not invented",
                ReferenceLibrary.find(dir, "helicopter"));
    }

    @Test public void ensureSeededDoesNotOverwriteFetchedEntries() throws Exception {
        File dir = Files.createTempDirectory("tepeu-reference-test").toFile();
        ReferenceLibrary.ensureSeeded(dir);
        ReferenceLibrary.Entry entry = ReferenceLibrary.load(dir, "lamp");
        assertNotNull(entry);
        entry.pictureFileName = "lamp_picture.jpg";
        entry.pictureStatus = ReferenceLibrary.PICTURE_CACHED;
        ReferenceLibrary.save(dir, entry);
        ReferenceLibrary.ensureSeeded(dir);
        ReferenceLibrary.Entry back = ReferenceLibrary.load(dir, "lamp");
        assertEquals("a fetched picture survives reseeding",
                ReferenceLibrary.PICTURE_CACHED, back.pictureStatus);
    }

    @Test public void normalizeKeyIsStable() {
        assertEquals("desk-lamp", ReferenceLibrary.normalizeKey("Desk Lamp"));
        assertEquals("espresso-machine", ReferenceLibrary.normalizeKey("  Espresso  Machine! "));
        assertEquals("", ReferenceLibrary.normalizeKey(null));
    }
}
