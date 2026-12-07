package com.aztlan.antigravity.data.brain

import android.content.Context
import android.net.ConnectivityManager
import com.aztlan.antigravity.CrashCatcher
import com.aztlan.antigravity.data.bridge.FlightToolExec
import com.aztlan.antigravity.data.security.AiPreferenceRepository

/**
 * The brain route (EthelRedAi v40): the ELM/EGM toggle made real at
 * the ONE place her master commands already flow — the dashboard's
 * BrainPlug call. The deterministic door (MissionParser →
 * GeminiIntentParser → FollowMe → DroneCamera → DroneTwin →
 * TwinPilot → calibration → screen control → vision) runs FIRST
 * and unchanged: a command her deterministic parsers can execute
 * never waits on any brain, in either mode. Only what falls
 * through to open conversation / unparsed commands reaches here.
 *
 * THE LAW (Mar, restated for Ethel 2026-12-06): the button Mar
 * presses IS the brain.
 *   - EGM → Gemini 3.5 Flash Lite only. Reachability is checked
 *     FIRST, and an unreachable Gemini is an explicit UNAVAILABLE
 *     statement, never a silent local substitute.
 *   - ELM → the two bundled local brains only. Gemini is never in
 *     the candidate list.
 *
 * v42 — ABILITY PARITY + GEMINI CONTAINMENT: both modes now run
 * the SAME turn shape (dispatch pass → gates → talk pass), and
 * BOTH generations live in the :brain doll — GeminiGeneration
 * beside the local brains. The mode decides which generator
 * answers INSIDE the doll; parsing, routing, gating and execution
 * stay here in main for both. BrainPlug's direct Gemini call no
 * longer serves this route (it remains only at the dashboard's
 * screen-note fallback, unchanged).
 *
 * THE ELM TURN (decoupled, Tepeu v12.13's containment shape):
 *   1. DISPATCH pass — the Function Gemma dispatcher reads the
 *      pilot's words against her flight tool shelf. Each call it
 *      emits is validated by FlightToolGate (the brain PROPOSES,
 *      the gate DISPOSES) and a Run decision executes ONLY through
 *      FlightToolExec → the existing brain-action executor →
 *      BridgeApply, the one apply door. Refusals are stated.
 *   2. TALK pass — when nothing was dispatched, the Gemma 3 270M
 *      talker takes the Talker's open-conversation chair (the job
 *      Gemini does in EGM mode) through ElmRouter's ELM candidate
 *      list, whose floor is the deterministic local brain: a
 *      stated fall, never a silent swap and never a dead end.
 *   A native brain death is contained by BrainGuard inside each
 *   wrapper; a Java-side failure is caught here and stated. The
 *   turn always answers in words.
 */
object BrainRoute {

    /** The toggle's current selection. */
    fun currentMode(context: Context): ElmMode =
        AiPreferenceRepository(context).getBrainMode()

    /**
     * The dashboard's master-command entry point (replaces the
     * direct BrainPlug call at that one site). [pilotText] is the
     * pilot's raw words; [prompt] is the dashboard's composed
     * master prompt (vehicle state + rules + the pilot's words) —
     * EGM forwards [prompt] to BrainPlug exactly as v39 did, while
     * ELM dispatches on the raw words (a function-calling model's
     * input) and talks with the composed prompt (its context).
     * [deliver] is the dashboard's own reply sink, unchanged.
     */
    fun sendMasterCommand(
        context: Context,
        pilotText: String,
        prompt: String,
        deliver: (String) -> Unit
    ) {
        val mode = currentMode(context)
        if (mode == ElmMode.MLM) {
            // v46: MLM is Merlin's seat — the pilot's own words do
            // not summon a local or cloud generator in this mode,
            // and nothing is substituted. Merlin answers through
            // the Merlin Node; the pilot's deterministic doors
            // (which run BEFORE this route) are untouched.
            val repo = AiPreferenceRepository(context)
            val verdict = com.aztlan.antigravity.data.node.MerlinNodeCore.seatVerdict(
                ElmMode.MLM.name, repo.nodeEnabled(),
                com.aztlan.antigravity.data.node.MerlinNode.connected()
            )
            deliver(
                if (verdict.live) {
                    "MLM is selected — Merlin holds the agent seat through the Merlin Node. " +
                        "He answers and dispatches from the web console; my deterministic " +
                        "commands still work here, and ELM/EGM are one switch away in " +
                        "Settings → AGENT."
                } else {
                    ElmRouter.mlmUnavailableStatement(
                        verdict.statement.removePrefix("MLM is unavailable: ")
                            .removePrefix("merlin node: ")
                    )
                }
            )
            return
        }
        if (mode == ElmMode.EGM) {
            val unavailable = ElmRouter.geminiUnavailableReason(
                geminiKeySet = geminiKeySet(context),
                online = isOnline(context)
            )
            if (unavailable != null) {
                deliver(ElmRouter.egmUnavailableStatement(unavailable))
                return
            }
        }
        // v42: BOTH modes run the unified turn off the UI thread —
        // generation happens in the :brain doll either way, and the
        // doll call blocks. deliver posts back onto the UI thread
        // (the dashboard's sink does).
        val appContext = context.applicationContext ?: context
        Thread {
            val reply = try {
                runTurn(mode, appContext, pilotText, prompt)
            } catch (error: Throwable) {
                if (mode == ElmMode.EGM) {
                    ElmRouter.egmUnavailableStatement(
                        "the Gemini turn failed (" + (error.message ?: error.toString()) + ")"
                    )
                } else {
                    "ELM hit an error: " + (error.message ?: error.toString()) +
                        " My deterministic commands still work — or switch to EGM in Settings → AGENT."
                }
            }
            deliver(reply)
        }.start()
    }

