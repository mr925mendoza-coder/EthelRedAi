package com.aztlan.antigravity.services

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.aztlan.antigravity.data.dolls.DollPayloads
import com.aztlan.antigravity.data.shadow.ShadowTepeu
import com.aztlan.antigravity.data.shadow.ShadowToolGate
import org.json.JSONObject

/**
 * The shadow doll (EthelRedAi v41): the Shadow's Tepeu body in its
 * own process (android:process=":shadow"), so the geometry
 * engine's work — including the bundled OpenSCAD subprocess — can
 * die or hang in here without touching the flight process.
 *
 * A thin shell over ShadowTepeu: snapshots in, advisory lines and
 * gated tool results out (DollPayloads). Tool proposals are
 * disposed by ShadowToolGate HERE, inside the doll: shadow tools
 * run; flight proposals are forwarded back in words (never
 * executed — flight disposal belongs to the main process's flight
 * gate); unknown names are refused.
 */
class ShadowService : Service() {

    private val thread = HandlerThread("shadow-doll").apply { start() }

    @Volatile
    private var tepeu: ShadowTepeu? = null

    /**
     * v46 — THE DRAWER LAW, the Shadow's side: the newest Gemini
     * key the MAIN process handed over on a ShadowRequest (the
     * drawer has one owner — main; this doll never constructs
     * AiPreferenceRepository, as it did through v45). Interactive
     * requests (tool calls, defines) refresh it: a non-blank key
     * replaces it; a blank key on such a request means main had
     * no key saved to give. It is used for Teach lookups only and
     * never written anywhere.
     */
    @Volatile
    private var latestTeachKey: String = ""

    /**
     * v47 — THE COUNCIL SNAPSHOT, the Shadow's side: the newest
     * CouncilState JSON the MAIN process stamped onto a request
     * (the drawer's ear flags — the drawer has one owner, main;
     * this doll reads the snapshot, never the drawer). Interactive
     * requests refresh it. Teach consults it before filing: a
     * muted GEMINI ear files nothing.
     */
    @Volatile
    private var latestCouncilJson: String = ""

    private fun noteCouncil(request: DollPayloads.ShadowRequest) {
        if (request.councilJson.isNotBlank()) {
            latestCouncilJson = request.councilJson
        }
    }

    private fun noteTeachKey(request: DollPayloads.ShadowRequest) {
        if (request.geminiKey.isNotBlank()) {
            latestTeachKey = request.geminiKey
        } else if (request.kind == DollPayloads.MSG_SHADOW_TOOL ||
            request.kind == DollPayloads.MSG_DEFINE ||
            request.kind == DollPayloads.MSG_LOGBOOK
        ) {
            latestTeachKey = ""
        }
    }

    private fun body(): ShadowTepeu {
        tepeu?.let { return it }
        val built = ShadowTepeu(applicationContext)
        // v43 THE APPRENTICESHIP: the Shadow's unknown-word lookup
        // is Teach's job. The seam places ONE Gemini call through
        // the :brain doll (BrainDollClient — generation only, the
        // doll's own containment).
        // v46: whether the lane is configured — and the key itself
        // — comes from the key main handed over on the requests
        // (latestTeachKey above), never from this process opening
        // the drawer.
        built.setTeachSeams(
            { word ->
                val reply = com.aztlan.antigravity.data.dolls.BrainDollClient
                    .lookupDefinition(applicationContext, word, latestTeachKey)
                if (reply.text != null) ShadowTepeu.TeachAnswer.answered(reply.text)
                else ShadowTepeu.TeachAnswer.unavailable(
                    reply.unavailableReason ?: "Gemini did not answer"
                )
            },
            { latestTeachKey.isNotBlank() }
        )
        // v47: the GEMINI ear's state, from the council snapshot
        // main hands over on the requests (latestCouncilJson) —
        // Teach files nothing while that ear is muted.
        built.setCouncilSeams(
            {
                com.aztlan.antigravity.data.council.CouncilState
                    .fromJson(latestCouncilJson)
                    .isEnabled(com.aztlan.antigravity.data.council.CouncilChannels.GEMINI)
            }
        )
        tepeu = built
        return built
    }

