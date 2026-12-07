package com.aztlan.antigravity.data.council;

import com.aztlan.antigravity.data.shadow.FlightLogbook;

import java.io.File;

/**
 * The council's gate-into-book writer (EthelRedAi v47): the ONE
 * door by which a teacher channel's words become BOOK — the
 * pilot's logbook, through the EXISTING learn gate
 * (FlightLogbook.recordLesson: profile, state, action
 * vocabulary, provenance, dedupe all validated there) — wearing
 * the channel's own provenance stamp.
 *
 * THE MUTE LAW: a muted channel files NOTHING. Both verbs check
 * the snapshot first and refuse in words. The check rides the
 * CouncilState snapshot (the drawer's flags, read by the main
 * process — the drawer's one owner — and handed over), so this
 * gate never opens the drawer itself and works in any process
 * the snapshot reaches.
 *
 * THE WALL: this gate writes to the BOOK only. It holds no
 * flight imports and issues no commands; promotion from talk to
 * action still belongs to the apply gate alone, elsewhere.
 *
 * Never throws: every outcome is a stated line.
 */
public final class CouncilBookGate {

    private CouncilBookGate() {}

    /**
     * Files one (state → action) lesson from a channel into the
     * logbook through the learn gate, wearing the channel's
     * stamp. A muted channel, an unknown channel, and every gate
     * refusal come back as stated lines; nothing is written on a
     * refusal.
     */
    public static String fileLesson(File workspaceRoot, CouncilState state, String channel,
                                    String profile, String lessonState, String action,
                                    String note) {
        if (!CouncilChannels.known(channel)) {
            return "council: '" + channel + "' is not one of the five ears — nothing was filed";
        }
        if (state != null && !state.isEnabled(channel)) {
            return "council: the " + channel + " ear is MUTED — its filings are paused "
                    + "and nothing was written to the book";
        }
        return FlightLogbook.recordLesson(workspaceRoot, profile, lessonState, action,
                note, CouncilChannels.provenanceFor(channel));
    }

    /**
     * Appends one deliberation entry to the big sandbox on a
     * channel's behalf — the talk layer's own filing. Same mute
     * law. Returns the stated line.
     */
    public static String deliberate(File workspaceRoot, CouncilState state, String channel,
                                    String speaker, String text) {
        if (!CouncilChannels.known(channel)) {
            return "council: '" + channel + "' is not one of the five ears — nothing was said";
        }
        if (state != null && !state.isEnabled(channel)) {
            return "council: the " + channel + " ear is MUTED — the sandbox did not hear it";
        }
        boolean written = CouncilSandbox.append(workspaceRoot, speaker, channel, text,
                CouncilChannels.provenanceFor(channel));
        return written
                ? "council: [" + channel + "] heard and shelved in the big sandbox"
                : "council: the sandbox write failed — nothing was shelved";
    }
}