    /** v41's entry point, kept: an ELM turn is the unified turn in ELM mode. */
    fun runElmTurn(context: Context, command: String, talkPrompt: String): String =
        runTurn(ElmMode.ELM, context, command, talkPrompt)

    /**
     * One turn, either mode (v42): the GENERATION runs in the
     * :brain doll (BrainGeneration, across the Dolls boundary);
     * everything else — parsing, routing, gating, execution — runs
     * HERE, in the flight process. The mode selects only the
     * generator and the boundary phases (BrainAbilityParity); the
     * shelves offered, the gates and the apply door are identical.
     * A doll that is down, dies mid-pass, or times out produces a
     * STATED fall (BrainTurnFalls), never silence and never a
     * silent substitute from the other brain — and the keeper
     * resurrects the doll for the next turn.
     * Blocking; call off the UI thread.
     */
    fun runTurn(mode: ElmMode, context: Context, command: String, talkPrompt: String): String {
        // DISPATCH pass — generation in the brain doll.
        val dispatchRequest = com.aztlan.antigravity.data.dolls.DollPayloads.ElmRequest()
        dispatchRequest.phase = BrainAbilityParity.dispatchPhase(mode)
        dispatchRequest.command = command
        dispatchRequest.talkPrompt = talkPrompt
        // v46 THE DRAWER LAW: main — the drawer's one owner —
        // reads the key and hands it to the doll on the request;
        // the doll never opens the drawer (see DollPayloads).
        dispatchRequest.geminiKey = geminiKey(context)
        // v46: the flight contract rides the dispatch pass (the
        // manual in the book; the contract in the purse).
        dispatchRequest.contract = composeContract(context, command, mode)
        val dispatchPayload = com.aztlan.antigravity.data.dolls.Dolls
            .awaitBrainGeneration(dispatchRequest)
        if (dispatchPayload == null) {
            return BrainTurnFalls.dispatchFall(mode, dollDown = true,
                guardDisabled = false, unavailableReason = null)!!
        }
        val dispatch = BrainGeneration.fromPayload(dispatchPayload)
        BrainTurnFalls.dispatchFall(mode, dollDown = false,
            guardDisabled = dispatch.guardDisabled,
            unavailableReason = dispatch.unavailableReason)?.let { return it }
        if (dispatch.noBrain && dispatch.errorNote == null) return noBrainStatement(null)

        val notes = ArrayList<String>()
        var acted = false
        var answered = false
        if (dispatch.errorNote != null) {
            notes.add(dispatch.errorNote)
        } else {
            val calls = FunctionCallBridge.parse(dispatch.dispatcherRaw)
                .take(FunctionCallBridge.MAX_CALLS_EXECUTED)
            for (call in calls) {
                when (CallRouter.route(call)) {
                    CallRouter.Route.FLIGHT -> {
                        when (val decision = FlightToolGate.decide(call, command)) {
                            is FlightToolGate.Decision.Refuse -> notes.add(decision.reason)
                            else -> {
                                notes.add(FlightToolExec.execute(decision))
                                acted = true
                            }
                        }
                    }
                    CallRouter.Route.SHADOW -> {
                        val line = runShadowCall(call, command, mode, dispatchRequest.geminiKey)
                        if (line != null) {
                            notes.add(line)
                            answered = true
                        }
                    }
                    CallRouter.Route.UNKNOWN -> notes.add(
                        "I don't have a tool named '" + call.rawName + "' — " +
                            "not on my flight shelf and not on the Shadow's."
                    )
                }
            }
        }
        if (acted || answered) return notes.joinToString("\n")

        // TALK pass — the talker's chair, generated in the brain
        // doll. ELM: through the ELM law's candidate list (its floor
        // is the deterministic brain, as in v40). EGM: Gemini's
        // prose; a failed or empty Gemini talk is a stated
        // UNAVAILABLE (BrainTurnFalls), never a local answer.
        val talkRequest = com.aztlan.antigravity.data.dolls.DollPayloads.ElmRequest()
        talkRequest.phase = BrainAbilityParity.talkPhase(mode)
        talkRequest.command = command
        talkRequest.talkPrompt = talkPrompt
        talkRequest.geminiKey = geminiKey(context)
        val talkPayload = com.aztlan.antigravity.data.dolls.Dolls
            .awaitBrainGeneration(talkRequest)
        val talk = talkPayload?.let { BrainGeneration.fromPayload(it) }
        val talkText = talk?.talkerText
        if (!talkText.isNullOrBlank()) {
            val prefix =
                if (notes.isEmpty()) "" else notes.joinToString("\n") + "\n"
            return prefix + talkText
        }
        if (mode == ElmMode.EGM) {
            val fall = BrainTurnFalls.talkFall(mode,
                dollDown = talkPayload == null,
                guardDisabled = talk?.guardDisabled == true,
                unavailableReason = talk?.unavailableReason)!!
            return if (notes.isEmpty()) fall
                else notes.joinToString("\n") + "\n" + fall
        }
        if (notes.isNotEmpty()) return notes.joinToString("\n")
        if (dispatch.dispatcherProse.isNotBlank()) return dispatch.dispatcherProse
        return "I'm on ELM — my local brains — and I don't have an on-device answer " +
            "for that yet. My deterministic commands still work: say 'take off', " +
            "'land', 'come home', or ask me where the drone is."
    }