    private val handler = object : Handler(thread.looper) {
        override fun handleMessage(msg: Message) {
            val request = try {
                DollPayloads.ShadowRequest.fromJson(
                    JSONObject(msg.data.getString(DollPayloads.KEY_JSON) ?: "{}")
                )
            } catch (_: Throwable) {
                DollPayloads.ShadowRequest()
            }
            noteTeachKey(request)
            noteCouncil(request)
            when (msg.what) {
                DollPayloads.MSG_TWIN_SNAPSHOT -> {
                    request.snapshot?.let { body().noteSnapshot(it) }
                    // Fire and forget: no reply owed.
                }
                DollPayloads.MSG_ENV_REPORT -> reply(msg, runCatchingLines {
                    body().environmentReport(false)
                })
                DollPayloads.MSG_SHADOW_TOOL -> reply(msg, runCatchingBookReply {
                    disposeTool(request)
                })
                DollPayloads.MSG_DEFINE -> reply(msg, runCatchingBookReply {
                    body().defineWord(request.word)
                })
                DollPayloads.MSG_SAVE_LIBRARY -> reply(msg, runCatchingBookReply {
                    body().saveToLibrary()
                })
                DollPayloads.MSG_SHADOW_STATUS -> reply(msg, runCatchingLines {
                    body().libraryStatus()
                })
                DollPayloads.MSG_SELF_CHECK -> reply(msg, runCatchingLines {
                    body().selfCheck()
                })
                DollPayloads.MSG_RECIPE_RECORD -> {
                    // v44 THE WORK VAN: the escort gateway's
                    // delivery. Fire-and-forget (no replyTo is set
                    // by RecipeDollClient); when a reply IS owed,
                    // it still carries the bookChanged flag.
                    val before = bookFingerprint()
                    body().recordRecipe(request.recipeJson)
                    if (msg.replyTo != null) {
                        val out = DollPayloads.ShadowReply()
                        out.ok = true
                        out.bookChanged = bookFingerprint() != before
                        reply(msg, out)
                    }
                }
                DollPayloads.MSG_RECIPES -> reply(msg, runCatchingLines {
                    body().recipesReport(request.word)
                })
                DollPayloads.MSG_LOGBOOK -> reply(msg, runCatchingBookReply {
                    // v46: a request with a lesson's state+action is
                    // a drill/debrief entry for the learn gate; a
                    // bare request is the logbook's report.
                    if (request.logbookState.isNotBlank()) {
                        body().recordLogbookLesson(
                            request.word, request.logbookState,
                            request.logbookAction, request.logbookProvenance
                        )
                    } else {
                        val lines = body().logbookReport().toMutableList()
                        lines.add(body().curriculumLine(request.word))
                        lines
                    }
                })
                DollPayloads.MSG_BUILD_BUNDLE -> reply(msg, runCatchingLines {
                    body().buildMemoryBundle()
                })
                DollPayloads.MSG_RESTORE_BOOK -> reply(msg, runCatchingLines {
                    body().restoreMemoryBundle()
                })
            }
        }
    }

    /** The gate disposes; this runs only what the gate ran. */
    private fun disposeTool(request: DollPayloads.ShadowRequest): List<String> {
        return when (val decision = ShadowToolGate.decide(request.toolName, null)) {
            is ShadowToolGate.Run -> {
                val args = try {
                    JSONObject(request.argsJson.ifBlank { "{}" })
                } catch (_: Throwable) {
                    JSONObject()
                }
                body().runTool(decision.toolId, args, request.pilotText,
                    request.brainMode)
            }
            is ShadowToolGate.ForwardFlight ->
                listOf(ShadowToolGate.forwardFlightLine(decision.toolId))
            is ShadowToolGate.Refuse ->
                listOf(decision.reason)
            else -> listOf("Shadow: the proposal could not be disposed.")
        }
    }

    /**
     * v44: a reply that also reports whether the Shadow's BOOKS
     * changed while the request was handled — the gate-commit
     * signal the main process turns into a debounced backup
     * enqueue (Dolls.awaitShadow). The fingerprint is cheap and
     * honest: the book files' sizes + mtimes and the model/shelf
     * file counts. It is computed around the handling, here, so
     * no individual gate has to remember to announce itself.
     */
    private fun runCatchingBookReply(block: () -> List<String>): DollPayloads.ShadowReply {
        val before = bookFingerprint()
        val reply = runCatchingLines(block)
        reply.bookChanged = bookFingerprint() != before
        return reply
    }

    private fun bookFingerprint(): String {
        val root = body().workspaceRoot()
        val out = StringBuilder()
        for (name in listOf("learned_library.tsv", "run_recipes.jsonl",
            "flight_logbook.jsonl", "council_sandbox.jsonl",
            "library_models/index.jsonl", "projects/index.jsonl")) {
            val file = java.io.File(root, name)
            out.append(name).append('=')
                .append(if (file.isFile) file.length() else -1).append('/')
                .append(if (file.isFile) file.lastModified() else -1).append(';')
        }
        for (dir in listOf("library_models", "projects")) {
            val files = java.io.File(root, dir).listFiles()
            out.append(dir).append('#').append(files?.size ?: -1).append(';')
        }
        return out.toString()
    }

    private fun runCatchingLines(block: () -> List<String>): DollPayloads.ShadowReply {
        val reply = DollPayloads.ShadowReply()
        try {
            reply.lines.addAll(block())
            reply.ok = true
        } catch (error: Throwable) {
            reply.ok = false
            reply.lines.add(
                "Shadow: the step failed inside the shadow doll (" +
                    (error.message ?: error.javaClass.simpleName) +
                    ") — stated, not hidden. The flight side is untouched."
            )
        }
        return reply
    }

    private fun reply(msg: Message, payload: DollPayloads.ShadowReply) {
        val replyTo = msg.replyTo ?: return
        val out = Message.obtain(null, DollPayloads.MSG_SHADOW_RESULT)
        out.data = Bundle().apply {
            putString(DollPayloads.KEY_JSON, payload.toJson().toString())
            putInt(
                DollPayloads.KEY_REQUEST_ID,
                msg.data.getInt(DollPayloads.KEY_REQUEST_ID, 0)
            )
        }
        try {
            replyTo.send(out)
        } catch (_: Throwable) {
            // Nowhere to send; not this doll's fault.
        }
    }

    private val messenger = Messenger(handler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        thread.quitSafely()
        super.onDestroy()
    }
}
