package com.aztlan.antigravity.data.shadow;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ELM's headless reference browser. Mar's design: the browsers inside
 * these apps are broken, and nobody needs to SEE a browser — SHE does.
 * So this is a background fetch tool only: plain HTTPS requests, no
 * WebView, no visible browser UI, nothing shown to the user. When she
 * needs a thing she has no reference entry for (or the entry lacks a
 * picture or dimensions), she fetches a public reference page in the
 * background, caches what it actually gave her into the
 * ReferenceLibrary, and then builds — stating what reference she used.
 *
 * Sources (free, no API key):
 *  - Wikipedia REST summary API
 *    (https://en.wikipedia.org/api/rest_v1/page/summary/<title>):
 *    encyclopedia extract + description + thumbnail/original image.
 *  - Free Dictionary API (https://api.dictionaryapi.dev): dictionary
 *    definition + synonyms, best-effort, for single words.
 *
 * Honesty rules: a picture is cached only when the source actually
 * served image bytes; a clip is cached only when the source's image
 * is an animated GIF; dimensions are kept only when the reference
 * text states them (with the label it used). Nothing is fabricated —
 * a failed fetch returns null and the caller falls back to the seed
 * shelf or says plainly she has no reference.
 *
 * The parsing half is pure (String in, Entry out) and JVM-testable;
 * the fetch half is plain java.net, which works the same on Android.
 *
 * v12.11 hardening — the web can never kill her: every download is
 * byte-capped (an oversized picture is refused, never buffered into
 * memory), picture bytes are written to disk raw and NEVER decoded
 * as bitmaps inside the fetch path, the fetch entry points catch
 * Throwable (not just Exception), and callers go through the guarded
 * wrappers (fetchEntryGuarded / fetchPictureGuarded) whose Outcome
 * turns ANY failure — offline, HTTP error, a throwing fetcher —
 * into a stated failure note. Fetch is enrichment only, never a
 * gate: when it fails she still builds what she knows.
 */
final class ReferenceFetcher {
    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 8000;
    /** Hard cap on any single download (picture, clip, or JSON). */
    static final int MAX_DOWNLOAD_BYTES = 2_000_000;
    private static final String USER_AGENT = "EthelRedAi/1.0 (ELM local reference lookup)";

    private ReferenceFetcher() { }

    // --- pure parsing -----------------------------------------------------

    /**
     * Parses a Wikipedia REST summary JSON into a library entry.
     * Returns null for missing/disambiguation pages or empty extracts.
     * The entry's picture is NOT downloaded here — pictureSourceUrl is
     * recorded, and fetchEntry() downloads the bytes.
     */
    static ReferenceLibrary.Entry parseWikipediaSummary(String jsonText, String requestedTitle) {
        if (jsonText == null || jsonText.trim().isEmpty()) return null;
        try {
            JSONObject json = new JSONObject(jsonText);
            String type = json.optString("type", "standard");
            if ("disambiguation".equals(type)) return null;
            String extract = json.optString("extract", "").trim();
            if (extract.isEmpty()) return null;
            ReferenceLibrary.Entry entry = new ReferenceLibrary.Entry();
            String title = json.optString("title", requestedTitle == null ? "" : requestedTitle);
            entry.title = title;
            entry.key = ReferenceLibrary.normalizeKey(title);
            entry.summary = extract;
            String description = json.optString("description", "").trim();
            entry.definition = description.isEmpty() ? firstSentence(extract) : description;
            float[] dims = extractDimensionsMm(extract);
            if (dims != null) {
                entry.typicalHeightMm = dims[0];
                entry.typicalWidthMm = dims[1];
                entry.typicalDepthMm = dims[2];
                entry.dimensionSource = "reference (Wikipedia)";
            }
            JSONObject thumbnail = json.optJSONObject("thumbnail");
            if (thumbnail != null) {
                String source = thumbnail.optString("source", "");
                if (!source.isEmpty()) entry.pictureSourceUrl = source;
            }
            JSONObject original = json.optJSONObject("originalimage");
            if (original != null) {
                String source = original.optString("source", "");
                if (source.toLowerCase(Locale.US).endsWith(".gif")) {
                    // An animated GIF from the source is a real clip of
                    // the thing; anything else is not claimed as one.
                    entry.clipSourceUrl = source;
                }
            }
            JSONObject contentUrls = json.optJSONObject("content_urls");
            if (contentUrls != null) {
                JSONObject desktop = contentUrls.optJSONObject("desktop");
                if (desktop != null) entry.sourceUrl = desktop.optString("page", "");
            }
            entry.sourceName = "Wikipedia";
            entry.pictureStatus = entry.pictureSourceUrl != null
                    ? ReferenceLibrary.PICTURE_NOT_FETCHED : ReferenceLibrary.PICTURE_MISSING;
            return entry;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Parses a Free Dictionary API response: first definition plus any
     * synonyms. Returns null when the response holds no definition.
     * Pure; used to fill the dictionary/thesaurus shelves of an entry.
     */
    static String[] parseDictionary(String jsonText) {
        // [0] = definition, [1..] = synonyms (may be empty)
        if (jsonText == null || jsonText.trim().isEmpty()) return null;
        try {
            JSONArray root = new JSONArray(jsonText);
            if (root.length() == 0) return null;
            JSONObject first = root.getJSONObject(0);
            JSONArray meanings = first.optJSONArray("meanings");
            if (meanings == null || meanings.length() == 0) return null;
            String definition = "";
            java.util.List<String> synonyms = new java.util.ArrayList<>();
            for (int m = 0; m < meanings.length(); m++) {
                JSONObject meaning = meanings.getJSONObject(m);
                JSONArray syns = meaning.optJSONArray("synonyms");
                if (syns != null) {
                    for (int i = 0; i < syns.length(); i++) {
                        String s = syns.optString(i, "").trim();
                        if (!s.isEmpty() && !synonyms.contains(s)) synonyms.add(s);
                    }
                }
                JSONArray definitions = meaning.optJSONArray("definitions");
                if (definitions != null) {
                    for (int d = 0; d < definitions.length(); d++) {
                        JSONObject def = definitions.getJSONObject(d);
                        if (definition.isEmpty()) definition = def.optString("definition", "").trim();
                        JSONArray defSyns = def.optJSONArray("synonyms");
                        if (defSyns != null) {
                            for (int i = 0; i < defSyns.length(); i++) {
                                String s = defSyns.optString(i, "").trim();
                                if (!s.isEmpty() && !synonyms.contains(s)) synonyms.add(s);
                            }
                        }
                    }
                }
            }
            if (definition.isEmpty()) return null;
            String[] out = new String[1 + synonyms.size()];
            out[0] = definition;
            for (int i = 0; i < synonyms.size(); i++) out[i + 1] = synonyms.get(i);
            return out;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Pulls labeled dimensions out of reference text, converted to mm.
     * Recognizes "450 mm tall", "height of 45 cm", "42 mm in diameter",
     * "1.2 m long", "18 cm wide", "depth 30 mm". Returns
     * {height, width, depth} with -1 for anything the text did not
     * state, or null when it stated nothing usable. A diameter fills
     * width and depth (a round object's footprint).
     */
    static float[] extractDimensionsMm(String text) {
        if (text == null || text.isEmpty()) return null;
        String t = text.toLowerCase(Locale.US);
        float height = labeled(t, "height|tall|high");
        float width = labeled(t, "width|wide");
        float depth = labeled(t, "depth|deep");
        float length = labeled(t, "length|long");
        float diameter = labeled(t, "diameter");
        if (width < 0 && length > 0) width = length;
        if (diameter > 0) {
            if (width < 0) width = diameter;
            if (depth < 0) depth = diameter;
        }
        if (height < 0 && width < 0 && depth < 0) return null;
        return new float[]{height, width, depth};
    }

    private static final String UNIT_BODY =
            "millimetres?|millimeters?|mm|centimetres?|centimeters?|cm|metres?|meters?|m";

    /**
     * Finds a labeled measurement. The measure-then-label form
     * ("45 cm tall") is tried FIRST: in "45 cm tall and 18 cm wide" a
     * label-first search starting at "tall" would run forward and
     * grab the 18. The gaps may cross words but never another digit,
     * so a search can never jump over a different measurement — and
     * never across a clause break either ("and", a comma, a
     * semicolon): in "a height of 1.2 m and a depth of 30 mm" the
     * depth search starting at "1.2 m" would otherwise cross " and a "
     * and steal the height's number for the depth (found by the test
     * suite in the v12.5 verification run).
     * Groups: 1 = number, 2 = unit.
     */
    private static float labeled(String text, String labelRegex) {
        Pattern before = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(" + UNIT_BODY + ")\\b(?:(?!\\band\\b)[^0-9,;]){0,16}?\\b(?:" + labelRegex + ")\\b");
        Matcher m = before.matcher(text);
        if (m.find()) return toMm(Float.parseFloat(m.group(1)), m.group(2));
        Pattern after = Pattern.compile("\\b(?:" + labelRegex + ")\\b[^0-9]{0,24}?(\\d+(?:\\.\\d+)?)\\s*(" + UNIT_BODY + ")\\b");
        m = after.matcher(text);
        if (m.find()) return toMm(Float.parseFloat(m.group(1)), m.group(2));
        return -1f;
    }

    private static float toMm(float value, String unit) {
        if (unit.startsWith("cm") || unit.startsWith("cent")) return value * 10f;
        if (unit.equals("m") || unit.startsWith("met") || unit.startsWith("metr")) return value * 1000f;
        return value;
    }

    private static String firstSentence(String text) {
        int end = text.indexOf(". ");
        return end > 0 ? text.substring(0, end + 1) : text;
    }

    // --- network fetch (background only; blocks — call off the UI thread) ---

    /**
     * Fetches and caches a reference entry for {@code thing}: Wikipedia
     * summary first (encyclopedia + picture + clip when offered), the
     * dictionary for a definition and synonyms, then saves the merged
     * entry (and its picture bytes) into the library. Returns the
     * cached entry, or null when nothing usable came back — offline,
     * no such page, or an empty extract. Never invents content.
     */
    static ReferenceLibrary.Entry fetchEntry(String thing, File libraryDir) {
        if (thing == null || thing.trim().isEmpty() || libraryDir == null) return null;
        String title = thing.trim();
        try {
            String encoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8");
            String summaryJson = httpGetText(
                    "https://en.wikipedia.org/api/rest_v1/page/summary/" + encoded);
            ReferenceLibrary.Entry entry = parseWikipediaSummary(summaryJson, title);
            if (entry == null) return null;
            entry.fetchedAtMs = System.currentTimeMillis();

            // Dictionary + thesaurus, best-effort, single words only.
            if (!title.contains(" ")) {
                try {
                    String dictJson = httpGetText(
                            "https://api.dictionaryapi.dev/api/v2/entries/en/"
                                    + URLEncoder.encode(title.toLowerCase(Locale.US), "UTF-8"));
                    String[] dict = parseDictionary(dictJson);
                    if (dict != null) {
                        entry.definition = dict[0];
                        for (int i = 1; i < dict.length; i++) {
                            if (!entry.synonyms.contains(dict[i])) entry.synonyms.add(dict[i]);
                        }
                        entry.sourceName = "Wikipedia + dictionary";
                    }
                } catch (Exception ignored) { }
            }

            // Picture: only real bytes from the source count as cached.
            if (entry.pictureSourceUrl != null) {
                try {
                    byte[] bytes = httpGetBytes(entry.pictureSourceUrl);
                    if (bytes != null && bytes.length > 0) {
                        String ext = extensionOf(entry.pictureSourceUrl, ".jpg");
                        entry.pictureFileName = entry.key + "_picture" + ext;
                        writeBytes(new File(libraryDir, entry.pictureFileName), bytes);
                        entry.pictureStatus = ReferenceLibrary.PICTURE_CACHED;
                    }
                } catch (Exception ignored) { }
            }
            // Clip: only when the source's own image is an animated GIF.
            if (entry.clipSourceUrl != null) {
                try {
                    byte[] bytes = httpGetBytes(entry.clipSourceUrl);
                    if (bytes != null && bytes.length > 0) {
                        entry.clipFileName = entry.key + "_clip.gif";
                        writeBytes(new File(libraryDir, entry.clipFileName), bytes);
                    }
                } catch (Exception ignored) { }
            }

            ReferenceLibrary.save(libraryDir, entry);
            return entry;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Fetches a picture for an EXISTING entry that lacks one (the seed
     * shelf case) and updates the entry on disk. Returns true when a
     * real picture is now cached.
     */
    static boolean fetchPictureFor(ReferenceLibrary.Entry entry, File libraryDir) {
        if (entry == null || libraryDir == null) return false;
        if (ReferenceLibrary.PICTURE_CACHED.equals(entry.pictureStatus)
                && entry.pictureFileName != null
                && new File(libraryDir, entry.pictureFileName).isFile()) return true;
        try {
            String encoded = URLEncoder.encode(entry.title.replace(' ', '_'), "UTF-8");
            String summaryJson = httpGetText(
                    "https://en.wikipedia.org/api/rest_v1/page/summary/" + encoded);
            ReferenceLibrary.Entry fetched = parseWikipediaSummary(summaryJson, entry.title);
            if (fetched == null || fetched.pictureSourceUrl == null) return false;
            byte[] bytes = httpGetBytes(fetched.pictureSourceUrl);
            if (bytes == null || bytes.length == 0) return false;
            entry.pictureSourceUrl = fetched.pictureSourceUrl;
            entry.pictureFileName = entry.key + "_picture" + extensionOf(fetched.pictureSourceUrl, ".jpg");
            writeBytes(new File(libraryDir, entry.pictureFileName), bytes);
            entry.pictureStatus = ReferenceLibrary.PICTURE_CACHED;
            if (entry.clipFileName == null && fetched.clipSourceUrl != null) {
                try {
                    byte[] clip = httpGetBytes(fetched.clipSourceUrl);
                    if (clip != null && clip.length > 0) {
                        entry.clipSourceUrl = fetched.clipSourceUrl;
                        entry.clipFileName = entry.key + "_clip.gif";
                        writeBytes(new File(libraryDir, entry.clipFileName), clip);
                    }
                } catch (Exception ignored) { }
            }
            entry.fetchedAtMs = System.currentTimeMillis();
            ReferenceLibrary.save(libraryDir, entry);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // --- guarded outcomes (v12.11): a fetch can never kill the job -----------

    /** Injectable entry-fetch source, so the guard is JVM-testable. */
    interface EntrySource {
        ReferenceLibrary.Entry fetch(String thing, File libraryDir) throws Throwable;
    }

    /** Injectable picture-fetch source, so the guard is JVM-testable. */
    interface PictureSource {
        boolean fetch(ReferenceLibrary.Entry entry, File libraryDir) throws Throwable;
    }

    /**
     * The outcome of a guarded fetch: either the entry (or a true
     * picture flag) or a plain-language failure note. Never an
     * exception — the caller's job ALWAYS terminates with this in
     * hand, so it can finish its report and stop the spinner.
     */
    static final class FetchOutcome {
        final ReferenceLibrary.Entry entry;
        final boolean pictureFetched;
        /** Plain-language failure note, or null when the fetch delivered. */
        final String failureNote;

        private FetchOutcome(ReferenceLibrary.Entry entry, boolean pictureFetched, String failureNote) {
            this.entry = entry;
            this.pictureFetched = pictureFetched;
            this.failureNote = failureNote;
        }

        static FetchOutcome entryOk(ReferenceLibrary.Entry entry) {
            return new FetchOutcome(entry, false, null);
        }

        static FetchOutcome pictureOk(boolean fetched) {
            return new FetchOutcome(null, fetched,
                    fetched ? null : "no picture came back (no connection, or none available)");
        }

        static FetchOutcome failed(String note) {
            return new FetchOutcome(null, false, note);
        }

        boolean hasEntry() { return entry != null; }
    }

    /** fetchEntry behind the guard: any Throwable becomes a stated failure. */
    static FetchOutcome fetchEntryGuarded(String thing, File libraryDir) {
        return fetchEntryGuarded(thing, libraryDir, ReferenceFetcher::fetchEntry);
    }

    static FetchOutcome fetchEntryGuarded(String thing, File libraryDir, EntrySource source) {
        try {
            ReferenceLibrary.Entry entry = source.fetch(thing, libraryDir);
            if (entry == null) {
                return FetchOutcome.failed("no reference came back for '" + thing
                        + "' (no connection, or no reference page for it)");
            }
            return FetchOutcome.entryOk(entry);
        } catch (Throwable error) {
            return FetchOutcome.failed("the reference fetch for '" + thing + "' failed: "
                    + errorText(error));
        }
    }

    /** fetchPictureFor behind the guard: any Throwable becomes a stated failure. */
    static FetchOutcome fetchPictureGuarded(ReferenceLibrary.Entry entry, File libraryDir) {
        return fetchPictureGuarded(entry, libraryDir, ReferenceFetcher::fetchPictureFor);
    }

    static FetchOutcome fetchPictureGuarded(ReferenceLibrary.Entry entry, File libraryDir,
                                            PictureSource source) {
        try {
            return FetchOutcome.pictureOk(source.fetch(entry, libraryDir));
        } catch (Throwable error) {
            return FetchOutcome.failed("the picture fetch failed: " + errorText(error));
        }
    }

    private static String errorText(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
    }

    private static String extensionOf(String url, String fallback) {
        String clean = url;
        int q = clean.indexOf('?');
        if (q > 0) clean = clean.substring(0, q);
        int dot = clean.lastIndexOf('.');
        if (dot > 0 && clean.length() - dot <= 5) {
            String ext = clean.substring(dot).toLowerCase(Locale.US);
            if (ext.equals(".jpg") || ext.equals(".jpeg") || ext.equals(".png")
                    || ext.equals(".gif") || ext.equals(".webp")) return ext;
        }
        return fallback;
    }

    private static String httpGetText(String url) throws Exception {
        byte[] bytes = httpGetBytes(url);
        if (bytes == null) throw new java.io.IOException("Empty response from " + url);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * Downloads a URL's bytes with a hard cap: a body larger than
     * MAX_DOWNLOAD_BYTES is refused (null) instead of being buffered
     * into memory — an oversized "picture" can never OOM the app from
     * inside the fetch path. Bytes are returned raw; nothing here
     * decodes them as images.
     */
    private static byte[] httpGetBytes(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        connection.setRequestProperty("Accept", "application/json, image/*, */*");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code + " for " + url);
            if (connection.getContentLength() > MAX_DOWNLOAD_BYTES) return null;
            try (InputStream in = connection.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    if (out.size() + n > MAX_DOWNLOAD_BYTES) return null;
                    out.write(buffer, 0, n);
                }
                return out.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static void writeBytes(File file, byte[] bytes) throws Exception {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(bytes);
        }
    }
}
