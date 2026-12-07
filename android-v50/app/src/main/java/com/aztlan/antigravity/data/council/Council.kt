package com.aztlan.antigravity.data.council

import android.content.Context
import com.aztlan.antigravity.data.node.MerlinNode
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.aztlan.antigravity.data.shadow.FlightLogbook
import java.io.File

/**
 * THE COUNCIL — the main process's facade (EthelRedAi v47).
 *
 * Everything the surfaces and the transports need about the
 * five ears, in one place:
 *   - the SNAPSHOT: the drawer's mute flags (read here, by the
 *     main process — the drawer's one owner) joined with each
 *     channel's LIVE availability, stated in words. This is the
 *     CouncilState that crosses to the :shadow doll on the
 *     ShadowRequest, rides the Merlin Node's state document to
 *     the wrapper, and renders in Settings → COUNCIL.
 *   - the SANDBOX TAIL: the big sandbox's newest entries, for
 *     the same surfaces.
 *
 * Availability is earned, never assumed:
 *   MERLIN   — the node's own state (off / enabled-unconnected /
 *              live), read from MerlinNode.
 *   GEMINI   — whether Teach's lane is configured (a key saved).
 *   MIRIL    — UNAVAILABLE until CouncilBaseLink has actually
 *   RESIDENT   listed a document from the base. No fake data.
 *   SELF     — always present; her note counts her logbook.
 *
 * MAIN PROCESS ONLY (it opens the drawer and reads the node).
 */
object Council {

    /** The Shadow's workspace — the book's home (shared filesDir, every process's same path). */
    fun workspace(context: Context): File = File(context.filesDir, "shadow")

    /** The full snapshot: drawer flags + live availability, stated in words. */
    fun snapshot(context: Context): CouncilState {
        val repo = AiPreferenceRepository(context)
        val state = repo.councilState()

        // MERLIN — the node's own truth.
        when {
            !repo.nodeEnabled() -> state.setAvailability(
                CouncilChannels.MERLIN, CouncilState.UNAVAILABLE,
                "the Merlin Node is off — enable it in Settings → LINK"
            )
            MerlinNode.connected() -> state.setAvailability(
                CouncilChannels.MERLIN, CouncilState.AVAILABLE,
                "the node is live on '${repo.nodeId()}'"
            )
            else -> state.setAvailability(
                CouncilChannels.MERLIN, CouncilState.UNAVAILABLE,
                "the node is enabled but not connected yet"
            )
        }

        // GEMINI — Teach's lane is configured or it is dark.
        if (!repo.getActiveApiKey().isNullOrBlank()) {
            state.setAvailability(
                CouncilChannels.GEMINI, CouncilState.AVAILABLE,
                "Teach's lane is configured (the Gemini key is saved)"
            )
        } else {
            state.setAvailability(
                CouncilChannels.GEMINI, CouncilState.UNAVAILABLE,
                "no Gemini key saved — Teach cannot look or generate; the local guarded fetch is the only road"
            )
        }

        // MIRIL + RESIDENT — the base earns its availability.
        for (channel in listOf(CouncilChannels.MIRIL, CouncilChannels.RESIDENT)) {
            if (CouncilBaseLink.hasHeard(channel)) {
                state.setAvailability(
                    channel, CouncilState.AVAILABLE, CouncilBaseLink.note(channel)
                )
            } else {
                state.setAvailability(
                    channel, CouncilState.UNAVAILABLE,
                    CouncilBaseLink.note(channel).ifBlank {
                        "the base has not spoken on this ear"
                    }
                )
            }
        }

        // SELF — her own log is always hers.
        val lessons = FlightLogbook.readAll(workspace(context)).size
        state.setAvailability(
            CouncilChannels.SELF, CouncilState.AVAILABLE,
            "her logbook holds $lessons lesson${if (lessons == 1) "" else "s"}"
        )
        return state
    }

    /** The snapshot as the JSON that crosses boundaries (ShadowRequest, node state). */
    fun snapshotJson(context: Context): String = snapshot(context).toJson().toString()

    /** The big sandbox's newest entries as display lines, for the surfaces. */
    fun sandboxTail(context: Context, max: Int): List<String> =
        CouncilSandbox.tailLines(workspace(context), max)

    /** One surface line per ear, in council order (Settings → COUNCIL). */
    fun surfaceLines(context: Context): List<String> {
        val state = snapshot(context)
        return CouncilChannels.ALL.map { state.lineFor(it) }
    }
}
