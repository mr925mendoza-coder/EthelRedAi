package com.aztlan.antigravity.data.brain

import android.content.Context
import com.aztlan.antigravity.data.dolls.DollPayloads
import java.io.File

/**
 * The generation passes (EthelRedAi v41; EGM added v42): the
 * brains' generations, and ONLY the generations — this is the
 * half of the turn that lives in the :brain doll, because
 * generation is the app's process-killing / hanging risk (native
 * generation is the proven one — Tepeu v12.12's death, contained
 * in v12.13/v40 by the dead-man switch and in v41 by the doll
 * itself, with the switch kept as the layer beneath).
 *
 * v42 gives the Gemini setup the doll treatment too (Mar's order,
 * 2026-12-06 13:27): EGM generation — the Gemini network call and
 * its raw response text — runs HERE, in the doll, beside ELM
 * generation. In v41 it ran in the main process through BrainPlug
 * with unstated (OkHttp-default) timeouts and no dead-man layer;
 * now the mode decides which generator answers INSIDE the doll,
 * and a Gemini hang or death dies in the doll like a native one.
 *
 * v46 — THE DRAWER LAW (Mar's design, 2026-12-06): through v45
 * the Gemini key was read in-doll from the doll's own construction
 * of the encrypted Settings store — one of three process-local
 * copies of a single-process store, so a key Mar saved was
 * invisible here until a force-stop (his field diagnosis). From
 * v46 the key ARRIVES ON THE REQUEST: the main process, the
 * drawer's one owner, reads it and hands it over per call
 * (DollPayloads.ElmRequest.geminiKey → generateRaw's parameter).
 * This object never constructs AiPreferenceRepository and never
 * stores the key; it is used for the pass and discarded.
 *
 * What crosses back to the main process is raw output: the
 * dispatcher's raw text and the talker's prose. Parsing
 * (FunctionCallBridge), gating (FlightToolGate / ShadowToolGate)
 * and execution (FlightToolExec → the one apply door) all stay in
 * the main process — the brain proposes across the boundary; the
 * flight process disposes, exactly as in v40.
 *
 * The two passes stay separate (v40's shape): a turn that
 * dispatches never pays for a talk generation it will not use.
 * BrainService (in :brain) is the only production caller; the
 * functions are plain blocking calls, callable from any process.
 */
object BrainGeneration {

    const val PHASE_DISPATCH = "dispatch"
    const val PHASE_TALK = "talk"

    /** v42: the EGM passes — Gemini generation, in the doll. */
    const val PHASE_EGM_DISPATCH = "egm_dispatch"
    const val PHASE_EGM_TALK = "egm_talk"

    /**
     * v43: the Teach lookup pass — ONE Gemini dictionary lookup
     * for the local agent's book (the apprenticeship). Generation
     * only, like every pass here: the text rides back as the
     * reply's talkerText, and the :shadow doll's learn gate
     * decides whether it is shelved. The request's command field
     * carries the word.
     */
    const val PHASE_TEACH_LOOKUP = "teach_lookup"

    /**
     * v44: the vision look pass — ONE still to Gemini, in the
     * doll, so the look rides the escort gateway like every other
     * Gemini call (in v43 it ran in the main process through
     * GeminiCoreClient). The request's command field carries the
     * prompt, talkPrompt the eye's name, imageBase64 the still,
     * visionDetailed the READ-aloud variant. The main process
     * keeps the vision budget and the eye choice.
     */
    const val PHASE_EGM_VISION = "egm_vision"

    /**
     * v44: the bridge ask pass — the ladder seat's GeminiBrain
     * wire, generation moved into the doll (its parse/execute
     * halves stay in the main process, through the bridge gates).
     * The request's command field carries the commander's words.
     */
    const val PHASE_BRIDGE_ASK = "bridge_ask"

    /** v44: the SuperMap assistant's ask — its own system line + generation config, in the doll. The request's command field carries the prompt. */
    const val PHASE_MAP_ASK = "map_ask"

    /** One pass's raw output. */
    class RawTurn(
        val dispatcherRaw: String = "",
        val talkerText: String? = null,
        val dispatcherProse: String = "",
        val errorNote: String? = null,
        val guardDisabled: Boolean = false,
        val noBrain: Boolean = false,
        /** EGM only: why Gemini could not answer, in words (main delivers it as the explicit UNAVAILABLE statement). */
        val unavailableReason: String? = null
    )

