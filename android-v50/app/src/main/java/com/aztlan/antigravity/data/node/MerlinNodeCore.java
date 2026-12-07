package com.aztlan.antigravity.data.node;

import com.aztlan.antigravity.data.brain.CallRouter;
import com.aztlan.antigravity.data.brain.FlightToolGate;
import com.aztlan.antigravity.data.brain.FunctionCallBridge;
import com.aztlan.antigravity.data.shadow.ShadowToolShelf;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The MERLIN NODE's core (EthelRedAi v46 — Mar's order,
 * 2026-12-06): Merlin's door into Ethel Red.
 *
 * THE DESIGN (Mar's): all of Ethel Red also lives in a web app
 * Merlin can operate; Merlin enters through this node and takes
 * the controllers through the web app; the app executes on its
 * side through the existing bridge/gate. The node is a
 * COMMAND-AND-COORDINATION channel only:
 *
 *   - DISCRETE commands in the closed vocabulary (her flight
 *     shelf + the Shadow's shelf — the same words an ELM/EGM
 *     dispatch may propose), each routed through the SAME
 *     disposal discipline as a brain turn: CallRouter →
 *     FlightToolGate → the one apply door. The gate still
 *     disposes; the node proposes, exactly like a brain.
 *   - STATE SUMMARIES flow back out on a heartbeat (mode, link
 *     state, battery, last gate outcomes). No camera frames, no
 *     telemetry firehose.
 *   - RAW STICK STREAMS ARE REFUSED, in this parser, by shape:
 *     any document typed as a stick/stream frame, or carrying
 *     stick axes anywhere in it, is rejected before routing.
 *     Sticks and the fast flight loop stay LOCAL on the phones;
 *     they never ride the internet. The bench pins this.
 *
 * THE SEAT (Mar's MLM order, 2026-12-06 20:15 PST): node
 * commands are the selected agent's output ONLY when MLM is the
 * selected seat. In ELM/EGM the node hears the refusal in words;
 * in MLM with the node off, the seat states its unavailability —
 * ELM/EGM are never substituted for Merlin.
 *
 * Every accepted command and every outcome carries the
 * provenance stamp {@link #PROVENANCE} ("merlin_node") and the
 * agent label {@link #AGENT_LABEL} ("MLM").
 *
 * Pure Java + org.json + the pure brain/bridge decision objects:
 * JVM-unit-testable. The Android transport (Firebase Storage
 * documents) lives in MerlinNode and calls only this core.
 */
public final class MerlinNodeCore {

    /** The provenance stamp on every node command and outcome. */
    public static final String PROVENANCE = "merlin_node";

    /** The agent label node output carries — the MLM seat. */
    public static final String AGENT_LABEL = "MLM";

    /** The only document type the node accepts. */
    public static final String TYPE_COMMAND = "command";

    /** Document types (and shapes) the node refuses on sight. */
    private static final String[] STICK_TYPES = {"sticks", "stick", "stick_stream", "stream", "axes"};

    /** Keys that mark a document as a stick frame wherever they appear. */
    private static final String[] STICK_KEYS = {"lr", "fb", "ud", "yaw", "axes", "sticks"};

    private MerlinNodeCore() {}

    // --- parsing ------------------------------------------------------------

    /** The outcome of parsing one inbox document. */
    public static final class Parsed {
        public enum Kind { COMMAND, REJECTED, STICKS_REJECTED }

        public final Kind kind;
        /** For COMMAND: the parsed call (name + args + resolved tool). */
        public final FunctionCallBridge.Call call;
        /** For COMMAND: the document's id (dedupe + the result's address). */
        public final String id;
        /** For COMMAND: the operator's stated words, when the document carries them (the gate's emergency discipline reads them). */
        public final String words;
        /** For rejections: the refusal, in words. */
        public final String reason;

        private Parsed(Kind kind, FunctionCallBridge.Call call, String id,
                       String words, String reason) {
            this.kind = kind;
            this.call = call;
            this.id = id;
            this.words = words;
            this.reason = reason;
        }

        static Parsed command(FunctionCallBridge.Call call, String id, String words) {
            return new Parsed(Kind.COMMAND, call, id, words, "");
        }

        static Parsed rejected(String reason) {
            return new Parsed(Kind.REJECTED, null, "", "", reason);
        }

        static Parsed sticksRejected(String reason) {
            return new Parsed(Kind.STICKS_REJECTED, null, "", "", reason);
        }
    }

    /**
     * Parses one command document. The document's shape:
     * {"id": "...", "type": "command", "name": "takeoff",
     *  "args": {...}, "words": "the operator's stated words",
     *  "provenance": "merlin_node", "ts": ...}
     * Anything else — a stick frame, an unknown name, a malformed
     * document — is a stated rejection, never a guess.
     */
    public static Parsed parseCommand(String jsonText) {
        JSONObject doc;
        try {
            doc = new JSONObject(jsonText == null ? "" : jsonText);
        } catch (Throwable error) {
            return Parsed.rejected("merlin node: the document is not JSON — nothing was routed");
        }
        String type = doc.optString("type", "");
        for (String stickType : STICK_TYPES) {
            if (stickType.equals(type)) {
                return Parsed.sticksRejected(stickRefusal());
            }
        }
        if (carriesSticks(doc) || carriesSticks(doc.optJSONObject("args"))) {
            return Parsed.sticksRejected(stickRefusal());
        }
        if (!TYPE_COMMAND.equals(type)) {
            return Parsed.rejected("merlin node: document type '" + type
                    + "' is not '" + TYPE_COMMAND + "' — nothing was routed");
        }
        String name = doc.optString("name", "").trim();
        if (name.isEmpty()) {
            return Parsed.rejected("merlin node: the command names no tool — nothing was routed");
        }
        if (FunctionCallBridge.INSTANCE.resolveToolId(name) == null
                && ShadowToolShelf.resolve(name) == null) {
            return Parsed.rejected("merlin node: '" + name + "' is not in the closed "
                    + "vocabulary — not on her flight shelf and not on the Shadow's. "
                    + "Nothing was routed");
        }
        Map<String, String> args = new LinkedHashMap<>();
        JSONObject argsJson = doc.optJSONObject("args");
        if (argsJson != null) {
            JSONArray names = argsJson.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String key = names.optString(i, "");
                    if (!key.isEmpty()) args.put(key, argsJson.optString(key, ""));
                }
            }
        }
        FunctionCallBridge.Call call = new FunctionCallBridge.Call(
                name, args, FunctionCallBridge.INSTANCE.resolveToolId(name));
        return Parsed.command(call, doc.optString("id", ""), doc.optString("words", ""));
    }

    /** The stick refusal — one wording, pinned on the bench. */
    public static String stickRefusal() {
        return "merlin node: stick streams are refused — sticks and the fast flight "
                + "loop stay local on the phones and never ride the internet. "
                + "Send discrete commands in the closed vocabulary instead.";
    }

    private static boolean carriesSticks(JSONObject object) {
        if (object == null) return false;
        for (String key : STICK_KEYS) {
            if (object.has(key)) return true;
        }
        return false;
    }

    /** True when [id] was not in [seenIds] (and records it). Empty ids are never fresh twice in a row — they are always processed once and not deduped. */
    public static boolean isFresh(String id, List<String> seenIds) {
        if (id == null || id.isEmpty()) return true;
        if (seenIds.contains(id)) return false;
        seenIds.add(id);
        while (seenIds.size() > 200) seenIds.remove(0);
        return true;
    }

    // --- the seat -------------------------------------------------------------

    /** The seat verdict for a node command arriving right now. */
    public static final class Seat {
        public final boolean live;
        /** When not live: the stated refusal/unavailability. */
        public final String statement;

        Seat(boolean live, String statement) {
            this.live = live;
            this.statement = statement;
        }
    }

    /**
     * May a node command be treated as the selected agent's
     * output right now? Only in the MLM seat, with the node
     * enabled and connected. Every other state is a statement,
     * never a substitution.
     */
    public static Seat seatVerdict(String agentMode, boolean nodeEnabled, boolean nodeConnected) {
        if (!AGENT_LABEL.equals(agentMode)) {
            return new Seat(false,
                    "merlin node: the agent seat is " + (agentMode == null ? "unset" : agentMode)
                            + ", not MLM — node commands are not the selected agent's output. "
                            + "Select MLM in Settings → AGENT to put Merlin in the seat.");
        }
        if (!nodeEnabled) {
            return new Seat(false,
                    "MLM is unavailable: the Merlin Node is off. Enable it with the "
                            + "MERLIN NODE switch in Settings → LINK. Merlin's seat is not "
                            + "filled by ELM or EGM — no local brain is substituted.");
        }
        if (!nodeConnected) {
            return new Seat(false,
                    "MLM is unavailable: the Merlin Node is enabled but not connected — "
                            + "the Firebase card in Settings → BACKUP feeds it, and the "
                            + "channel needs a network. No local brain is substituted.");
        }
        return new Seat(true, "");
    }

    // --- routing ----------------------------------------------------------------

    /** The routed outcome of one accepted command, before execution. */
    public static final class Routed {
        public enum Lane { FLIGHT, SHADOW, UNKNOWN }

        public final Lane lane;
        /** For FLIGHT: the gate's decision (Run* executes; Refuse is stated). */
        public final FlightToolGate.Decision decision;
        /** For SHADOW: the call's args as a JSON object string. */
        public final String argsJson;

        Routed(Lane lane, FlightToolGate.Decision decision, String argsJson) {
            this.lane = lane;
            this.decision = decision;
            this.argsJson = argsJson;
        }
    }

    /**
     * Routes one accepted call through the SAME discipline as a
     * brain turn: CallRouter picks the lane; the flight lane is
     * disposed by FlightToolGate (the gate still disposes — a Run
     * decision is executed by the caller through FlightToolExec,
     * the one apply door; a Refuse is stated verbatim).
     */
    public static Routed route(FunctionCallBridge.Call call, String operatorWords) {
        CallRouter.Route route = CallRouter.INSTANCE.route(call);
        switch (route) {
            case FLIGHT:
                return new Routed(Routed.Lane.FLIGHT,
                        FlightToolGate.INSTANCE.decide(call, operatorWords), "");
            case SHADOW:
                return new Routed(Routed.Lane.SHADOW, null,
                        CallRouter.INSTANCE.argsJson(call));
            default:
                return new Routed(Routed.Lane.UNKNOWN, null, "");
        }
    }

    // --- documents out -----------------------------------------------------------

    /** The heartbeat state document (a summary — never a firehose). */
    public static String stateJson(String nodeId, String agentMode, boolean nodeEnabled,
                                   String place, boolean linkedOut, boolean commanderLinked,
                                   int batteryPercent, List<String> lastOutcomes,
                                   long nowMs) {
        JSONObject json = new JSONObject();
        try {
            json.put("node", nodeId == null ? "" : nodeId);
            json.put("agent", agentMode == null ? "" : agentMode);
            json.put("nodeEnabled", nodeEnabled);
            json.put("place", place == null ? "" : place);
            json.put("linkedOut", linkedOut);
            json.put("commanderLinked", commanderLinked);
            json.put("batteryPercent", batteryPercent);
            json.put("provenance", PROVENANCE);
            json.put("ts", nowMs);
            JSONArray outcomes = new JSONArray();
            if (lastOutcomes != null) {
                for (String line : lastOutcomes) outcomes.put(line == null ? "" : line);
            }
            json.put("lastOutcomes", outcomes);
        } catch (Throwable ignored) {
            // org.json puts of non-null keys do not fail here.
        }
        return json.toString();
    }

    /**
     * v47 — THE FLIPPED WRAPPER's state document: the v46
     * heartbeat PLUS the full surface the wrapper hosts — the
     * five ears (the council snapshot, verbatim JSON), the big
     * sandbox's tail (read-only lines), and the backup's last-run
     * line. The wrapper renders exactly what this document
     * carries; it holds no state of its own about the app.
     * [councilJson] is a CouncilState document (its "ears" object
     * is embedded as-is); [sandboxTail] is display lines, newest
     * last. Nulls ride as empty — the surface states absence,
     * never invents presence.
     */
    public static String stateJson(String nodeId, String agentMode, boolean nodeEnabled,
                                   String place, boolean linkedOut, boolean commanderLinked,
                                   int batteryPercent, List<String> lastOutcomes,
                                   String councilJson, List<String> sandboxTail,
                                   String backupLine, long nowMs) {
        JSONObject json;
        try {
            json = new JSONObject(stateJson(nodeId, agentMode, nodeEnabled, place,
                    linkedOut, commanderLinked, batteryPercent, lastOutcomes, nowMs));
            JSONObject council = null;
            if (councilJson != null && !councilJson.trim().isEmpty()) {
                try {
                    council = new JSONObject(councilJson);
                } catch (Throwable ignored) {
                    council = null;
                }
            }
            json.put("council", council == null ? new JSONObject() : council);
            JSONArray tail = new JSONArray();
            if (sandboxTail != null) {
                for (String line : sandboxTail) tail.put(line == null ? "" : line);
            }
            json.put("sandboxTail", tail);
            json.put("backup", backupLine == null ? "" : backupLine);
            json.put("surface", "v47");
        } catch (Throwable ignored) {
            // org.json puts of non-null keys do not fail here; a
            // torn surface degrades to the v46 heartbeat's shape,
            // which the wrapper still renders.
            return stateJson(nodeId, agentMode, nodeEnabled, place, linkedOut,
                    commanderLinked, batteryPercent, lastOutcomes, nowMs);
        }
        return json.toString();
    }

    /** The result document for one command id. */
    public static String resultJson(String id, boolean ok, List<String> lines, long nowMs) {
        JSONObject json = new JSONObject();
        try {
            json.put("id", id == null ? "" : id);
            json.put("ok", ok);
            json.put("agent", AGENT_LABEL);
            json.put("provenance", PROVENANCE);
            json.put("ts", nowMs);
            JSONArray array = new JSONArray();
            if (lines != null) {
                for (String line : lines) array.put(line == null ? "" : line);
            }
            json.put("lines", array);
        } catch (Throwable ignored) {
            // org.json puts of non-null keys do not fail here.
        }
        return json.toString();
    }

    /** Convenience: a mutable copy of a list, for callers building outcome rings. */
    public static List<String> copyOf(List<String> lines) {
        return lines == null ? new ArrayList<>() : new ArrayList<>(lines);
    }
}
