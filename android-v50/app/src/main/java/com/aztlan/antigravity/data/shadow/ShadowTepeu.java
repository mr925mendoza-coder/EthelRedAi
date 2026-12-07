package com.aztlan.antigravity.data.shadow;

import android.content.Context;

import com.aztlan.antigravity.data.dolls.DollPayloads;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Shadow's Tepeu body (EthelRedAi v41): everything Tepeu is —
 * the geometry engine (OpenSCAD + shapes + composites), the whole
 * library stack (bundled dictionary/thesaurus/encyclopedia,
 * learned library, project shelf, self-check gates, the verified-
 * models library and its curation) — living inside the Shadow, in
 * the :shadow process, under Ethel's name and colors.
 *
 * The Shadow stays the Shadow: this class holds none of the twin's
 * flight state and touches no flight path. It thinks and builds.
 * The twin's live state stays in the main process (its tick is fed
 * synchronously by telemetry and the dashboard); what crosses into
 * the Shadow is a snapshot (DollPayloads.TwinSnapshot), and what
 * comes back is advisory lines in the twin's own warning language
 * plus shelved geometry — never an actuation.
 *
 * Cloned from Tepeu 3D v12.17 under the clone-only law: the Tepeu
 * originals were read, never modified; the classes beside this one
 * in this package are that clone, rebranded.
 *
 * Threading: all methods are blocking and must be called off the
 * UI thread (the ShadowService's handler thread is the caller).
 * This class never throws to its caller: failures come back as
 * stated lines, the fleet's honesty rule.
 */
public final class ShadowTepeu {

    /** Her shadow workspace folder name, under the app's files dir. */
    public static final String WORKSPACE_DIR_NAME = "shadow";

    private final Context appContext;
    private final File workspaceRoot;
    private final ExecutorService ioExecutor =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "shadow-tepeu-io"));

    private volatile DollPayloads.TwinSnapshot lastSnapshot;
    private volatile ShadowEnvironment.Report lastEnvironment;
    private volatile LastBuild lastBuild;
    private volatile OpenScadRuntime scadRuntime;

    /** The last greenlit build the Save to Library press would offer. */
    private static final class LastBuild {
        final String title;
        final String kind;
        final float heightMm;
        final float widthScale;
        final float[] dims;
        final String scadText;
        final File stlFile;
        /** v43: which brain generated this build (the provenance key). */
        final GenerationProvenance.Source source;
        /**
         * v43: for an EGM build, the autonomous curation's log line
         * once it has run (kept / not-better / refused) — non-null
         * means Teach's generation already settled itself and the
         * press has nothing to offer.
         */
        String librarySettledLine;

        LastBuild(String title, String kind, float heightMm, float widthScale,
                  float[] dims, String scadText, File stlFile,
                  GenerationProvenance.Source source) {
            this.title = title;
            this.kind = kind;
            this.heightMm = heightMm;
            this.widthScale = widthScale;
            this.dims = dims;
            this.scadText = scadText;
            this.stlFile = stlFile;
            this.source = source;
        }
    }

    // --- the apprenticeship seams (v43) --------------------------------

    /** One Teach lookup answer: her text, or why she could not answer. */
    public static final class TeachAnswer {
        public final String text;
        public final String unavailableReason;

        private TeachAnswer(String text, String unavailableReason) {
            this.text = text;
            this.unavailableReason = unavailableReason;
        }

        public static TeachAnswer answered(String text) {
            return new TeachAnswer(text, null);
        }

        public static TeachAnswer unavailable(String reason) {
            return new TeachAnswer(null, reason);
        }
    }

    /** The one Gemini lookup call, wired by ShadowService to the :brain doll. */
    public interface TeachCaller {
        TeachAnswer lookup(String word);
    }

    private volatile TeachCaller teachCaller;
    private volatile java.util.function.BooleanSupplier teachConfigured;

    /**
     * v47 — THE GEMINI EAR's seam: whether the council's GEMINI
     * channel is open, read from the snapshot main hands over on
     * the requests (ShadowService wires it). Default open (the
     * pre-v47 behavior, and the bench's): an unwired seam never
     * mutes Teach by accident.
     */
    private volatile java.util.function.BooleanSupplier geminiEarOpen;

    /** Wires the council seam (ShadowService). */
    public void setCouncilSeams(java.util.function.BooleanSupplier geminiEarOpen) {
        this.geminiEarOpen = geminiEarOpen;
    }

    private boolean geminiEarOpen() {
        java.util.function.BooleanSupplier seam = geminiEarOpen;
        if (seam == null) return true;
        try {
            return seam.getAsBoolean();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Wires the apprenticeship's lookup seams (ShadowService, in
     * the :shadow process): [caller] places ONE Gemini call
     * through the :brain doll's contained Gemini generation;
     * [configured] reports whether an EGM key is saved. Unwired
     * (the bench, a doll still starting), the lookup takes the
     * local guarded-fetch road and says so.
     */
    public void setTeachSeams(TeachCaller caller,
                              java.util.function.BooleanSupplier configured) {
        this.teachCaller = caller;
        this.teachConfigured = configured;
    }

    public ShadowTepeu(Context context) {
        this.appContext = context.getApplicationContext();
        this.workspaceRoot = new File(appContext.getFilesDir(), WORKSPACE_DIR_NAME);
        // The books load in the background, the way they always
        // have: the bundled database from assets, with the learned
        // store merged on top when she has one.
        ReferenceDatabase.shared().startLoad(ioExecutor,
                () -> appContext.getAssets().open(ReferenceDatabase.ASSET_PATH),
                () -> {
                    File learned = LearnedLibrary.storeFile(workspaceRoot);
                    return learned.isFile() ? new FileInputStream(learned) : null;
                });
        try {
            ReferenceLibrary.ensureSeeded(ReferenceLibrary.dirIn(workspaceRoot));
        } catch (Throwable ignored) {
            // Seeding is the curated shelf's floor, not a gate: the
            // bundled database above stands on its own.
        }
        try {
            // v46 THE PILOT'S LOGBOOK: the Tello profile's book is
            // seeded once from the TELLO SDK command language (the
            // drone's own manual — never the Tello app user manual,
            // which stays out entirely, Mar's correction).
            FlightLogbook.seedTelloIfEmpty(workspaceRoot);
        } catch (Throwable ignored) {
            // The logbook seeds on a later start if this one failed;
            // its absence is stated by logbookReport, not hidden.
        }
    }

    // --- the pilot's logbook (v46) ------------------------------------------

    /** The logbook's state in words: per profile, entry counts by provenance. */
    public List<String> logbookReport() {
        List<String> lines = new ArrayList<>();
        List<FlightLogbook.Entry> all = FlightLogbook.readAll(workspaceRoot);
        if (all.isEmpty()) {
            lines.add("Flight logbook: empty — the Tello SDK seed has not landed yet.");
            return lines;
        }
        java.util.Map<String, Integer> byProvenance = new java.util.TreeMap<>();
        for (FlightLogbook.Entry entry : all) {
            byProvenance.merge(entry.provenance, 1, Integer::sum);
        }
        StringBuilder line = new StringBuilder("Flight logbook: ")
                .append(all.size()).append(" entries (");
        boolean first = true;
        for (java.util.Map.Entry<String, Integer> e : byProvenance.entrySet()) {
            if (!first) line.append(", ");
            line.append(e.getValue()).append(' ').append(e.getKey());
            first = false;
        }
        lines.add(line.append("). The SDK seed is the floor; drills and debriefs grow it.").toString());
        return lines;
    }

    /**
     * One drill/debrief lesson through the learn gate
     * (FlightLogbook.recordLesson — the gate validates profile,
     * state, action vocabulary and provenance, and dedupes). The
     * stated line rides back to the pilot verbatim.
     */
    public List<String> recordLogbookLesson(String profile, String state,
                                            String action, String provenance) {
        List<String> lines = new ArrayList<>();
        String line = FlightLogbook.recordLesson(workspaceRoot,
                profile == null || profile.isEmpty() ? FlightLogbook.PROFILE_TELLO : profile,
                state, action, "", provenance);
        lines.add(line);
        // v47 THE SELF EAR, formalized: a lesson she taught
        // HERSELF (a drill, a debrief) is also her word in the
        // big sandbox — the fifth ear hears her own experience
        // land. Only a shelved lesson speaks; a gate refusal is
        // already stated in the line above and files nothing.
        if (line.contains("lesson shelved")) {
            com.aztlan.antigravity.data.council.CouncilSandbox.append(
                    workspaceRoot,
                    com.aztlan.antigravity.data.council.CouncilSandbox.SPEAKER_SELF,
                    com.aztlan.antigravity.data.council.CouncilChannels.SELF,
                    "debriefed herself into the logbook: " + state + " → " + action,
                    provenance);
        }
        return lines;
    }

    /** The curriculum line for one profile: its known command language, in words. */
    public String curriculumLine(String profile) {
        String safe = profile == null || profile.isEmpty()
                ? FlightLogbook.PROFILE_TELLO : profile;
        java.util.Set<String> actions = FlightLogbook.knownActions(safe);
        if (actions.isEmpty()) return "No curriculum is seeded for profile '" + safe + "'.";
        return "Curriculum (" + safe + ", from the drone's SDK documentation): "
                + String.join(", ", actions) + ".";
    }

    public File workspaceRoot() {
        return workspaceRoot;
    }

    // --- the environment ------------------------------------------------

    /** Keeps the newest twin snapshot (cheap; the build happens on request). */
    public void noteSnapshot(DollPayloads.TwinSnapshot snapshot) {
        if (snapshot != null) lastSnapshot = snapshot;
    }

    /**
     * Builds the environment from the last snapshot and reports it
     * in the twin's warning style.
     *
     * v43 — THE SINGLE-CALL CONTRACT: this is the one call behind
     * the shadow_build_environment tool (either brain may propose
     * it; the deterministic "build environment" door lands here
     * too). It returns a built environment or a stated fall —
     * never a half-built state: the candidate is built whole by
     * the pure builder first, and only a BUILT report replaces
     * {@link #lastEnvironment}; a fall keeps the last built copy
     * and says so.
     */
    public List<String> environmentReport(boolean renderAndShelve) {
        DollPayloads.TwinSnapshot snapshot = lastSnapshot;
        ShadowEnvironment.Report report;
        try {
            report = ShadowEnvironment.build(snapshot);
        } catch (Throwable error) {
            List<String> lines = new ArrayList<>();
            lines.add("Environment build: the builder failed ("
                    + (error.getMessage() == null
                            ? error.getClass().getSimpleName() : error.getMessage())
                    + ") — the Shadow keeps her last built environment, untouched.");
            return lines;
        }
        List<String> lines = new ArrayList<>(report.lines);
        if (ShadowEnvironment.isBuilt(report)) {
            lastEnvironment = report;
        } else if (lastEnvironment != null) {
            lines.add("The Shadow keeps her last built environment — this call "
                    + "changed nothing.");
        }
        if (renderAndShelve && ShadowEnvironment.isBuilt(report)) {
            List<String> shelved = renderAndShelve(
                    "shadow environment", "environment", report.scad, 0f, 1f, null,
                    GenerationProvenance.Source.UNKNOWN);
            lines.addAll(shelved);
        } else if (renderAndShelve) {
            lines.add("Environment build: nothing to render — the pin is not running.");
        }
        return lines;
    }

    // --- building ---------------------------------------------------------

    /**
     * Builds a named shape or composite with the Shadow's engine:
     * SCAD from her shape books, a real render through the bundled
     * OpenSCAD, and the shelf — past the self-check gates, exactly
     * as Tepeu's own builds are shelved.
     */
    public List<String> buildShape(String name, float heightMm) {
        return buildShape(name, heightMm, GenerationProvenance.Source.UNKNOWN);
    }

    /**
     * The same build, with its generation provenance (v43): the
     * source rides the boundary on the proposal (the ELM/EGM
     * toggle's name) and decides how the finished build may enter
     * the library — Teach's generations settle themselves through
     * curation; local and unknown work waits for Mar's press.
     */
    public List<String> buildShape(String name, float heightMm,
                                   GenerationProvenance.Source source) {
        List<String> lines = new ArrayList<>();
        String wanted = name == null ? "" : name.trim();
        if (wanted.isEmpty()) {
            lines.add("Shadow build: no shape was named — say what to build (sphere, cube, rocket, …).");
            return lines;
        }
        float height = heightMm > 0f ? heightMm : 40f;
        String scad;
        String title;
        String kind;
        float[] dims;
        PrimitiveShapes.Shape shape = PrimitiveShapes.match(wanted);
        if (shape != null) {
            scad = PrimitiveShapes.buildScad(shape, height, 1f);
            title = shape.id;
            kind = "shape";
            dims = PrimitiveShapes.dimensions(shape, height, 1f);
        } else {
            CompositeBuilds.Build build = CompositeBuilds.match(wanted);
            if (build == null) {
                lines.add("Shadow build: '" + wanted + "' is not on the Shadow's standard shelf — "
                        + "not a shape or composite she knows. Her shapes: "
                        + PrimitiveShapes.spokenList() + ".");
                return lines;
            }
            scad = CompositeBuilds.buildScad(build, height, 1f);
            title = build.id;
            kind = "composite";
            dims = CompositeBuilds.dimensions(build, height, 1f);
        }
        lines.add("Shadow build: " + title + " — SCAD written by the Shadow's geometry engine ("
                + Math.round(height) + " mm tall). Rendering…");
        lines.addAll(renderAndShelve(title, kind, scad, height, 1f, dims,
                source == null ? GenerationProvenance.Source.UNKNOWN : source));
        return lines;
    }

    /**
     * Renders SCAD to STL with the bundled engine and shelves the
     * result through the gated promotion. On a greenlit shelve the
     * build becomes the Save to Library candidate. Never throws.
     */
    private List<String> renderAndShelve(String title, String kind, String scad,
                                         float heightMm, float widthScale, float[] dims,
                                         GenerationProvenance.Source source) {
        List<String> lines = new ArrayList<>();
        try {
            OpenScadRuntime runtime = scadRuntime();
            OpenScadRuntime.RenderResult result = runtime.render(scad, title);
            if (!result.success || result.stlFile == null) {
                lines.add("Shadow build: the render failed — "
                        + (result.error == null || result.error.isEmpty()
                                ? "the engine produced no STL" : result.error)
                        + ". Nothing was shelved.");
                return lines;
            }
            ProjectShelf.PromotionResult promotion = ProjectShelf.promoteChecked(
                    workspaceRoot, title, kind, "shadow build", heightMm, widthScale,
                    dims, scad, result.stlFile, System.currentTimeMillis());
            if (!promotion.ok) {
                lines.add("Shadow build: rendered, but " + promotion.failureNote);
                return lines;
            }
            long facets = SelfCheck.stlFacetCount(result.stlFile);
            LastBuild built = new LastBuild(title, kind, heightMm, widthScale, dims,
                    scad, result.stlFile, source);
            lastBuild = built;
            if (source == GenerationProvenance.Source.EGM) {
                // v43 THE APPRENTICESHIP: Teach's generation is
                // pre-trusted — save→curate runs NOW, on its own,
                // through the same gates, stamped as hers.
                LibraryModels.CurationResult curation = LibraryModels.curateGenerated(
                        workspaceRoot, title, kind, heightMm, widthScale, dims,
                        "shadow build", LibraryModels.MEASURED_UNKNOWN,
                        scad, result.stlFile, System.currentTimeMillis(),
                        GenerationProvenance.Stamp.geminiGeneration());
                built.librarySettledLine = curation.logLine;
                lines.add("Shadow build: " + title + " rendered and shelved — "
                        + LibraryModels.formatCount(facets)
                        + " triangles counted from the file. It is greenlit, and "
                        + "because Teach (Gemini) generated it, it ran save→curate "
                        + "on its own:");
                lines.add(curation.logLine);
            } else {
                lines.add("Shadow build: " + title + " rendered and shelved — "
                        + LibraryModels.formatCount(facets)
                        + " triangles counted from the file. It is greenlit: "
                        + "the Save to Library press can offer it to her library.");
            }
        } catch (Throwable error) {
            lines.add("Shadow build: the build step failed ("
                    + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())
                    + ") — the Shadow states it and builds nothing on top of it.");
        }
        return lines;
    }

    private synchronized OpenScadRuntime scadRuntime() {
        if (scadRuntime == null) scadRuntime = new OpenScadRuntime(appContext);
        return scadRuntime;
    }

    // --- the books ----------------------------------------------------------

    /** "What is a X": the dictionary answer, plus her verified-model citation when she holds one. */
    public List<String> defineWord(String word) {
        List<String> lines = new ArrayList<>();
        String wanted = word == null ? "" : word.trim();
        if (wanted.isEmpty()) {
            lines.add("Shadow library: no word was named.");
            return lines;
        }
        String answer = ReferenceDatabase.shared().defineAnswer(wanted);
        if (answer != null) {
            for (String line : answer.split("\n")) lines.add(line);
        } else {
            ReferenceLibrary.Entry curated = ReferenceLibrary.find(
                    ReferenceLibrary.dirIn(workspaceRoot), wanted);
            if (curated != null && curated.definition != null && !curated.definition.isEmpty()) {
                lines.add(wanted + " — " + curated.definition);
            } else {
                // v43 THE APPRENTICESHIP: the word is unknown to
                // her books — the LOOKING belongs to the master
                // now (TeachLookup): one Gemini call when the lane
                // is configured, distilled through the learn gate
                // and shelved for the local agent; the local
                // guarded fetch only when no key is saved.
                lines.add("Shadow library: '" + wanted + "' is not in the Shadow's books — "
                        + "not the bundled dictionary, not her learned library.");
                lines.addAll(teachLookup(wanted));
            }
        }
        LibraryModels.ModelRecord held = LibraryModels.referenceFor(workspaceRoot, wanted);
        String citation = LibraryModels.citationLine(held);
        if (citation != null && !citation.isEmpty()) lines.add(citation);
        return lines;
    }

    /** One apprenticeship lookup for an unknown word, seams wired by ShadowService. */
    private List<String> teachLookup(String wanted) {
        // v47 THE MUTE LAW: while the GEMINI ear is muted, Teach
        // files nothing — the lookup does not run at all, and the
        // pilot hears why in words.
        if (!geminiEarOpen()) {
            List<String> muted = new ArrayList<>();
            muted.add("Shadow library: the GEMINI ear is MUTED (Settings → COUNCIL) — "
                    + "Teach's lookups and filings are paused, so '" + wanted
                    + "' was not looked up and nothing was shelved.");
            return muted;
        }
        TeachCaller caller = teachCaller;
        java.util.function.BooleanSupplier configured = teachConfigured;
        boolean geminiConfigured = false;
        try {
            geminiConfigured = configured != null && configured.getAsBoolean();
        } catch (Throwable ignored) {
            // A seam that cannot answer reads as "not configured":
            // the local road runs and the log says which road ran.
        }
        TeachLookup.GeminiCaller gemini = null;
        if (caller != null) {
            gemini = word -> {
                TeachAnswer answer = caller.lookup(word);
                if (answer == null) {
                    return TeachLookup.GeminiOutcome.unavailable(
                            "the brain doll did not answer");
                }
                return answer.text != null
                        ? TeachLookup.GeminiOutcome.answered(answer.text)
                        : TeachLookup.GeminiOutcome.unavailable(answer.unavailableReason);
            };
        }
        TeachLookup.Result result = TeachLookup.run(
                workspaceRoot, wanted, ReferenceDatabase.shared(),
                geminiConfigured, gemini,
                (word, libraryDir) -> ReferenceFetcher.fetchEntryGuarded(word, libraryDir),
                System.currentTimeMillis());
        // v47: a shelved Teach answer is a word spoken on the
        // GEMINI ear — it enters the big sandbox as deliberation
        // too, wearing Teach's stamp, so the council surface can
        // show the pilot what Teach filed for her.
        if (result.shelved) {
            com.aztlan.antigravity.data.council.CouncilSandbox.append(
                    workspaceRoot, "Teach (Gemini)",
                    com.aztlan.antigravity.data.council.CouncilChannels.GEMINI,
                    "looked up '" + wanted + "' for the local agent and shelved it in her learned book",
                    com.aztlan.antigravity.data.council.CouncilChannels.provenanceFor(
                            com.aztlan.antigravity.data.council.CouncilChannels.GEMINI));
        }
        return result.lines;
    }

    /** The Save to Library press: her curation decides, and says why, with numbers. */
    public List<String> saveToLibrary() {
        List<String> lines = new ArrayList<>();
        LastBuild build = lastBuild;
        if (build == null) {
            lines.add("Save to Library: there is no greenlit build to offer yet — "
                    + "the Shadow keeps only builds that passed her self-check gates.");
            return lines;
        }
        if (build.source == GenerationProvenance.Source.EGM
                && build.librarySettledLine != null) {
            // v43: Teach's generation already ran save→curate on
            // its own — the press is for local work, and the log
            // says so instead of silently re-running it.
            lines.add("Save to Library: the last build was Teach's (Gemini) "
                    + "generation — it already settled itself under the "
                    + "apprenticeship, no press needed. " + build.librarySettledLine);
            return lines;
        }
        if (build.source == GenerationProvenance.Source.UNKNOWN) {
            lines.add("Save to Library: which brain generated the last build is "
                    + "unknown — the conservative road is Mar's press, so it enters "
                    + "(if it earns the place) as his verification.");
        }
        LibraryModels.CurationResult result = LibraryModels.curate(
                workspaceRoot, build.title, build.kind, build.heightMm, build.widthScale,
                build.dims, "shadow build", LibraryModels.MEASURED_UNKNOWN,
                build.scadText, build.stlFile, System.currentTimeMillis());
        lines.add(result.logLine);
        return lines;
    }

    /** Bundled / learned / shelved / verified — separate counts, the fleet's honesty rule. */
    public List<String> libraryStatus() {
        List<String> lines = new ArrayList<>();
        lines.add(ReferenceDatabase.shared().statusAnswer());
        lines.add(LibraryModels.statusSentence(workspaceRoot));
        List<ProjectShelf.ProjectRecord> shelf = ProjectShelf.list(workspaceRoot);
        lines.add("Project shelf: " + shelf.size() + " "
                + (shelf.size() == 1 ? "build" : "builds") + " shelved in the Shadow's workspace.");
        return lines;
    }

    /** The self-check: integrity read-back over every flat file the Shadow keeps. */
    public List<String> selfCheck() {
        List<String> lines = new ArrayList<>();
        try {
            List<String> learnedLines = readLines(LearnedLibrary.storeFile(workspaceRoot));
            List<String> shelfLines = readLines(ProjectShelf.indexFile(workspaceRoot));
            List<String> modelLines = readLines(LibraryModels.indexFile(workspaceRoot));
            SelfCheck.Report integrity = SelfCheck.fileIntegrityReport(learnedLines, shelfLines);
            for (String line : integrity.toText().split("\n")) lines.add(line);
            SelfCheck.Item models = SelfCheck.scanLibraryModelsIndex(modelLines);
            lines.add("Verified-models index: " + models.detail);
        } catch (Throwable error) {
            lines.add("Shadow self-check: the read-back failed ("
                    + (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())
                    + ") — stated, not hidden.");
        }
        return lines;
    }

    /** One gated Shadow tool, executed. The gate has already disposed it as Run. */
    public List<String> runTool(String toolId, org.json.JSONObject args, String pilotText) {
        return runTool(toolId, args, pilotText, "");
    }

    /**
     * The same, with the proposing brain's mode word (v43): the
     * ELM/EGM toggle's name as it rode the boundary — the
     * provenance key for any build the tool produces.
     */
    public List<String> runTool(String toolId, org.json.JSONObject args, String pilotText,
                                String brainMode) {
        List<String> lines = new ArrayList<>();
        if (toolId == null) {
            lines.add("Shadow: no tool was named.");
            return lines;
        }
        switch (toolId) {
            case "shadow_build_environment":
                return environmentReport(true);
            case "shadow_check_bubbles":
                return environmentReport(false);
            case "shadow_build_shape": {
                String name = args == null ? "" : args.optString("name", "");
                float height = 40f;
                if (args != null) {
                    double parsed = args.optDouble("height_mm", Double.NaN);
                    if (!Double.isNaN(parsed) && parsed > 0.0) height = (float) parsed;
                }
                return buildShape(name, height,
                        GenerationProvenance.fromModeWord(brainMode));
            }
            case "shadow_define_word":
                return defineWord(args == null ? "" : args.optString("word", ""));
            case "shadow_save_to_library":
                return saveToLibrary();
            case "shadow_library_status":
                return libraryStatus();
            case "shadow_self_check":
                return selfCheck();
            default:
                lines.add("Shadow: the tool '" + toolId + "' is not on the Shadow's shelf.");
                return lines;
        }
    }

    // --- v44: the work van's book + the memory bundle ---------------------

    /**
     * Records one run recipe in the book (the escort gateway's
     * delivery, via ShadowService's MSG_RECIPE_RECORD). The
     * recipe arrives as JSON; it is re-drafted through
     * RunRecipes' redaction law here too — the book never trusts
     * a payload to have scrubbed itself. Returns true when the
     * recipe was written (false = duplicate or a failed write).
     * Never throws.
     */
    public boolean recordRecipe(String recipeJson) {
        try {
            org.json.JSONObject json = new org.json.JSONObject(
                    recipeJson == null ? "{}" : recipeJson);
            RunRecipes.Recipe parsed = RunRecipes.Recipe.fromJson(json);
            List<String> steps = new ArrayList<>(parsed.steps);
            RunRecipes.Recipe recipe = RunRecipes.draft(
                    parsed.ts > 0 ? parsed.ts : System.currentTimeMillis(),
                    parsed.intent, parsed.inputs, steps,
                    RunRecipes.OUTCOME_ANSWERED.equals(parsed.outcome),
                    parsed.reason, parsed.pointer, parsed.provenance);
            return RunRecipes.append(workspaceRoot, recipe);
        } catch (Throwable error) {
            return false;
        }
    }

    /** "How did Teach do this": the recipe book answers, newest first. */
    public List<String> recipesReport(String query) {
        List<String> lines = new ArrayList<>();
        String wanted = query == null ? "" : query.trim();
        List<RunRecipes.Recipe> found = RunRecipes.lookup(workspaceRoot, wanted, 3);
        if (found.isEmpty()) {
            lines.add(wanted.isEmpty()
                    ? "Run recipes: the van's logbook is empty — no Gemini run has been escorted yet."
                    : "Run recipes: no escorted run matches '" + wanted
                            + "' — the van's logbook holds "
                            + RunRecipes.readAll(workspaceRoot).size() + " recipes.");
            return lines;
        }
        lines.add("How Teach did it — from the van's logbook ("
                + RunRecipes.readAll(workspaceRoot).size() + " recipes held):");
        for (RunRecipes.Recipe recipe : found) {
            lines.add(RunRecipes.describe(recipe));
        }
        return lines;
    }

    /**
     * Packs the memory bundle to the shared app-private path (the
     * main process's backup workers ship the file from there).
     * Returns stated lines: the bundle's size and the counts it
     * carries, or the failure in words. Never throws.
     */
    public List<String> buildMemoryBundle() {
        List<String> lines = new ArrayList<>();
        try {
            File target = com.aztlan.antigravity.data.backup.MemoryBundle.bundleFile(
                    appContext.getFilesDir());
            com.aztlan.antigravity.data.backup.MemoryBundle.PackResult result =
                    com.aztlan.antigravity.data.backup.MemoryBundle.pack(workspaceRoot, target);
            lines.add("Memory bundle packed: " + result.bytes + " bytes at backup/"
                    + target.getName() + " — " + result.counts.describe() + ".");
        } catch (Throwable error) {
            lines.add("Memory bundle: the pack failed ("
                    + (error.getMessage() == null
                            ? error.getClass().getSimpleName() : error.getMessage())
                    + ") — the books themselves are untouched.");
        }
        return lines;
    }

    /**
     * Restores the bundle standing at the shared path into the
     * book — EMPTY book only (MemoryBundle's law); a non-empty
     * book is refused in words and nothing lands. After a restore
     * the bundled dictionary reloads with the restored learned
     * store merged, the same load the constructor runs. Never
     * throws.
     */
    public List<String> restoreMemoryBundle() {
        List<String> lines = new ArrayList<>();
        try {
            File zip = com.aztlan.antigravity.data.backup.MemoryBundle.bundleFile(
                    appContext.getFilesDir());
            if (!zip.isFile()) {
                lines.add("Restore my book: no memory bundle is standing by — "
                        + "run a backup first, or let the automatic backup land one.");
                return lines;
            }
            com.aztlan.antigravity.data.backup.MemoryBundle.Counts counts =
                    com.aztlan.antigravity.data.backup.MemoryBundle.unpack(zip, workspaceRoot);
            lines.add("Book restored from the memory bundle: " + counts.describe()
                    + ". The restored files stand in her workspace now; she loads "
                    + "a book whole when the Shadow wakes, so the restored book is "
                    + "hers in full at the app's next start — offline, no re-teaching.");
        } catch (Throwable error) {
            lines.add("Restore my book: " + (error.getMessage() == null
                    ? "the restore failed" : error.getMessage()));
        }
        return lines;
    }

    private static List<String> readLines(File file) {
        List<String> lines = new ArrayList<>();
        if (file == null || !file.isFile()) return lines;
        try {
            lines.addAll(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
            // An unreadable index reads as empty; the scan states
            // what it found, and the absence is visible in counts.
        }
        return lines;
    }
}