    /** The dispatcher's prompt — BrainPrompts' one composition, shared by both brains (v42). */
    fun dispatcherPrompt(command: String): String = BrainPrompts.dispatcherPrompt(command)

    /** The same, with the flight contract the main process composed for the call (v46). */
    fun dispatcherPrompt(command: String, contract: String): String =
        BrainPrompts.dispatcherPrompt(command, contract)

    /** The ELM talker's prompt — BrainPrompts (v40's wording, unchanged). */
    fun talkerPrompt(dashboardPrompt: String): String = BrainPrompts.talkerPrompt(dashboardPrompt)

    /**
     * One generation pass. Blocking; call off the UI thread (the
     * BrainService's handler thread in production).
     */
    fun generateRaw(context: Context, phase: String, command: String, talkPrompt: String): RawTurn =
        generateRaw(context, phase, command, talkPrompt, "", false)

    /**
     * The same, with the v44 vision payload (imageBase64 +
     * visionDetailed) for PHASE_EGM_VISION.
     */
    fun generateRaw(
        context: Context, phase: String, command: String, talkPrompt: String,
        imageBase64: String, visionDetailed: Boolean
    ): RawTurn = generateRaw(context, phase, command, talkPrompt, imageBase64, visionDetailed, "", "")

    /**
     * The full pass (v46): [geminiKey] is the drawer's key as
     * handed over by the main process on the request (used for
     * this pass only, never stored — see the class doc), and
     * [contract] is the flight contract for a dispatch pass.
     */
    fun generateRaw(
        context: Context, phase: String, command: String, talkPrompt: String,
        imageBase64: String, visionDetailed: Boolean,
        geminiKey: String, contract: String
    ): RawTurn {
        val root = ElmRuntime.rootFor(context)
        // The dead-man switch is global: while it is latched, no
        // brain generation runs in the doll at all — ELM or EGM
        // (each ELM wrapper also checks it). v42 states this for
        // the Gemini path exactly as for the local path: the
        // guard is the doll's layer, and it covers both citizens.
        if (BrainGuard.isDisabled()) return RawTurn(guardDisabled = true)
        // EGM passes never touch the local models — an absent or
        // still-copying ELM model file is not an EGM fact.
        if (phase == PHASE_EGM_DISPATCH || phase == PHASE_EGM_TALK) {
            return generateEgm(context, phase, command, talkPrompt, geminiKey)
        }
        if (phase == PHASE_TEACH_LOOKUP) {
            return generateTeachLookup(context, command, geminiKey)
        }
        if (phase == PHASE_EGM_VISION) {
            return generateVisionPass(context, command, talkPrompt, imageBase64, visionDetailed, geminiKey)
        }
        if (phase == PHASE_BRIDGE_ASK) {
            return generateBridgeAsk(context, command, geminiKey)
        }
        if (phase == PHASE_MAP_ASK) {
            return generateMapAsk(context, command, geminiKey)
        }
        val found = BrainModelDiscovery.discoverAll(root)
        val dispatcherFile = found.dispatcher?.file
        val talkerFile = found.talker?.file
        if (dispatcherFile == null && talkerFile == null) return RawTurn(noBrain = true)

        if (phase == PHASE_TALK) {
            val talker = talkerFile?.let { MediaPipeTalkerBrain(context, it) }
                ?: return RawTurn(noBrain = true)
            val result = ElmRouter.generate(
                listOf(talker, DeterministicBrain), talkerPrompt(talkPrompt)
            )
            return RawTurn(talkerText = if (result.hasText()) result.text else null)
        }

        // DISPATCH pass.
        val dispatcher = dispatcherFile?.let { LiteRtLmBrain(context, it) }
            ?: return RawTurn(noBrain = talkerFile == null)
        // v46 THE PRE-FLIGHT BUDGET CHECK: the composed prompt is
        // measured against the loaded model's declared purse
        // (LiteRtLmBrain.tokenBudgetFor — the bundled file declares
        // ekv1024) BEFORE the engine is touched. Over budget is a
        // stated refusal here, never an engine death there — the
        // v45 failure this build exists to close.
        val prompt = dispatcherPrompt(command, contract)
        val cap = PromptBudget.capFor(LiteRtLmBrain.tokenBudgetFor(dispatcherFile))
        when (val verdict = PromptBudget.check(prompt, cap)) {
            is PromptBudget.Verdict.Over -> return RawTurn(
                errorNote = PromptBudget.overBudgetStatement(verdict)
            )
            is PromptBudget.Verdict.Fits -> Unit
        }
        return try {
            val raw = dispatcher.generate(prompt)
            val calls = FunctionCallBridge.parse(raw)
            RawTurn(
                dispatcherRaw = raw,
                dispatcherProse = if (calls.isEmpty()) raw.trim() else ""
            )
        } catch (error: Exception) {
            RawTurn(
                errorNote = "ELM's dispatcher brain hit an error: " +
                    (error.message ?: error.toString())
            )
        }
    }

