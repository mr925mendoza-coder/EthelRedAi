package com.aztlan.antigravity.data.shadow;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The built-in reference tiles (v12.11): 36 simple line pictograms
 * drawn in Ethel Red's own teal/amber on navy, bundled as assets under
 * {@code assets/reference_tiles/}. Mar's ruling from the v12.3 build,
 * finished here: her dictionary ships WITH pictures — a tile is a
 * simple diagram of what the thing is supposed to look like, never a
 * photo, and it is always labelled that way ("built-in tile").
 *
 * Keys are the thing ids used across the library: the PrimitiveShapes
 * ids, the CompositeBuilds ids, and the StandardProfiles archetype
 * ids. Two archetypes borrow the closest pictogram (espresso -> cup,
 * gadget -> phone) and two primitives share a drawing (box -> cube,
 * tube -> cylinder); every other key has its own tile.
 *
 * Pure Java: JVM-unit-testable. The tile FILES are verified against
 * the assets directory by the test suite.
 */
final class ReferenceTiles {
    static final String ASSET_DIR = "reference_tiles";

    private static final Map<String, String> TILE_BY_KEY = new LinkedHashMap<>();

    static {
        // Primitives (PrimitiveShapes ids).
        TILE_BY_KEY.put("circle", "circle.png");
        TILE_BY_KEY.put("ring", "ring.png");
        TILE_BY_KEY.put("sphere", "sphere.png");
        TILE_BY_KEY.put("square", "square.png");
        TILE_BY_KEY.put("rectangle", "rectangle.png");
        TILE_BY_KEY.put("triangle", "triangle.png");
        TILE_BY_KEY.put("cube", "cube.png");
        TILE_BY_KEY.put("box", "cube.png");
        TILE_BY_KEY.put("cylinder", "cylinder.png");
        TILE_BY_KEY.put("tube", "cylinder.png");
        TILE_BY_KEY.put("cone", "cone.png");
        TILE_BY_KEY.put("pyramid", "pyramid.png");
        TILE_BY_KEY.put("torus", "torus.png");
        TILE_BY_KEY.put("star", "star.png");
        TILE_BY_KEY.put("heart", "heart.png");
        TILE_BY_KEY.put("hexagon", "hexagon.png");
        TILE_BY_KEY.put("cross", "cross.png");
        TILE_BY_KEY.put("half-circle", "half_circle.png");
        // Composites (CompositeBuilds ids).
        TILE_BY_KEY.put("rocket", "rocket.png");
        TILE_BY_KEY.put("house", "house.png");
        TILE_BY_KEY.put("car", "car.png");
        TILE_BY_KEY.put("chair", "chair.png");
        TILE_BY_KEY.put("table", "table.png");
        TILE_BY_KEY.put("tree", "tree.png");
        TILE_BY_KEY.put("airplane", "airplane.png");
        TILE_BY_KEY.put("boat", "boat.png");
        TILE_BY_KEY.put("robot", "robot.png");
        TILE_BY_KEY.put("snowman", "snowman.png");
        TILE_BY_KEY.put("flower", "flower.png");
        TILE_BY_KEY.put("mug", "mug.png");
        // Standard-profile archetypes (StandardProfiles ids).
        TILE_BY_KEY.put("espresso", "cup.png");
        TILE_BY_KEY.put("bottle", "bottle.png");
        TILE_BY_KEY.put("speaker", "speaker.png");
        TILE_BY_KEY.put("headphones", "headphones.png");
        TILE_BY_KEY.put("watch", "watch.png");
        TILE_BY_KEY.put("camera", "camera.png");
        TILE_BY_KEY.put("lamp", "lamp.png");
        TILE_BY_KEY.put("gadget", "phone.png");
    }

    private ReferenceTiles() { }

    /** Asset file name for a thing key, or null when it has no tile. */
    static String tileFileForKey(String key) {
        if (key == null) return null;
        return TILE_BY_KEY.get(key.toLowerCase(Locale.US).trim());
    }

    /** Full asset path ("reference_tiles/circle.png"), or null. */
    static String assetPathForKey(String key) {
        String file = tileFileForKey(key);
        return file == null ? null : ASSET_DIR + "/" + file;
    }

    /** Every key that carries a tile (38 keys over 36 files). */
    static java.util.Set<String> keys() {
        return TILE_BY_KEY.keySet();
    }

    /** Every distinct tile file the app must bundle. */
    static java.util.Set<String> tileFiles() {
        return new java.util.LinkedHashSet<>(TILE_BY_KEY.values());
    }

