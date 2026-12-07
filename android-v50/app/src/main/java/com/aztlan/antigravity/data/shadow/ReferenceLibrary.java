package com.aztlan.antigravity.data.shadow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ELM's reference library — Mar's spec: a dictionary, a thesaurus and
 * an encyclopedia with pictures, in one shelf she can reach from her
 * sandbox. When Mar asks her to render a thing, she looks it up here
 * first so she knows what the thing is, what it looks like, and how
 * big it typically is, instead of guessing.
 *
 * Each entry carries all three books at once:
 *  - dictionary: a plain definition of the word/thing;
 *  - thesaurus: synonyms and related words (also used for lookup, so
 *    "flacon" finds the bottle entry);
 *  - encyclopedia: a short summary — what it is, what it looks like,
 *    and its typical dimensions;
 * plus a reference PICTURE (an image file in the library) and
 * optionally a short animated clip (GIF/MP4) showing the thing or the
 * action, when a source actually provided one.
 *
 * Entries are cached on disk (one JSON per entry plus its media
 * files) under filesDir/ethelred_sandbox/reference, so once fetched she
 * keeps them offline. The seed set is built from the StandardProfiles
 * archetypes; seed entries state their typical dimensions and mark
 * their picture "not yet fetched" — a picture is NEVER faked: an
 * entry either holds a real fetched image file or says it has none.
 *
 * v12.11: every seed entry ALSO carries a built-in TILE — one of the
 * 36 simple line pictograms bundled in assets/reference_tiles/ (see
 * ReferenceTiles). A tile is a diagram of what the thing is supposed
 * to look like, drawn in Ethel Red's own colors; it is never called a
 * photo. An entry's reported picture state (pictureState()) is
 * therefore one of: "cached" (a real fetched picture), "built-in
 * tile" (the bundled diagram), "not yet fetched", or "no picture
 * available". The primitive shapes and composite builds live in
 * PrimitiveShapes / CompositeBuilds as in-memory dictionary entries
 * (builtInEntry) — they are words she knows natively, not lookups.
 *
 * Pure Java + org.json + java.io: JVM-unit-testable with a temp dir.
 */
final class ReferenceLibrary {
    static final String DIR_NAME = "reference";
    static final String PICTURE_NOT_FETCHED = "not yet fetched";
    static final String PICTURE_CACHED = "cached";
    static final String PICTURE_MISSING = "no picture available";
    /** The entry carries one of the bundled pictogram tiles (a diagram, not a photo). */
    static final String PICTURE_TILE = "built-in tile";

    static final class Entry {
        /** Normalized lookup key, e.g. "bottle". */
        String key = "";
        /** Display title, e.g. "Bottle". */
        String title = "";
        /** Dictionary: what the word means. */
        String definition = "";
        /** Thesaurus: words that mean (nearly) the same thing. */
        final List<String> synonyms = new ArrayList<>();
        /** Thesaurus: parts and neighboring concepts. */
        final List<String> related = new ArrayList<>();
        /** Encyclopedia: what it is, what it looks like, typical size. */
        String summary = "";
        /** Typical dimensions in mm; negative = unknown. */
        float typicalHeightMm = -1f;
        float typicalWidthMm = -1f;
        float typicalDepthMm = -1f;
        /** Where the dimensions came from: "typical (seed reference)",
         * "reference (Wikipedia)" / "reference (fetched page)", or "none". */
        String dimensionSource = "none";
        /** Reference picture file name inside the library dir, or null. */
        String pictureFileName;
        /** Built-in tile asset path ("reference_tiles/circle.png") for
         * seed / built-in entries, or null. A tile is a simple diagram,
         * never a photo — see ReferenceTiles. */
        String tileAssetPath;
        /** PICTURE_NOT_FETCHED / PICTURE_CACHED / PICTURE_MISSING. */
        String pictureStatus = PICTURE_NOT_FETCHED;
        /** URL the picture came from (kept for provenance), or null. */
        String pictureSourceUrl;
        /** Short animated clip (GIF/MP4) file name, or null when no
         * source provided one. Never fabricated. */
        String clipFileName;
        String clipSourceUrl;
        /** Where this entry came from: "seed (standard profiles)",
         * "Wikipedia", "Wiktionary/dictionary", etc. */
        String sourceName = "";
        String sourceUrl = "";
        long fetchedAtMs = 0L;

        boolean hasDimensions() { return typicalHeightMm > 0f; }

        JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("format", "ethelred-reference-entry-v1");
            json.put("key", key);
            json.put("title", title);
            json.put("definition", definition);
            json.put("synonyms", new JSONArray(synonyms));
            json.put("related", new JSONArray(related));
            json.put("summary", summary);
            json.put("typicalHeightMm", typicalHeightMm);
            json.put("typicalWidthMm", typicalWidthMm);
            json.put("typicalDepthMm", typicalDepthMm);
            json.put("dimensionSource", dimensionSource);
            if (pictureFileName != null) json.put("pictureFileName", pictureFileName);
            if (tileAssetPath != null) json.put("tileAssetPath", tileAssetPath);
            json.put("pictureStatus", pictureStatus);
            if (pictureSourceUrl != null) json.put("pictureSourceUrl", pictureSourceUrl);
            if (clipFileName != null) json.put("clipFileName", clipFileName);
            if (clipSourceUrl != null) json.put("clipSourceUrl", clipSourceUrl);
            json.put("sourceName", sourceName);
            json.put("sourceUrl", sourceUrl);
            json.put("fetchedAtMs", fetchedAtMs);
            return json;
        }

        static Entry fromJson(JSONObject json) {
            if (json == null) return null;
            Entry entry = new Entry();
            entry.key = json.optString("key", "");
            entry.title = json.optString("title", entry.key);
            entry.definition = json.optString("definition", "");
            readList(json.optJSONArray("synonyms"), entry.synonyms);
            readList(json.optJSONArray("related"), entry.related);
            entry.summary = json.optString("summary", "");
            entry.typicalHeightMm = (float) json.optDouble("typicalHeightMm", -1.0);
            entry.typicalWidthMm = (float) json.optDouble("typicalWidthMm", -1.0);
            entry.typicalDepthMm = (float) json.optDouble("typicalDepthMm", -1.0);
            entry.dimensionSource = json.optString("dimensionSource", "none");
            entry.pictureFileName = json.optString("pictureFileName", null);
            entry.tileAssetPath = json.optString("tileAssetPath", null);
            entry.pictureStatus = json.optString("pictureStatus", PICTURE_NOT_FETCHED);
            entry.pictureSourceUrl = json.optString("pictureSourceUrl", null);
            entry.clipFileName = json.optString("clipFileName", null);
            entry.clipSourceUrl = json.optString("clipSourceUrl", null);
            entry.sourceName = json.optString("sourceName", "");
            entry.sourceUrl = json.optString("sourceUrl", "");
            entry.fetchedAtMs = json.optLong("fetchedAtMs", 0L);
            if (entry.key.isEmpty()) entry.key = normalizeKey(entry.title);
            return entry;
        }