    /**
     * One EGM pass (v42): Gemini generation inside the doll,
     * wrapped in the dead-man layer exactly as an ELM wake is —
     * beginAttempt before the call, endAttempt when it ends with
     * the process alive. If the doll dies mid-call, the marker is
     * left saying ATTEMPTING and the next launch reads it as a
     * brain death, the same as a native one. GeminiGeneration
     * itself never throws; the catch here is the belt over its
     * braces, and it too becomes a stated unavailable reason.
     */
    private fun generateEgm(context: Context, phase: String, command: String, talkPrompt: String, geminiKey: String): RawTurn {
        if (!BrainGuard.beginAttempt("gemini-egm")) return RawTurn(guardDisabled = true)
        try {
            // v46: the key arrived on the request (the drawer law) — used for this pass, never stored.
            val key = geminiKey.ifBlank { null }
            val result = GeminiGeneration.generate(
                GeminiGeneration.HttpTransport, key, phase, command, talkPrompt
            )
            // v44 THE WORK VAN: the apprentice rides this run —
            // one recipe through the escort gateway, recorded
            // after the generation, never blocking it.
            EscortGateway.recordRun(
                context,
                if (phase == PHASE_EGM_TALK) EscortGateway.INTENT_EGM_TALK
                else EscortGateway.INTENT_EGM_DISPATCH,
                if (phase == PHASE_EGM_TALK) talkPrompt else command,
                listOf("gateway:escort", "gemini:generateContent", "guard:gemini-egm"),
                result.unavailableReason == null,
                result.unavailableReason,
                null
            )
            return RawTurn(
                dispatcherRaw = result.dispatcherRaw,
                talkerText = result.talkerText,
                dispatcherProse = result.dispatcherProse,
                unavailableReason = result.unavailableReason
            )
        } catch (error: Throwable) {
            val reason = "the Gemini call failed (" + (error.message ?: error.toString()) + ")"
            EscortGateway.recordRun(
                context,
                if (phase == PHASE_EGM_TALK) EscortGateway.INTENT_EGM_TALK
                else EscortGateway.INTENT_EGM_DISPATCH,
                if (phase == PHASE_EGM_TALK) talkPrompt else command,
                listOf("gateway:escort", "gemini:generateContent"),
                false, reason, null
            )
            return RawTurn(unavailableReason = reason)
        } finally {
            BrainGuard.endAttempt("gemini-egm")
        }
    }

