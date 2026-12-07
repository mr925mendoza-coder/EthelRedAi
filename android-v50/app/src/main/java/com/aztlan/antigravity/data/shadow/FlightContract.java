package com.aztlan.antigravity.data.shadow;

import java.io.File;
import java.util.List;

/**
 * The flight-manual CONTRACT (EthelRedAi v46 — Mar's
 * pilot-training design): what actually rides in the
 * dispatcher's purse per call, in place of the whole manual.
 *
 * The manual lives in the book (FlightLogbook, seeded from the
 * drone's SDK documentation and grown by drills and debriefs).
 * The contract is the tight slice assembled per dispatch call:
 *
 *   - ROLE & AUTHORITY — who the dispatcher is, whose words it
 *     obeys, and that the gate, not the brain, disposes;
 *   - TELEMETRY SNAPSHOT — the twin's state in one compact line
 *     (the SDK's own read words: battery, height, time, link);
 *   - ALLOWED ACTION VOCABULARY — the profile's command
 *     language, one line;
 *   - HARD SAFETY / ABORT RULES — the few lines that never
 *     leave the purse;
 *   - LOGBOOK SLICE — the (state → action) entries matching the
 *     current state, few-shot style, capped.
 *
 * The contract is BUDGETED like every dispatcher prompt
 * (PromptBudget's law, applied by the caller): it is assembled
 * to a character ceiling and the logbook slice is the first
 * thing trimmed — the safety rules are never trimmed.
 *
 * Pure Java: JVM-unit-testable.
 */
public final class FlightContract {

    /** The hard safety/abort rules — always in the contract, never trimmed. */
    public static final String SAFETY_RULES =
        "Safety: 'emergency' cuts the motors and is used ONLY on the pilot's explicit "
            + "emergency words. On a lost link or a dying battery, land. Never invent "
            + "telemetry: a value you were not given is unknown, not zero.";

    /** The authority line — always in the contract. */
    public static final String AUTHORITY_LINE =
        "You dispatch for Ethel Red. The pilot's words are the only orders. You "
            + "propose function calls; the app's gate disposes — a refused call is "
            + "stated, never argued with.";

    private FlightContract() {}

    /**
     * A compact one-line telemetry snapshot from plain values
     * (the caller reads them off the twin / lane state). Unknown
     * values are stated as unknown — the honesty rule.
     */
    public static String telemetryLine(String profile, boolean linked, boolean flying,
                                       int batteryPercent, int heightCm,
                                       String place, String agentMode) {
        StringBuilder out = new StringBuilder();
        out.append("State: profile=").append(profile == null || profile.isEmpty() ? "tello" : profile);
        out.append(", link=").append(linked ? "up" : "down");
        out.append(", ").append(flying ? "flying" : "on the ground");
        out.append(", battery=").append(batteryPercent >= 0 ? batteryPercent + "%" : "unknown");
        out.append(", height=").append(heightCm >= 0 ? heightCm + " cm" : "unknown");
        out.append(", place=").append(place == null || place.isEmpty() ? "unset" : place);
        out.append(", agent=").append(agentMode == null || agentMode.isEmpty() ? "ELM" : agentMode);
        out.append('.');
        return out.toString();
    }

    /**
     * Assembles the contract for one dispatch call.
     *
     * @param workspaceRoot the Shadow's workspace (the logbook's home)
     * @param profile       the drone profile ("tello")
     * @param telemetryLine the compact snapshot line (see above)
     * @param stateWords    the current state in words — selects the logbook slice
     * @param maxLogbook    at most this many logbook entries ride
     * @param maxChars      the character ceiling for the whole contract
     */
    public static String assemble(File workspaceRoot, String profile, String telemetryLine,
                                  String stateWords, int maxLogbook, int maxChars) {
        String safeProfile = profile == null || profile.isEmpty() ? "tello" : profile;
        StringBuilder out = new StringBuilder();
        out.append("--- Flight contract (").append(safeProfile).append(") ---\n");
        out.append(AUTHORITY_LINE).append('\n');
        if (telemetryLine != null && !telemetryLine.isEmpty()) {
            out.append(telemetryLine).append('\n');
        }
        StringBuilder vocab = new StringBuilder("Actions you may call: ");
        boolean first = true;
        for (String action : FlightLogbook.knownActions(safeProfile)) {
            if (!first) vocab.append(", ");
            vocab.append(baseWord(action));
            first = false;
        }
        vocab.append('.');
        out.append(vocab).append('\n');
        out.append(SAFETY_RULES).append('\n');
        // The logbook slice rides last and trims first.
        List<FlightLogbook.Entry> slice =
            FlightLogbook.matching(workspaceRoot, safeProfile, stateWords, maxLogbook);
        if (!slice.isEmpty()) {
            StringBuilder book = new StringBuilder("Logbook (state -> action):\n");
            for (FlightLogbook.Entry entry : slice) {
                book.append("- ").append(entry.state).append(" -> ").append(entry.action);
                if (!entry.note.isEmpty()) book.append(" (").append(entry.note).append(')');
                book.append('\n');
            }
            if (out.length() + book.length() <= maxChars) {
                out.append(book);
            } else {
                // Trim entries from the front of the slice until
                // the remainder fits — the newest lessons ride.
                String trimmed = book.toString();
                while (trimmed.contains("\n- ") && out.length() + trimmed.length() > maxChars) {
                    int cut = trimmed.indexOf("\n- ", trimmed.indexOf("- "));
                    if (cut < 0) break;
                    trimmed = "Logbook (state -> action):\n" + trimmed.substring(cut + 3);
                }
                if (out.length() + trimmed.length() <= maxChars
                        && trimmed.contains("- ")) {
                    out.append(trimmed);
                }
            }
        }
        return out.toString().trim();
    }

    /** The SDK action word without its sample argument ("up 100" → "up"). */
    static String baseWord(String action) {
        int space = action.indexOf(' ');
        return space < 0 ? action : action.substring(0, space);
    }
}