    /**
     * v46: one Merlin Node command, executed as the MLM seat's
     * output. The node (MerlinNode) has already applied
     * MerlinNodeCore.seatVerdict — the seat is MLM, the node is
     * on and connected — so what remains is the SAME disposal
     * discipline as a brain turn: MerlinNodeCore.route sends the
     * call through CallRouter and FlightToolGate; a Run decision
     * executes ONLY through FlightToolExec (the one apply door);
     * a shadow call rides the shadow channel with MLM as its
     * provenance mode. The outcome lines are what the node writes
     * back to its outbox. Blocking; call off the UI thread.
     */
    fun runNodeCommand(
        context: Context,
        call: com.aztlan.antigravity.data.brain.FunctionCallBridge.Call,
        operatorWords: String
    ): List<String> {
        val routed = com.aztlan.antigravity.data.node.MerlinNodeCore.route(call, operatorWords)
        return when (routed.lane) {
            com.aztlan.antigravity.data.node.MerlinNodeCore.Routed.Lane.FLIGHT -> {
                val decision = routed.decision
                when (decision) {
                    is FlightToolGate.Decision.Refuse -> listOf(decision.reason)
                    else -> listOf(FlightToolExec.execute(decision!!))
                }
            }
            com.aztlan.antigravity.data.node.MerlinNodeCore.Routed.Lane.SHADOW -> {
                val line = runShadowCall(call, operatorWords, ElmMode.MLM, geminiKey(context))
                listOf(line ?: "The Shadow doll is down — its keeper is resurrecting it. Nothing was routed.")
            }
            else -> listOf(
                "I don't have a tool named '" + call.rawName + "' — " +
                    "not on my flight shelf and not on the Shadow's."
            )
        }
    }

    /** One shadow call across the boundary; its reply lines as one block, or null when the doll is down. */
    private fun runShadowCall(call: FunctionCallBridge.Call, pilotText: String): String? =
        runShadowCall(call, pilotText, null, "")