    /**
     * The Teach lookup pass (v43): one Gemini dictionary call,
     * wrapped in the dead-man layer under its own attempt name
     * ("gemini-teach") exactly as the EGM passes are wrapped —
     * a doll death mid-lookup latches the same guard, and the
     * Shadow hears a stated fall, never a hang.
     */
    private fun generateTeachLookup(context: Context, word: String, geminiKey: String): RawTurn {
        if (!BrainGuard.beginAttempt("gemini-teach")) return RawTurn(guardDisabled = true)
        try {
            // v46: the key arrived on the request (the drawer law) — used for this pass, never stored.
            val key = geminiKey.ifBlank { null }
            if (key.isNullOrBlank()) {
                EscortGateway.recordRun(
                    context, EscortGateway.INTENT_TEACH_LOOKUP, word,
                    listOf("gateway:escort", "gemini:teach-lookup"),
                    false, "no Gemini key saved", null
                )
                return RawTurn(unavailableReason = "no Gemini key saved")
            }
            val result = GeminiGeneration.generateLookup(
                GeminiGeneration.HttpTransport, key, word
            )
            // v44 THE WORK VAN: Teach's lookup is a run the
            // apprentice rides — the recipe points at the learned
            // key the Shadow's learn gate will shelve it under.
            EscortGateway.recordRun(
                context, EscortGateway.INTENT_TEACH_LOOKUP, word,
                listOf("gateway:escort", "gemini:teach-lookup", "gate:learn"),
                result.unavailableReason == null,
                result.unavailableReason,
                if (result.unavailableReason == null) "learned:" + word.trim() else null
            )
            return RawTurn(
                talkerText = result.talkerText,
                unavailableReason = result.unavailableReason
            )
        } catch (error: Throwable) {
            val reason = "the Gemini lookup failed (" +
                (error.message ?: error.toString()) + ")"
            EscortGateway.recordRun(
                context, EscortGateway.INTENT_TEACH_LOOKUP, word,
                listOf("gateway:escort", "gemini:teach-lookup"),
                false, reason, null
            )
            return RawTurn(unavailableReason = reason)
        } finally {
            BrainGuard.endAttempt("gemini-teach")
        }
    }

    /**
     * The map ask pass (v44): the SuperMap assistant's call, in
     * the doll under "gemini-map", escorted. Its Result<String>
     * contract in SuperMapScreen is preserved by the caller.
     */
    private fun generateMapAsk(context: Context, prompt: String, geminiKey: String): RawTurn {
        if (!BrainGuard.beginAttempt("gemini-map")) return RawTurn(guardDisabled = true)
        try {
            // v46: the key arrived on the request (the drawer law) — used for this pass, never stored.
            val key = geminiKey.ifBlank { null }
            val result = GeminiGeneration.generateMapAsk(
                GeminiGeneration.HttpTransport, key, prompt
            )
            EscortGateway.recordRun(
                context, EscortGateway.INTENT_MAP_ASK, prompt,
                listOf("gateway:escort", "gemini:map-ask", "guard:gemini-map"),
                result.unavailableReason == null,
                result.unavailableReason,
                null
            )
            return RawTurn(
                talkerText = result.talkerText,
                unavailableReason = result.unavailableReason
            )
        } catch (error: Throwable) {
            return RawTurn(
                unavailableReason = "the Gemini call failed (" +
                    (error.message ?: error.toString()) + ")"
            )
        } finally {
            BrainGuard.endAttempt("gemini-map")
        }
    }

    /**
     * The vision look pass (v44): one still to Gemini inside the
     * doll, wrapped in the dead-man layer under "gemini-vision",
     * escorted like every Gemini run. The picture itself is
     * NEVER recorded in the recipe — only the prompt's trim and
     * the eye's name (the redaction law: no full payloads).
     */
    private fun generateVisionPass(
        context: Context, prompt: String, eye: String,
        imageBase64: String, detailed: Boolean, geminiKey: String
    ): RawTurn {
        if (!BrainGuard.beginAttempt("gemini-vision")) return RawTurn(guardDisabled = true)
        try {
            // v46: the key arrived on the request (the drawer law) — used for this pass, never stored.
            val key = geminiKey.ifBlank { null }
            val jpeg = try {
                if (imageBase64.isBlank()) ByteArray(0)
                else java.util.Base64.getDecoder().decode(imageBase64)
            } catch (_: Throwable) {
                ByteArray(0)
            }
            val result = GeminiGeneration.generateVision(
                GeminiGeneration.HttpTransport, key, prompt, jpeg,
                eye.ifBlank { "the drone's camera" }, detailed
            )
            EscortGateway.recordRun(
                context, EscortGateway.INTENT_VISION_LOOK, prompt,
                listOf(
                    "gateway:escort", "gemini:vision-look",
                    "eye:" + eye.ifBlank { "drone" }, "guard:gemini-vision"
                ),
                result.unavailableReason == null,
                result.unavailableReason,
                null
            )
            return RawTurn(
                talkerText = result.talkerText,
                unavailableReason = result.unavailableReason
            )
        } catch (error: Throwable) {
            return RawTurn(
                unavailableReason = "the Gemini look failed (" +
                    (error.message ?: error.toString()) + ")"
            )
        } finally {
            BrainGuard.endAttempt("gemini-vision")
        }
    }