    // --- the whole-library tiles (v12.12) --------------------------------------
    //
    // The 15 dictionary pictograms live in their OWN assets folder,
    // dictionary_tiles/, beside reference_tiles/ — the v12.11 shelf
    // above (and its sealed test pinning exactly those 36 files)
    // stays untouched. Together the app ships 51 tiles. Resolution
    // for an arbitrary dictionary word: a specific tile for the word
    // or one of its synonyms (either folder), then the WordNet
    // category tile, then the generic object tile — EVERY database
    // entry resolves SOME tile, never none.

    static final String DICT_ASSET_DIR = "dictionary_tiles";

    /** The generic tile every word can fall back to. */
    static final String GENERIC_TILE_FILE = "object_generic.png";

    /** Word -> tile file inside dictionary_tiles/ (identity drawings). */
    private static final Map<String, String> DICT_TILE_BY_WORD = new LinkedHashMap<>();

    /** WordNet lexname category -> {asset dir, tile file}. */
    private static final Map<String, String[]> TILE_BY_CATEGORY = new LinkedHashMap<>();

    static {
        String[] dictWords = {"dog", "apple", "hammer", "guitar", "shirt", "book",
                "key", "wheel", "bridge", "tower", "candle", "glasses", "flag", "bell"};
        for (String word : dictWords) DICT_TILE_BY_WORD.put(word, word + ".png");
        DICT_TILE_BY_WORD.put("generic", GENERIC_TILE_FILE);
        DICT_TILE_BY_WORD.put("object", GENERIC_TILE_FILE);

        TILE_BY_CATEGORY.put("noun.animal", new String[]{DICT_ASSET_DIR, "dog.png"});
        TILE_BY_CATEGORY.put("noun.food", new String[]{DICT_ASSET_DIR, "apple.png"});
        TILE_BY_CATEGORY.put("noun.plant", new String[]{ASSET_DIR, "tree.png"});
        TILE_BY_CATEGORY.put("noun.shape", new String[]{ASSET_DIR, "circle.png"});
        TILE_BY_CATEGORY.put("noun.artifact", new String[]{DICT_ASSET_DIR, GENERIC_TILE_FILE});
        TILE_BY_CATEGORY.put("noun.body", new String[]{DICT_ASSET_DIR, GENERIC_TILE_FILE});
        TILE_BY_CATEGORY.put("noun.person", new String[]{DICT_ASSET_DIR, GENERIC_TILE_FILE});
        TILE_BY_CATEGORY.put("verb.creation", new String[]{DICT_ASSET_DIR, "hammer.png"});
    }

    /** Every tile file in dictionary_tiles/ (the 15 v12.12 additions). */
    static java.util.Set<String> dictionaryTileFiles() {
        java.util.Set<String> files = new java.util.LinkedHashSet<>(DICT_TILE_BY_WORD.values());
        files.add(GENERIC_TILE_FILE);
        return files;
    }

    /** Total bundled tiles across both folders: 36 + 15 = 51. */
    static int totalTileFileCount() {
        return tileFiles().size() + dictionaryTileFiles().size();
    }

    /**
     * The tile asset path for any word: specific tile for the word or
     * a synonym first, then the category tile, then the generic tile.
     * NEVER null — every word in the reference database gets a tile.
     */
    static String assetPathForWord(String word, String category,
                                   java.util.List<String> synonyms) {
        String specific = specificTilePath(word);
        if (specific != null) return specific;
        if (synonyms != null) {
            for (String synonym : synonyms) {
                specific = specificTilePath(synonym);
                if (specific != null) return specific;
            }
        }
        if (category != null) {
            String[] byCategory = TILE_BY_CATEGORY.get(category.trim().toLowerCase(Locale.US));
            if (byCategory != null) return byCategory[0] + "/" + byCategory[1];
        }
        return DICT_ASSET_DIR + "/" + GENERIC_TILE_FILE;
    }

    /** The tile asset path for a reference-database entry. Never null. */
    static String assetPathForEntry(ReferenceDatabase.Entry entry) {
        if (entry == null) return DICT_ASSET_DIR + "/" + GENERIC_TILE_FILE;
        return assetPathForWord(entry.word, entry.category, entry.synonyms);
    }

    /** A word's own specific tile (either folder), or null. */
    private static String specificTilePath(String word) {
        if (word == null) return null;
        String normalized = word.toLowerCase(Locale.US).trim();
        if (normalized.isEmpty()) return null;
        String keyed = tileFileForKey(normalized);
        if (keyed != null) return ASSET_DIR + "/" + keyed;
        String hyphenated = tileFileForKey(normalized.replace(' ', '-'));
        if (hyphenated != null) return ASSET_DIR + "/" + hyphenated;
        String dict = DICT_TILE_BY_WORD.get(normalized);
        if (dict != null) return DICT_ASSET_DIR + "/" + dict;
        return null;
    }
}