        private static void readList(JSONArray array, List<String> out) {
            if (array == null) return;
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty()) out.add(value);
            }
        }

        /**
         * The honest picture state she reports: a real fetched picture
         * beats everything; otherwise a built-in tile (a diagram, never
         * called a photo) when this entry carries one; otherwise the
         * stored fetch status.
         */
        String pictureState() {
            if (PICTURE_CACHED.equals(pictureStatus) && pictureFileName != null) return PICTURE_CACHED;
            if (tileAssetPath != null) return PICTURE_TILE;
            return pictureStatus;
        }

        /** One-line provenance for her reports. */
        String provenanceLine() {
            StringBuilder out = new StringBuilder();
            out.append(title).append(" — reference: ").append(sourceName.isEmpty() ? "library" : sourceName);
            if (hasDimensions()) {
                out.append(String.format(Locale.US,
                        "; size %.0f x %.0f x %.0f mm (H x W x D), dimensions %s",
                        typicalHeightMm, typicalWidthMm, typicalDepthMm, dimensionSource));
            } else {
                out.append("; no dimensions on record");
            }
            out.append("; picture: ").append(pictureState());
            if (clipFileName != null) out.append("; clip: cached");
            return out.toString();
        }
    }

    private ReferenceLibrary() { }

    /** The library directory inside her sandbox. */
    static File dirIn(File sandboxDir) {
        File dir = new File(sandboxDir, DIR_NAME);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    /** Lowercase, letters/digits/spaces only, spaces collapsed to '-'. */
    static String normalizeKey(String text) {
        if (text == null) return "";
        String key = text.toLowerCase(Locale.US).trim()
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", "-")
                .replaceAll("^-+|-+$", "");
        return key;
    }

    // --- seed set ---------------------------------------------------------

    /**
     * The seed shelf: one entry per StandardProfiles archetype, built
     * from the archetype data (definition + description + typical
     * dimensions). Pictures start as "not yet fetched" — she fetches
     * real ones later; seeds never pretend to hold an image. Since
     * v12.11 every seed ALSO carries its built-in tile (a diagram —
     * see the class header), so the dictionary has a picture for every
     * word on the shelf from the first run, offline.
     */
    static List<Entry> seedEntries() {
        List<Entry> seeds = new ArrayList<>();
        for (StandardProfiles.Archetype archetype : StandardProfiles.all()) {
            Entry entry = new Entry();
            entry.key = archetype.id;
            entry.title = archetype.label;
            entry.definition = definitionFor(archetype.id);
            String[][] words = wordsFor(archetype.id);
            for (String s : words[0]) entry.synonyms.add(s);
            for (String s : words[1]) entry.related.add(s);
            entry.summary = archetype.description + String.format(Locale.US,
                    " Typical size: about %.0f mm tall, %.0f mm wide, %.0f mm deep.",
                    archetype.typicalHeightMm, archetype.typicalWidthMm, archetype.typicalDepthMm);
            entry.typicalHeightMm = archetype.typicalHeightMm;
            entry.typicalWidthMm = archetype.typicalWidthMm;
            entry.typicalDepthMm = archetype.typicalDepthMm;
            entry.dimensionSource = "typical (seed reference)";
            entry.pictureFileName = null;
            entry.pictureStatus = PICTURE_NOT_FETCHED;
            entry.tileAssetPath = ReferenceTiles.assetPathForKey(archetype.id);
            entry.sourceName = "seed (standard profiles)";
            entry.fetchedAtMs = 0L;
            seeds.add(entry);
        }
        return seeds;
    }

    /**
     * The built-in shape shelf (v12.11): the dictionary entry for a
     * primitive shape or composite build named by the query, built in
     * memory from PrimitiveShapes / CompositeBuilds — definition,
     * thesaurus synonyms, typical dimensions and the built-in tile.
     * These are words she knows natively; the entry is never written
     * to the disk shelf and never needs the network. Null when the
     * query names neither a primitive nor a composite.
     */
    static Entry builtInEntry(String query) {
        if (query == null || query.trim().isEmpty()) return null;
        PrimitiveShapes.Shape shape = PrimitiveShapes.match(query);
        if (shape != null) {
            Entry entry = new Entry();
            entry.key = shape.id;
            entry.title = shape.label;
            entry.definition = shape.definition;
            for (String s : shape.synonyms) entry.synonyms.add(s);
            entry.summary = shape.definition + String.format(Locale.US,
                    " Typical size: about %.0f mm tall, %.0f mm wide, %.0f mm deep.",
                    shape.typicalHeightMm, shape.typicalWidthMm, shape.typicalDepthMm);
            entry.typicalHeightMm = shape.typicalHeightMm;
            entry.typicalWidthMm = shape.typicalWidthMm;
            entry.typicalDepthMm = shape.typicalDepthMm;
            entry.dimensionSource = "typical (seed reference)";
            entry.tileAssetPath = shape.tileAssetPath();
            entry.pictureStatus = PICTURE_TILE;
            entry.sourceName = "seed (built-in shapes)";
            return entry;
        }
        CompositeBuilds.Build build = CompositeBuilds.match(query);
        if (build != null) {
            Entry entry = new Entry();
            entry.key = build.id;
            entry.title = build.label;
            entry.definition = build.definition;
            for (String s : build.synonyms) entry.synonyms.add(s);
            entry.summary = build.definition + " In her sandbox it is composed from primitives: "
                    + build.composition + "." + String.format(Locale.US,
                    " Typical model size: about %.0f mm tall, %.0f mm wide, %.0f mm deep.",
                    build.typicalHeightMm, build.typicalWidthMm, build.typicalDepthMm);
            entry.typicalHeightMm = build.typicalHeightMm;
            entry.typicalWidthMm = build.typicalWidthMm;
            entry.typicalDepthMm = build.typicalDepthMm;
            entry.dimensionSource = "typical (seed reference)";
            entry.tileAssetPath = build.tileAssetPath();
            entry.pictureStatus = PICTURE_TILE;
            entry.sourceName = "seed (built-in shapes)";
            return entry;
        }
        return null;
    }

    private static String definitionFor(String id) {
        switch (id) {
            case "espresso": return "A machine that brews coffee by forcing pressurized hot water through finely ground coffee.";
            case "bottle": return "A container, typically with a narrow neck and a cap or stopper, used for holding liquids.";
            case "speaker": return "A device that converts electrical audio signals into sound; a loudspeaker.";
            case "headphones": return "A pair of small loudspeakers worn over or in the ears, connected by a band over the head.";
            case "watch": return "A small timepiece designed to be worn on the wrist or carried in a pocket.";
            case "camera": return "A device for recording images as photographs or moving pictures, using a lens to focus light onto a sensor or film.";
            case "lamp": return "A device that produces light, typically an electric light with a shade or cover, used to illuminate a space or desk.";
            default: return "A small mechanical or electronic device designed for a particular purpose.";
        }
    }

    /** {synonyms, related} per archetype — the thesaurus shelf of the seed set. */
    private static String[][] wordsFor(String id) {
        switch (id) {
            case "espresso": return new String[][]{
                    {"coffee machine", "espresso maker", "brewer"},
                    {"portafilter", "group head", "drip tray", "steam wand", "pressure gauge"}};
            case "bottle": return new String[][]{
                    {"flask", "flacon", "vial", "decanter", "container"},
                    {"cap", "neck", "shoulder", "label", "stopper"}};
            case "speaker": return new String[][]{
                    {"loudspeaker", "monitor", "sound system"},
                    {"grille", "woofer", "cone", "cabinet", "volume ring"}};
            case "headphones": return new String[][]{
                    {"headset", "earphones", "cans"},
                    {"earcup", "headband", "cushion", "yoke"}};
            case "watch": return new String[][]{
                    {"timepiece", "chronograph", "wristwatch"},
                    {"dial", "bezel", "crown", "strap", "hands"}};
            case "camera": return new String[][]{
                    {"rangefinder", "photographic camera"},
                    {"lens", "shutter", "viewfinder", "dial", "body"}};
            case "lamp": return new String[][]{
                    {"light", "luminaire", "lantern", "desk light"},
                    {"shade", "base", "bulb", "diffuser", "mast"}};
            default: return new String[][]{
                    {"device", "gizmo", "appliance"},
                    {"casing", "dial", "screen", "switch"}};
        }
    }

    /**
     * Writes any seed entries that are not already on the shelf, and
     * upgrades seed entries written before v12.11 with their built-in
     * tile reference (only the tile field is touched — a fetched
     * picture, its status and every other field survive reseeding).
     */
    static void ensureSeeded(File libraryDir) throws Exception {
        if (!libraryDir.exists()) libraryDir.mkdirs();
        for (Entry seed : seedEntries()) {
            File file = entryFile(libraryDir, seed.key);
            if (!file.isFile()) {
                save(libraryDir, seed);
                continue;
            }
            if (seed.tileAssetPath != null) {
                Entry existing = load(libraryDir, seed.key);
                if (existing != null && existing.tileAssetPath == null
                        && existing.sourceName.startsWith("seed")) {
                    existing.tileAssetPath = seed.tileAssetPath;
                    save(libraryDir, existing);
                }
            }
        }
    }

    // --- shelf I/O ----------------------------------------------------------

    static File entryFile(File libraryDir, String key) {
        return new File(libraryDir, normalizeKey(key) + ".json");
    }

    static void save(File libraryDir, Entry entry) throws Exception {
        if (!libraryDir.exists()) libraryDir.mkdirs();
        writeText(entryFile(libraryDir, entry.key), entry.toJson().toString(2));
    }

    static Entry load(File libraryDir, String key) {
        try {
            File file = entryFile(libraryDir, key);
            if (!file.isFile()) return null;
            return Entry.fromJson(new JSONObject(readText(file)));
        } catch (Exception ignored) {
            return null;
        }
    }

    static List<Entry> listAll(File libraryDir) {
        List<Entry> out = new ArrayList<>();
        File[] files = libraryDir.listFiles((dir, name) -> name.endsWith(".json"));
        if (files == null) return out;
        for (File file : files) {
            try {
                Entry entry = Entry.fromJson(new JSONObject(readText(file)));
                if (entry != null && !entry.key.isEmpty()) out.add(entry);
            } catch (Exception ignored) { }
        }
        return out;
    }

    /**
     * Lookup by word: exact key, then title, then the thesaurus shelf
     * (synonyms and related words), then the standard-profile keyword
     * routing — so "flacon", "loudspeaker" and "coffee machine" all
     * land on their entries.
     */
    static Entry find(File libraryDir, String query) {
        if (query == null || query.trim().isEmpty()) return null;
        Entry direct = load(libraryDir, normalizeKey(query));
        if (direct != null) return direct;
        String needle = query.toLowerCase(Locale.US).trim();
        List<Entry> all = listAll(libraryDir);
        for (Entry entry : all) {
            if (entry.title.toLowerCase(Locale.US).equals(needle)) return entry;
        }
        for (Entry entry : all) {
            for (String synonym : entry.synonyms) {
                if (synonym.toLowerCase(Locale.US).equals(needle)) return entry;
            }
        }
        for (Entry entry : all) {
            for (String related : entry.related) {
                if (related.toLowerCase(Locale.US).equals(needle)) return entry;
            }
        }
        StandardProfiles.Archetype archetype = StandardProfiles.detectArchetype(query);
        if (archetype != null) return load(libraryDir, archetype.id);
        return null;
    }

    // --- file helpers (same pattern as SandboxStudio) -----------------------

    static void writeText(File file, String content) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    static String readText(File file) throws Exception {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int read = 0;
            while (read < bytes.length) {
                int n = in.read(bytes, read, bytes.length - read);
                if (n < 0) break;
                read += n;
            }
            return new String(bytes, 0, read, StandardCharsets.UTF_8);
        }
    }
}