    /**
     * The bridge ask pass (v44): the ladder seat's Gemini call,
     * in the doll under "gemini-bridge", escorted. The raw reply
     * (ACT line and all) returns as talkerText; parsing and
     * execution stay in the main process.
     */
    private fun generateBridgeAsk(context: Context, userText: String, geminiKey: String): RawTurn {
        if (!BrainGuard.beginAttempt("gemini-bridge")) return RawTurn(guardDisabled = true)
        try {
            // v46: the key arrived on the request (the drawer law) — used for this pass, never stored.
            val key = geminiKey.ifBlank { null }
            val result = GeminiGeneration.generateBridgeAsk(
                GeminiGeneration.HttpTransport, key, userText
            )
            EscortGateway.recordRun(
                context, EscortGateway.INTENT_BRIDGE_ASK, userText,
                listOf("gateway:escort", "gemini:bridge-ask", "guard:gemini-bridge"),
                result.unavailableReason == null,
                result.unavailableReason,
                null
            )
            return RawTurn(
                talkerText = result.talkerText,
                unavailableReason = result.unavailableReason
            )
        } catch (error: Throwable) {
            return RawTurn(
                unavailableReason = "the Gemini call failed (" +
                    (error.message ?: error.toString()) + ")"
            )
        } finally {
            BrainGuard.endAttempt("gemini-bridge")
        }
    }

    // --- the boundary payload -------------------------------------------

    fun toPayload(raw: RawTurn): DollPayloads.ElmReply {
        val reply = DollPayloads.ElmReply()
        reply.dispatcherRaw = raw.dispatcherRaw
        reply.talkerText = raw.talkerText ?: ""
        reply.dispatcherProse = raw.dispatcherProse
        reply.errorNote = raw.errorNote ?: ""
        reply.guardDisabled = raw.guardDisabled
        reply.noBrain = raw.noBrain
        reply.unavailableReason = raw.unavailableReason ?: ""
        return reply
    }

    fun fromPayload(reply: DollPayloads.ElmReply): RawTurn = RawTurn(
        dispatcherRaw = reply.dispatcherRaw,
        talkerText = reply.talkerText.takeIf { it.isNotBlank() },
        dispatcherProse = reply.dispatcherProse,
        errorNote = reply.errorNote.takeIf { it.isNotBlank() },
        guardDisabled = reply.guardDisabled,
        noBrain = reply.noBrain,
        unavailableReason = reply.unavailableReason.takeIf { it.isNotBlank() }
    )

    // --- load-error persistence ------------------------------------------

    /**
     * The brain wrappers keep their last load errors in-process
     * statics; in v41 those statics live in the :brain doll, while
     * "brain status" is composed in main. After each pass the
     * :brain side persists the current load errors here, and main's
     * status read prefers this file — the same facts, carried
     * across the boundary in the open.
     */
    private fun loadErrorFile(context: Context): File =
        File(File(ElmRuntime.rootFor(context), "brain"), "brain_load_errors.txt")

    fun persistLoadErrors(context: Context) {
        val root = ElmRuntime.rootFor(context)
        val found = BrainModelDiscovery.discoverAll(root)
        val dispatcherError = LiteRtLmBrain.lastLoadErrorFor(found.dispatcher?.file)
        val talkerError = MediaPipeTalkerBrain.lastLoadErrorFor(found.talker?.file)
        try {
            val file = loadErrorFile(context)
            file.parentFile?.mkdirs()
            val text = buildString {
                if (dispatcherError != null) append("dispatcher=").append(dispatcherError.replace('\n', ' ')).append('\n')
                if (talkerError != null) append("talker=").append(talkerError.replace('\n', ' ')).append('\n')
            }
            if (text.isEmpty()) file.delete() else file.writeText(text)
        } catch (_: Throwable) {
            // Status cosmetics must never break a generation.
        }
    }

    /** The persisted load error for "dispatcher" or "talker", or null. */
    fun persistedLoadError(context: Context, which: String): String? {
        return try {
            val file = loadErrorFile(context)
            if (!file.isFile) return null
            file.readLines().firstOrNull { it.startsWith("$which=") }
                ?.substringAfter('=')?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }
}
