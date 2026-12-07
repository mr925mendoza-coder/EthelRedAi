package com.aztlan.antigravity.data.dolls;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The dolls' wire language (EthelRedAi v41): every payload that
 * crosses a process boundary inside the app — main ↔ :brain,
 * main ↔ :shadow — as one JSON string in a Messenger Bundle.
 *
 * The dolls speak her existing bridge language in spirit: small,
 * flat, self-describing messages; no shared mutable objects; the
 * receiving side re-validates everything (a payload is a proposal,
 * never a command channel — actuation still reaches the drone ONLY
 * through the main process's existing apply gate).
 *
 * Pure Java + org.json: JVM-unit-testable, and the same code runs
 * in every process of the app.
 */
public final class DollPayloads {

    private DollPayloads() { }

    // --- Messenger what-codes -------------------------------------------

    /** main → :brain — run one ELM generation pass (propose only). */
    public static final int MSG_ELM_GENERATE = 4101;
    /** :brain → main — the generation reply. */
    public static final int MSG_ELM_RESULT = 4102;
    /** main → :shadow — here is the twin's latest snapshot. */
    public static final int MSG_TWIN_SNAPSHOT = 4201;
    /** main → :shadow — build the environment report from the last snapshot. */
    public static final int MSG_ENV_REPORT = 4202;
    /** main → :shadow — run one gated Shadow tool proposal. */
    public static final int MSG_SHADOW_TOOL = 4203;
    /** main → :shadow — define a word from the Shadow's books. */
    public static final int MSG_DEFINE = 4204;
    /** main → :shadow — the Save to Library press: curate the last build. */
    public static final int MSG_SAVE_LIBRARY = 4205;
    /** main → :shadow — library + doll status. */
    public static final int MSG_SHADOW_STATUS = 4206;
    /** main → :shadow — the self-check (integrity read-back). */
    public static final int MSG_SELF_CHECK = 4207;
    /** :shadow → main — the generic reply (lines + ok flag). */
    public static final int MSG_SHADOW_RESULT = 4208;
    /** v44: main (or :brain, via the escort gateway) → :shadow: record one run recipe in the book. Fire-and-forget; the reply's bookChanged flag still rides back when a reply is owed. */
    public static final int MSG_RECIPE_RECORD = 4209;
    /** v44: main → :shadow: "how did Teach do this" — the recipe lookup. ShadowRequest.word carries the query. */
    public static final int MSG_RECIPES = 4210;
    /** v44: main → :shadow: pack the memory bundle to the shared app-private path (the Shadow owns the books; main's workers ship the file). */
    public static final int MSG_BUILD_BUNDLE = 4211;
    /** v44: main → :shadow: restore the bundle standing at the shared path into the book — EMPTY book only, refused in words otherwise. */
    public static final int MSG_RESTORE_BOOK = 4212;
    /** v44: main → :brain: a main-process Gemini surface (the Ai Super Vision provider) reports its run to the ONE escort gateway in the doll. KEY_JSON carries the recipe-draft JSON. */
    public static final int MSG_ESCORT_RECORD = 4103;
    /** v46: main → :shadow: the pilot's LOGBOOK — ShadowRequest.word carries the profile for a report; a request whose state+action fields are set is a drill/debrief LESSON for the learn gate (the reply's bookChanged flag rides back on an append). */
    public static final int MSG_LOGBOOK = 4213;

    /** Bundle key the JSON payload rides under. */
    public static final String KEY_JSON = "doll_json";
    /** Bundle key for the request id (echoed in the reply). */
    public static final String KEY_REQUEST_ID = "doll_request_id";

    // --- the twin snapshot ------------------------------------------------

    /**
     * Everything the Shadow's environment builder may know about the
     * twin, as plain data — composed in the main process from
     * DroneTwin's published state (the twin itself stays in main:
     * its tick is fed synchronously by telemetry and the dashboard,
     * and IPC latency has no place inside that loop).
     */
    public static final class TwinSnapshot {
        public boolean active;
        public double pinLat;
        public double pinLon;
        public double sigmaM;
        public double headingDeg;
        /** The pin's start = the phone's GPS at takeoff: her bubble's centre. */
        public double phoneLat;
        public double phoneLon;
        /** The planned circle the twin already warns against (RouteDisc signal radius); 0 = none set. */
        public double fenceRadiusM;
        public double windSpeedMps;
        public double windFromDeg;
        public double distFromStartM;
        public boolean breach;
        public long updatedAtMs;
        /** Optional terrain: a height grid riding along (null = the twin holds none). */
        public HeightGrid grid;
        /** Optional obstacles in the grid's local frame (may be empty). */
        public final List<Obstacle> obstacles = new ArrayList<>();

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("active", active);
            json.put("pinLat", pinLat);
            json.put("pinLon", pinLon);
            json.put("sigmaM", sigmaM);
            json.put("headingDeg", headingDeg);
            json.put("phoneLat", phoneLat);
            json.put("phoneLon", phoneLon);
            json.put("fenceRadiusM", fenceRadiusM);
            json.put("windSpeedMps", windSpeedMps);
            json.put("windFromDeg", windFromDeg);
            json.put("distFromStartM", distFromStartM);
            json.put("breach", breach);
            json.put("updatedAtMs", updatedAtMs);
            if (grid != null) json.put("grid", grid.toJson());
            JSONArray obs = new JSONArray();
            for (Obstacle obstacle : obstacles) obs.put(obstacle.toJson());
            json.put("obstacles", obs);
            return json;
        }

        public static TwinSnapshot fromJson(JSONObject json) {
            TwinSnapshot snapshot = new TwinSnapshot();
            if (json == null) return snapshot;
            snapshot.active = json.optBoolean("active", false);
            snapshot.pinLat = json.optDouble("pinLat", 0.0);
            snapshot.pinLon = json.optDouble("pinLon", 0.0);
            snapshot.sigmaM = json.optDouble("sigmaM", 0.0);
            snapshot.headingDeg = json.optDouble("headingDeg", 0.0);
            snapshot.phoneLat = json.optDouble("phoneLat", 0.0);
            snapshot.phoneLon = json.optDouble("phoneLon", 0.0);
            snapshot.fenceRadiusM = json.optDouble("fenceRadiusM", 0.0);
            snapshot.windSpeedMps = json.optDouble("windSpeedMps", 0.0);
            snapshot.windFromDeg = json.optDouble("windFromDeg", 0.0);
            snapshot.distFromStartM = json.optDouble("distFromStartM", 0.0);
            snapshot.breach = json.optBoolean("breach", false);
            snapshot.updatedAtMs = json.optLong("updatedAtMs", 0L);
            JSONObject gridJson = json.optJSONObject("grid");
            if (gridJson != null) snapshot.grid = HeightGrid.fromJson(gridJson);
            JSONArray obs = json.optJSONArray("obstacles");
            if (obs != null) {
                for (int i = 0; i < obs.length(); i++) {
                    JSONObject one = obs.optJSONObject(i);
                    if (one != null) snapshot.obstacles.add(Obstacle.fromJson(one));
                }
            }
            return snapshot;
        }
    }

    /** A regular height grid, row 0 = northern edge (DemGrid's own convention). */
    public static final class HeightGrid {
        public int rows;
        public int cols;
        public double cellSizeM;
        public double[] heights;

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("rows", rows);
            json.put("cols", cols);
            json.put("cellSizeM", cellSizeM);
            JSONArray data = new JSONArray();
            if (heights != null) {
                for (double height : heights) data.put(height);
            }
            json.put("heights", data);
            return json;
        }

        public static HeightGrid fromJson(JSONObject json) {
            HeightGrid grid = new HeightGrid();
            grid.rows = json.optInt("rows", 0);
            grid.cols = json.optInt("cols", 0);
            grid.cellSizeM = json.optDouble("cellSizeM", 0.0);
            JSONArray data = json.optJSONArray("heights");
            if (data != null && grid.rows > 0 && grid.cols > 0
                    && data.length() == grid.rows * grid.cols) {
                grid.heights = new double[data.length()];
                for (int i = 0; i < data.length(); i++) {
                    grid.heights[i] = data.optDouble(i, 0.0);
                }
            } else {
                // A malformed grid is no grid: the builder states the
                // absence honestly instead of building on bad data.
                grid.rows = 0;
                grid.cols = 0;
                grid.heights = null;
            }
            return grid;
        }

        public boolean usable() {
            return rows >= 2 && cols >= 2 && cellSizeM > 0.0
                    && heights != null && heights.length == rows * cols;
        }
    }

    /** One obstacle box in the height grid's local frame (metres east/north of the grid origin, top height above the grid datum). */
    public static final class Obstacle {
        public String name = "";
        public double centerEastM;
        public double centerNorthM;
        public double sizeEastM;
        public double sizeNorthM;
        public double topM;

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("name", name == null ? "" : name);
            json.put("centerEastM", centerEastM);
            json.put("centerNorthM", centerNorthM);
            json.put("sizeEastM", sizeEastM);
            json.put("sizeNorthM", sizeNorthM);
            json.put("topM", topM);
            return json;
        }

        public static Obstacle fromJson(JSONObject json) {
            Obstacle obstacle = new Obstacle();
            obstacle.name = json.optString("name", "");
            obstacle.centerEastM = json.optDouble("centerEastM", 0.0);
            obstacle.centerNorthM = json.optDouble("centerNorthM", 0.0);
            obstacle.sizeEastM = json.optDouble("sizeEastM", 0.0);
            obstacle.sizeNorthM = json.optDouble("sizeNorthM", 0.0);
            obstacle.topM = json.optDouble("topM", 0.0);
            return obstacle;
        }
    }

    // --- the ELM generation pass ------------------------------------------

    /** main → :brain: the pilot's words + the composed talk prompt. */
    public static final class ElmRequest {
        /** "dispatch" / "talk" (ELM, v40's two passes) or "egm_dispatch" / "egm_talk" (EGM, v42 — Gemini generation in the same doll). The passes stay separate across the boundary so a dispatched turn never pays for a talk generation it will not use. */
        public String phase = "dispatch";
        public String command = "";
        public String talkPrompt = "";
        /**
         * v46 — THE DRAWER LAW: the Gemini key rides this payload.
         * Through v45 the doll read the key from its own
         * construction of the encrypted Settings store — one of
         * three process-local copies of a single-process store,
         * which is why a freshly saved key was invisible to the
         * doll until a force-stop (Mar's field diagnosis,
         * 2026-12-06). From v46 the MAIN process — the drawer's
         * one owner — reads the key and hands it here, per call;
         * the doll uses it for this pass and discards it. It is
         * never stored in the doll, never logged, and the reply
         * never carries it back.
         */
        public String geminiKey = "";
        /**
         * v46: the flight-manual CONTRACT the main process
         * composed for a dispatch pass (FlightContract: role &
         * authority, telemetry snapshot, vocabulary, safety rules,
         * a logbook slice). BrainPrompts folds it into the one
         * dispatcher prompt; empty = no contract rides.
         */
        public String contract = "";
        /**
         * v44: for the EGM vision phase only — one camera/screen
         * still as base64 JPEG, riding to the doll so the look's
         * Gemini call happens inside the escort gateway like every
         * other Gemini call. A still, never a stream; the vision
         * budget in the main process still decides whether a look
         * may happen at all.
         */
        public String imageBase64 = "";
        /** v44: for the vision phase — the eye's name rides in talkPrompt; this flag is the READ-aloud variant. */
        public boolean visionDetailed = false;

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("phase", phase == null ? "dispatch" : phase);
            json.put("command", command == null ? "" : command);
            json.put("talkPrompt", talkPrompt == null ? "" : talkPrompt);
            json.put("geminiKey", geminiKey == null ? "" : geminiKey);
            json.put("contract", contract == null ? "" : contract);
            json.put("imageBase64", imageBase64 == null ? "" : imageBase64);
            json.put("visionDetailed", visionDetailed);
            return json;
        }

        public static ElmRequest fromJson(JSONObject json) {
            ElmRequest request = new ElmRequest();
            if (json == null) return request;
            request.phase = json.optString("phase", "dispatch");
            request.command = json.optString("command", "");
            request.talkPrompt = json.optString("talkPrompt", "");
            request.geminiKey = json.optString("geminiKey", "");
            request.contract = json.optString("contract", "");
            request.imageBase64 = json.optString("imageBase64", "");
            request.visionDetailed = json.optBoolean("visionDetailed", false);
            return request;
        }
    }

    /**
     * :brain → main: the generation halves ONLY. Parsing, gating and
     * execution stay in the main process (the brain proposes across
     * the boundary; the flight process's gate disposes, exactly as
     * in v40 — the boundary changes where the words are generated,
     * never who disposes).
     */
    public static final class ElmReply {
        /** The dispatcher's raw output (function calls and/or prose). */
        public String dispatcherRaw = "";
        /** The talker's prose, when the talk pass produced any. */
        public String talkerText = "";
        /** The dispatcher's plain words when it emitted no calls. */
        public String dispatcherProse = "";
        /** First generation error, stated (never swallowed). */
        public String errorNote = "";
        /** The dead-man switch is latched: no local brain ran. */
        public boolean guardDisabled;
        /** No brain model was available in the :brain process. */
        public boolean noBrain;
        /** EGM only (v42): why Gemini could not answer, in words — main delivers it as the explicit UNAVAILABLE statement. Empty when Gemini answered or the pass was ELM. */
        public String unavailableReason = "";

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("dispatcherRaw", dispatcherRaw == null ? "" : dispatcherRaw);
            json.put("talkerText", talkerText == null ? "" : talkerText);
            json.put("dispatcherProse", dispatcherProse == null ? "" : dispatcherProse);
            json.put("errorNote", errorNote == null ? "" : errorNote);
            json.put("guardDisabled", guardDisabled);
            json.put("noBrain", noBrain);
            json.put("unavailableReason", unavailableReason == null ? "" : unavailableReason);
            return json;
        }

        public static ElmReply fromJson(JSONObject json) {
            ElmReply reply = new ElmReply();
            if (json == null) return reply;
            reply.dispatcherRaw = json.optString("dispatcherRaw", "");
            reply.talkerText = json.optString("talkerText", "");
            reply.dispatcherProse = json.optString("dispatcherProse", "");
            reply.errorNote = json.optString("errorNote", "");
            reply.guardDisabled = json.optBoolean("guardDisabled", false);
            reply.noBrain = json.optBoolean("noBrain", false);
            reply.unavailableReason = json.optString("unavailableReason", "");
            return reply;
        }
    }

    // --- the Shadow channel -------------------------------------------------

    /** main → :shadow: one request. */
    public static final class ShadowRequest {
        /** One of the MSG_ codes this payload answers to (kept in the payload so a reply can be matched even if messages cross). */
        public int kind;
        /** For MSG_SHADOW_TOOL: the proposed function name, exactly as the brain emitted it. */
        public String toolName = "";
        /** For MSG_SHADOW_TOOL: the call's arguments as a JSON object string. */
        public String argsJson = "{}";
        /** The pilot's original words (the gate's emergency discipline reads them). */
        public String pilotText = "";
        /** For MSG_DEFINE: the word. */
        public String word = "";
        /**
         * v43: the ELM/EGM toggle's name ("ELM" / "EGM") at the
         * moment the proposal was made — the provenance key for
         * the library's apprenticeship rule (which brain generated
         * the build decides how it may enter the library). It is a
         * label, never a route: the buttons law is untouched, and
         * an absent/unknown value takes the conservative press
         * path in the Shadow.
         */
        public String brainMode = "";
        /** v44: for MSG_RECIPE_RECORD: one run recipe as a JSON object string (RunRecipes.Recipe's shape). */
        public String recipeJson = "";
        /**
         * v46 — THE DRAWER LAW, the Shadow's side: the Gemini key
         * for a Teach lookup rides the request that asks for it,
         * handed over by the main process (the drawer's one
         * owner). The Shadow passes it to the :brain doll on the
         * lookup's ElmRequest and keeps no copy. Through v45 the
         * Shadow read the drawer itself to learn whether a key
         * existed — the third construction of the store.
         */
        public String geminiKey = "";
        /**
         * v46: for MSG_LOGBOOK lessons — the (state → action) pair
         * a drill or debrief teaches, with its provenance in
         * brainMode's neighbour field {@link #word} carrying the
         * profile. Empty state = a report request, not a lesson.
         */
        public String logbookState = "";
        public String logbookAction = "";
        public String logbookProvenance = "";
        /**
         * v47 — THE COUNCIL SNAPSHOT: the five ears' mute flags +
         * availability (CouncilState JSON), read by the MAIN
         * process (the drawer's one owner) and stamped onto every
         * request at the Dolls choke points — the same road the
         * Gemini key rides. The Shadow reads the snapshot to know
         * whether the GEMINI ear is open before Teach files
         * anything; the doll never opens the drawer.
         */
        public String councilJson = "";
        /** For MSG_TWIN_SNAPSHOT: the snapshot. */
        public TwinSnapshot snapshot;

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("kind", kind);
            json.put("toolName", toolName == null ? "" : toolName);
            json.put("argsJson", argsJson == null ? "{}" : argsJson);
            json.put("pilotText", pilotText == null ? "" : pilotText);
            json.put("word", word == null ? "" : word);
            json.put("brainMode", brainMode == null ? "" : brainMode);
            json.put("recipeJson", recipeJson == null ? "" : recipeJson);
            json.put("geminiKey", geminiKey == null ? "" : geminiKey);
            json.put("logbookState", logbookState == null ? "" : logbookState);
            json.put("logbookAction", logbookAction == null ? "" : logbookAction);
            json.put("logbookProvenance", logbookProvenance == null ? "" : logbookProvenance);
            json.put("councilJson", councilJson == null ? "" : councilJson);
            if (snapshot != null) json.put("snapshot", snapshot.toJson());
            return json;
        }

        public static ShadowRequest fromJson(JSONObject json) {
            ShadowRequest request = new ShadowRequest();
            if (json == null) return request;
            request.kind = json.optInt("kind", 0);
            request.toolName = json.optString("toolName", "");
            request.argsJson = json.optString("argsJson", "{}");
            request.pilotText = json.optString("pilotText", "");
            request.word = json.optString("word", "");
            request.brainMode = json.optString("brainMode", "");
            request.recipeJson = json.optString("recipeJson", "");
            request.geminiKey = json.optString("geminiKey", "");
            request.logbookState = json.optString("logbookState", "");
            request.logbookAction = json.optString("logbookAction", "");
            request.logbookProvenance = json.optString("logbookProvenance", "");
            request.councilJson = json.optString("councilJson", "");
            JSONObject snapshotJson = json.optJSONObject("snapshot");
            if (snapshotJson != null) request.snapshot = TwinSnapshot.fromJson(snapshotJson);
            return request;
        }
    }

    /** :shadow → main: lines she would say, plus an ok flag. */
    public static final class ShadowReply {
        public boolean ok;
        /**
         * v44: true when handling the request COMMITTED something
         * to the Shadow's books (a learned entry, a curated model,
         * a shelved build, a recipe). The main process reads it in
         * Dolls.awaitShadow and enqueues the debounced memory-bundle
         * backup — the gate-commit trigger, carried on the existing
         * payload discipline instead of a new channel.
         */
        public boolean bookChanged;
        public final List<String> lines = new ArrayList<>();

        public JSONObject toJson() throws Exception {
            JSONObject json = new JSONObject();
            json.put("ok", ok);
            json.put("bookChanged", bookChanged);
            JSONArray array = new JSONArray();
            for (String line : lines) array.put(line == null ? "" : line);
            json.put("lines", array);
            return json;
        }

        public static ShadowReply fromJson(JSONObject json) {
            ShadowReply reply = new ShadowReply();
            if (json == null) return reply;
            reply.ok = json.optBoolean("ok", false);
            reply.bookChanged = json.optBoolean("bookChanged", false);
            JSONArray array = json.optJSONArray("lines");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    reply.lines.add(array.optString(i, ""));
                }
            }
            return reply;
        }

        /** The reply as one deliverable block of text. */
        public String joined() {
            StringBuilder out = new StringBuilder();
            for (String line : lines) {
                if (out.length() > 0) out.append('\n');
                out.append(line);
            }
            return out.toString();
        }
    }
}
