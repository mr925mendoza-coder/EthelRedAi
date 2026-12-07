package com.aztlan.antigravity.data.council;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A snapshot of the council's state (EthelRedAi v47): for each
 * of the five channels — is its ear OPEN (not muted), and what
 * is its availability, in words.
 *
 * This is the shape that crosses boundaries:
 *   - main → :shadow, on the ShadowRequest (councilJson), the
 *     same road the Gemini key rides — the doll never opens the
 *     drawer, it reads the snapshot main handed it;
 *   - main → the world, inside the Merlin Node's state document
 *     (the wrapper's council surface reads it).
 *
 * Availability is a STATED line, never a guess: the base
 * channels (MIRIL / RESIDENT) read UNAVAILABLE until a document
 * from the base has actually arrived on their ear; the node
 * channel reads its live connection state; GEMINI reads whether
 * Teach's lane is configured; SELF is always present (her log
 * is her own).
 *
 * Pure Java + org.json: JVM-unit-testable.
 */
public final class CouncilState {

    /** Availability words (the surfaces show them verbatim). */
    public static final String AVAILABLE = "available";
    public static final String UNAVAILABLE = "unavailable";
    public static final String MUTED = "muted";

    private final Map<String, Boolean> enabled = new LinkedHashMap<>();
    private final Map<String, String> availability = new LinkedHashMap<>();
    private final Map<String, String> notes = new LinkedHashMap<>();

    public CouncilState() {
        for (String channel : CouncilChannels.ALL) {
            enabled.put(channel, Boolean.TRUE);
            availability.put(channel, UNAVAILABLE);
            notes.put(channel, "");
        }
    }

    /** Ears are open by default; a channel is closed only by an explicit mute in the drawer. */
    public void setEnabled(String channel, boolean open) {
        if (CouncilChannels.known(channel)) enabled.put(channel, open);
    }

    public boolean isEnabled(String channel) {
        Boolean value = enabled.get(channel);
        return value == null || value;
    }

    /** Sets a channel's availability line (and an optional note). Muted wins on display. */
    public void setAvailability(String channel, String state, String note) {
        if (!CouncilChannels.known(channel)) return;
        availability.put(channel, state == null ? UNAVAILABLE : state);
        notes.put(channel, note == null ? "" : note);
    }

    /** The availability the surfaces show: a muted ear reads MUTED whatever lies beneath. */
    public String displayAvailability(String channel) {
        if (!isEnabled(channel)) return MUTED;
        String value = availability.get(channel);
        return value == null ? UNAVAILABLE : value;
    }

    public String note(String channel) {
        String value = notes.get(channel);
        return value == null ? "" : value;
    }

    /** One surface line for a channel: name, ear state, availability, note. */
    public String lineFor(String channel) {
        StringBuilder line = new StringBuilder();
        line.append(CouncilChannels.displayName(channel)).append(": ear ");
        line.append(isEnabled(channel) ? "open" : "MUTED");
        line.append(", ").append(displayAvailability(channel));
        String note = note(channel);
        if (!note.isEmpty()) line.append(" — ").append(note);
        return line.toString();
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            JSONObject ears = new JSONObject();
            for (String channel : CouncilChannels.ALL) {
                JSONObject ear = new JSONObject();
                ear.put("enabled", isEnabled(channel));
                ear.put("availability", displayAvailability(channel));
                ear.put("note", note(channel));
                ear.put("provenance", CouncilChannels.provenanceFor(channel));
                ears.put(channel, ear);
            }
            json.put("ears", ears);
        } catch (Throwable ignored) {
            // org.json puts of non-null keys do not fail here.
        }
        return json;
    }

    /** Parses a snapshot; anything unreadable reads as the default (all ears open, all unavailable). */
    public static CouncilState fromJson(String text) {
        CouncilState state = new CouncilState();
        if (text == null || text.trim().isEmpty()) return state;
        try {
            JSONObject ears = new JSONObject(text).optJSONObject("ears");
            if (ears == null) return state;
            for (String channel : CouncilChannels.ALL) {
                JSONObject ear = ears.optJSONObject(channel);
                if (ear == null) continue;
                state.setEnabled(channel, ear.optBoolean("enabled", true));
                state.setAvailability(channel,
                        ear.optString("availability", UNAVAILABLE),
                        ear.optString("note", ""));
            }
        } catch (Throwable ignored) {
            // A torn snapshot reads as the default state — stated
            // by the surfaces via the availability words.
        }
        return state;
    }
}
