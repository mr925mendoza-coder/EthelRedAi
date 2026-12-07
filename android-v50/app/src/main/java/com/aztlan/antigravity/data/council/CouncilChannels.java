package com.aztlan.antigravity.data.council;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * THE COUNCIL — the channel registry (EthelRedAi v47; Mar's
 * design, 2026-12-06 21:07–21:09 PST): the little on-phone pilot
 * is fed by ALL the big minds, and he hears each teacher through
 * his OWN ear. "An ear for each teacher. Even itself is a
 * teacher."
 *
 * FIVE CHANNELS, no more, no fewer:
 *   MERLIN   — Merlin, through the Merlin Node (v46). Provenance
 *              "merlin_node", the stamp the node has always used.
 *   GEMINI   — Teach: the Gemini lane — lookups through the
 *              learn gate and the work van's run recipes (v43/v44).
 *   MIRIL    — Miril, the consultant on the base (ai-corp-arm-1).
 *              Her home is framed and addressed; she is NOT
 *              installed yet, so her ear states UNAVAILABLE until
 *              a document from the base actually arrives. No fake
 *              data is ever filed in her name.
 *   RESIDENT — the base's big resident model (the biggest Gemma
 *              that fits the job, or Qwen, or whoever the job
 *              needs). Same honesty as Miril: UNAVAILABLE until
 *              the base speaks.
 *   SELF     — the pilot himself: his flights, his drills, his
 *              debriefs. His stamps are the logbook's own
 *              (drill / debrief) — the self ear is the logbook
 *              loop, formalized as a channel (v46).
 *
 * Every channel carries: a provenance stamp (what its filings
 * wear in the book), a transport (the road its words travel),
 * and an availability discipline. A channel's ENABLE/MUTE flag
 * lives in the drawer (CouncilDrawerKeys — the council
 * compartment, main-owned); muting a channel stops its filings,
 * and the state is visible on the council surface.
 *
 * Pure Java: JVM-unit-testable. This registry holds NO flight
 * imports and NO apply path — the council feeds the BOOK; the
 * gate alone disposes (see CouncilSandbox's wall).
 */
public final class CouncilChannels {

    public static final String MERLIN = "MERLIN";
    public static final String GEMINI = "GEMINI";
    public static final String MIRIL = "MIRIL";
    public static final String RESIDENT = "RESIDENT";
    public static final String SELF = "SELF";

    /** The five channel ids, in council order. */
    public static final List<String> ALL;
    static {
        List<String> all = new ArrayList<>();
        all.add(MERLIN);
        all.add(GEMINI);
        all.add(MIRIL);
        all.add(RESIDENT);
        all.add(SELF);
        ALL = Collections.unmodifiableList(all);
    }

    private CouncilChannels() {}

    /** True when [channel] is one of the five. */
    public static boolean known(String channel) {
        return channel != null && ALL.contains(channel);
    }

    /** The display name the surfaces show for a channel. */
    public static String displayName(String channel) {
        if (MERLIN.equals(channel)) return "Merlin (the node)";
        if (GEMINI.equals(channel)) return "Gemini (Teach)";
        if (MIRIL.equals(channel)) return "Miril (the base)";
        if (RESIDENT.equals(channel)) return "The Resident (the base's big model)";
        if (SELF.equals(channel)) return "Herself (drills & debriefs)";
        return channel == null ? "" : channel;
    }

    /**
     * The provenance stamp a channel's logbook filings wear.
     * MERLIN wears the node's own stamp; GEMINI wears the
     * logbook's teach stamp (Teach's filings have always been
     * the master's lessons); SELF wears the logbook's own
     * drill/debrief stamps (see CouncilBookGate — SELF files
     * through recordDebrief / recordDrillOutcome, not this
     * stamp). Council filings from the SELF ear wear
     * council_self; the raw drill/debrief doors keep their v46
     * stamps (drill / debrief), which are the same ear speaking
     * through the older doors. MIRIL and RESIDENT wear their
     * council stamps. All five stamps are in the logbook gate's
     * known set (FlightLogbook).
     */
    public static String provenanceFor(String channel) {
        if (MERLIN.equals(channel)) return "merlin_node";
        if (GEMINI.equals(channel)) return "teach";
        if (MIRIL.equals(channel)) return "council_miril";
        if (RESIDENT.equals(channel)) return "council_resident";
        if (SELF.equals(channel)) return "council_self";
        return "";
    }

    /** The road a channel's words travel, in one line. */
    public static String transportLine(String channel) {
        if (MERLIN.equals(channel)) {
            return "the Merlin Node (Firebase Storage documents, merlin-node/<nodeId>)";
        }
        if (GEMINI.equals(channel)) {
            return "Teach lookups through the learn gate + the work van's run recipes";
        }
        if (MIRIL.equals(channel)) {
            return "the base (ai-corp-arm-1) via Firebase Storage council-inbox documents";
        }
        if (RESIDENT.equals(channel)) {
            return "the base (ai-corp-arm-1) via Firebase Storage council-inbox documents";
        }
        if (SELF.equals(channel)) {
            return "her own flight log: drills and debriefs through the logbook gate";
        }
        return "";
    }

    /**
     * True for the two base channels: their availability is
     * earned, never assumed — UNAVAILABLE until a document from
     * the base has actually been received on their ear.
     */
    public static boolean baseChannel(String channel) {
        return MIRIL.equals(channel) || RESIDENT.equals(channel);
    }
}