    /**
     * v43: the proposing turn's mode rides the boundary as the
     * provenance key (which brain generated a build decides how it
     * may enter the Shadow's library). A label only — the turn's
     * routing was already decided by the toggle; nothing here
     * re-routes anything.
     *
     * v46: [geminiKey] rides along (the drawer law) so a Teach
     * lookup the Shadow runs off the back of this proposal carries
     * the key main read from the drawer; the Shadow keeps no copy.
     */
    private fun runShadowCall(
        call: FunctionCallBridge.Call, pilotText: String, mode: ElmMode?,
        geminiKey: String = ""
    ): String? {
        val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
        request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SHADOW_TOOL
        request.toolName = call.rawName
        request.argsJson = CallRouter.argsJson(call)
        request.pilotText = pilotText
        request.brainMode = mode?.name ?: ""
        request.geminiKey = geminiKey
        // The Shadow reasons over the twin's current snapshot; ride
        // it along so its environment answers are never stale.
        com.aztlan.antigravity.data.dolls.Dolls.sendShadow(
            com.aztlan.antigravity.data.dolls.DollPayloads.MSG_TWIN_SNAPSHOT,
            snapshotRequest()
        )
        val reply = com.aztlan.antigravity.data.dolls.Dolls.awaitShadow(
            com.aztlan.antigravity.data.dolls.DollPayloads.MSG_SHADOW_TOOL, request
        ) ?: return "The Shadow doll is down — its keeper is resurrecting it. " +
            "The flight side is untouched; ask again in a moment."
        return reply.joined()
    }

    /** A snapshot request carrying the twin's current state. */
    private fun snapshotRequest(): com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest {
        val request = com.aztlan.antigravity.data.dolls.DollPayloads.ShadowRequest()
        request.kind = com.aztlan.antigravity.data.dolls.DollPayloads.MSG_TWIN_SNAPSHOT
        request.snapshot = com.aztlan.antigravity.data.dolls.TwinSnapshotFactory.current()
        return request
    }

    // The stated fall when the brain doll cannot answer at all
    // lives in BrainTurnFalls now (v42): one mapping for both
    // modes, pinned on the bench.

    /** Why no local brain could run this turn, in words. */
    private fun noBrainStatement(guardReason: String?): String {
        if (guardReason != null) return guardReason
        return "My bundled ELM brains are still being copied into place — that " +
            "happens on launch, needs no key and no connection, and is retried " +
            "next launch if it was interrupted. Give me a moment and ask again. " +
            "My deterministic commands still work meanwhile."
    }

    // The dispatcher's and talker's prompts live in BrainGeneration
    // (v41): they are composed where the generation runs, in the
    // :brain doll. Their wording is v40's, unchanged.

    // --- status + reset ------------------------------------------------

    /** The "brain status" report (BrainStatusReport's wording). */
    fun brainStatus(context: Context): String {
        val repo = AiPreferenceRepository(context)
        val mode = repo.getBrainMode()
        val root = ElmRuntime.rootFor(context)
        val found = BrainModelDiscovery.discoverAll(root)
        val keySet = geminiKeySet(context)
        val online = isOnline(context)
        val egmReason = ElmRouter.geminiUnavailableReason(keySet, online)
        val guardOff = BrainGuard.isDisabled()
        val talkerUsable = found.talker != null && !guardOff
        val dispatcherUsable = found.dispatcher != null && !guardOff
        val mlmVerdict = if (mode == ElmMode.MLM) {
            com.aztlan.antigravity.data.node.MerlinNodeCore.seatVerdict(
                ElmMode.MLM.name, repo.nodeEnabled(),
                com.aztlan.antigravity.data.node.MerlinNode.connected()
            )
        } else null
        val wouldAnswer: String? = when {
            mode == ElmMode.MLM ->
                if (mlmVerdict?.live == true) "Merlin, through the Merlin Node (MLM)"
                else (mlmVerdict?.statement ?: "MLM is unavailable")
            mode == ElmMode.EGM ->
                if (egmReason == null) "Gemini (gemini-3.5-flash-lite)"
                else "EGM is selected but UNAVAILABLE — $egmReason (nothing answers silently in its place)"
            talkerUsable -> MediaPipeTalkerBrain.labelFor(found.talker?.file)
            dispatcherUsable ->
                LiteRtLmBrain.labelFor(found.dispatcher?.file) +
                    " (dispatch only — open questions fall to deterministic local answers)"
            else -> null
        }
        val lastCrash = CrashCatcher.read(context)
            ?.lineSequence()?.firstOrNull { it.isNotBlank() }
        return BrainStatusReport.compose(
            mode = mode,
            dispatcher = found.dispatcher,
            talker = found.talker,
            // v41: load errors happen in the :brain doll now; its
            // persisted copy (BrainGeneration.persistLoadErrors) is
            // the same fact carried across the boundary, preferred
            // over this process's (empty) statics.
            dispatcherLoadError = BrainGeneration.persistedLoadError(context, "dispatcher")
                ?: LiteRtLmBrain.lastLoadErrorFor(found.dispatcher?.file),
            talkerLoadError = BrainGeneration.persistedLoadError(context, "talker")
                ?: MediaPipeTalkerBrain.lastLoadErrorFor(found.talker?.file),
            dispatcherConfig = LiteRtLmBrain.configLine(found.dispatcher?.file),
            bundledShipWithApp = BundledBrainExtractor.bundledShipsWithApp(),
            wouldAnswerLabel = wouldAnswer,
            geminiModelName = "gemini-3.5-flash-lite",
            keySet = keySet,
            online = online,
            egmReason = egmReason,
            guardLine = BrainGuard.statusLine(BrainGuard.readMarker(root)),
            lastCrashLine = lastCrash,
            mlmNodeLine = mlmVerdict?.let {
                if (it.live) "live — node '" + repo.nodeId() + "' is enabled and connected; " +
                    "Merlin holds the agent seat."
                else it.statement
            }
        )
    }

