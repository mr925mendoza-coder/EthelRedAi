package com.aztlan.antigravity.services

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.aztlan.antigravity.data.brain.BrainGeneration
import com.aztlan.antigravity.data.dolls.DollPayloads
import org.json.JSONObject

/**
 * The brain doll (EthelRedAi v41): the ELM local brains' own
 * process (android:process=":brain" in the manifest), so a native
 * death inside LiteRT-LM or MediaPipe kills THIS process and
 * nothing else — the flight process watches the binder, writes
 * the death in the death book, and resurrects the doll.
 *
 * The service is a thin shell: it receives one generation request
 * (DollPayloads.ElmRequest), runs BrainGeneration's pass on its
 * handler thread, and returns the raw output (DollPayloads
 * .ElmReply). It parses nothing, gates nothing, executes nothing —
 * disposing stays in the main process, v40's discipline.
 *
 * v42: EGM comes here too — GeminiGeneration runs in this doll
 * beside the local brains (the mode picks the generator inside
 * the doll; a Gemini hang or death dies here, never in the flight
 * process).
 *
 * v46: the Gemini API key RIDES the boundary payload now
 * (ElmRequest.geminiKey) — the main process, the drawer's one
 * owner, reads it and hands it over per call (Mar's drawer law;
 * through v45 the doll's own copy of the store was why a saved
 * key stayed invisible until a force-stop). The doll uses it for
 * the pass and discards it. And the generation call is belted:
 * any Throwable escaping BrainGeneration becomes a stated
 * errorNote reply — a Java-side failure in here must surface in
 * main as words, never as a silently dead handler thread.
 */
class BrainService : Service() {

    private val thread = HandlerThread("brain-doll").apply { start() }

    private val handler = object : Handler(thread.looper) {
        override fun handleMessage(msg: Message) {
            if (msg.what == DollPayloads.MSG_ESCORT_RECORD) {
                // v44 THE WORK VAN: a main-process Gemini surface
                // (the Ai Super Vision provider) reports its run;
                // the ONE escort gateway in this doll records it.
                val draft = msg.data.getString(DollPayloads.KEY_JSON) ?: "{}"
                com.aztlan.antigravity.data.brain.EscortGateway.recordReported(
                    applicationContext, draft
                )
                return
            }
            if (msg.what != DollPayloads.MSG_ELM_GENERATE) return
            val requestId = msg.data.getInt(DollPayloads.KEY_REQUEST_ID, 0)
            val replyTo = msg.replyTo ?: return
            val request = try {
                DollPayloads.ElmRequest.fromJson(
                    JSONObject(msg.data.getString(DollPayloads.KEY_JSON) ?: "{}")
                )
            } catch (_: Throwable) {
                DollPayloads.ElmRequest()
            }
            val raw = try {
                BrainGeneration.generateRaw(
                    applicationContext, request.phase, request.command, request.talkPrompt,
                    request.imageBase64, request.visionDetailed,
                    request.geminiKey, request.contract
                )
            } catch (error: Throwable) {
                // v46 belt (see the class doc): the failure rides
                // back as a stated note; main's turn logic turns it
                // into the mode's stated fall. A native death still
                // kills this process — that is the doll's purpose —
                // but a Java failure must never swallow the reply.
                BrainGeneration.RawTurn(
                    errorNote = "the brain doll hit an error: " +
                        (error.message ?: error.toString())
                )
            }
            BrainGeneration.persistLoadErrors(applicationContext)
            val out = Message.obtain(null, DollPayloads.MSG_ELM_RESULT)
            out.data = Bundle().apply {
                putString(
                    DollPayloads.KEY_JSON,
                    BrainGeneration.toPayload(raw).toJson().toString()
                )
                putInt(DollPayloads.KEY_REQUEST_ID, requestId)
            }
            try {
                replyTo.send(out)
            } catch (_: Throwable) {
                // The main process is gone or dying; the reply has
                // nowhere to go, and that is not this doll's fault.
            }
        }
    }

    private val messenger = Messenger(handler)

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() {
        thread.quitSafely()
        super.onDestroy()
    }
}