    /** "reset brain": re-enable the local brains after a guard latch. */
    fun resetBrain(context: Context): String {
        val before = BrainGuard.resetBrain(
            ElmRuntime.rootFor(context), System.currentTimeMillis()
        )
        return if (before.state == BrainGuard.State.CRASHED) {
            "Brain guard reset — the crash latch is cleared and ELM's local brains are re-enabled."
        } else {
            "The brain guard wasn't latched — nothing to reset. ELM's local brains are enabled."
        }
    }

    // --- the drawer + the contract (v46) ---

    /**
     * The Gemini key, read HERE — in the main process, the
     * drawer's one owner — to ride an ElmRequest to the doll.
     * Blank when no key is saved. This is the ONLY shape in which
     * a key value leaves the repository: inside a request the
     * main process itself composed, for one pass.
     */
    private fun geminiKey(context: Context): String =
        AiPreferenceRepository(context).getActiveApiKey() ?: ""

    /**
     * The flight contract for one dispatch call (FlightContract):
     * authority + the telemetry snapshot off the twin and the
     * bridge's peer state + the vocabulary + the safety rules +
     * a logbook slice from the Shadow's book (the shared
     * filesDir/shadow workspace). Unknown telemetry is stated as
     * unknown by FlightContract, never zeroed. Best-effort: a
     * contract that cannot be composed rides as an empty string
     * and the dispatch proceeds on the shelves alone.
     */
    private fun composeContract(context: Context, command: String, mode: ElmMode): String {
        return try {
            val snapshot = com.aztlan.antigravity.data.dolls.TwinSnapshotFactory.current()
            val peer = com.aztlan.antigravity.data.bridge.BridgeClient.peerState
            val linked = com.aztlan.antigravity.data.bridge.FlightBridgeServer
                .state.value.linked || peer != null
            val telemetry = com.aztlan.antigravity.data.shadow.FlightContract.telemetryLine(
                com.aztlan.antigravity.data.shadow.FlightLogbook.PROFILE_TELLO,
                linked,
                peer?.flying ?: snapshot.active,
                peer?.batteryPercent ?: -1,
                peer?.heightCm ?: -1,
                com.aztlan.antigravity.data.bridge.BridgePlace.place.value.name,
                mode.name
            )
            com.aztlan.antigravity.data.shadow.FlightContract.assemble(
                java.io.File(context.filesDir, "shadow"),
                com.aztlan.antigravity.data.shadow.FlightLogbook.PROFILE_TELLO,
                telemetry, command, 4, 700
            )
        } catch (_: Throwable) {
            ""
        }
    }

    // --- reachability inputs (booleans only; a key VALUE never leaves the repo) ---

    private fun geminiKeySet(context: Context): Boolean =
        !AiPreferenceRepository(context).getActiveApiKey().isNullOrBlank()

    private fun isOnline(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager ?: return false
        @Suppress("DEPRECATION")
        return manager.activeNetworkInfo?.isConnected == true
    }
}
