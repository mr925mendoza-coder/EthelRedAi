package com.aztlan.antigravity.data.dolls

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.aztlan.antigravity.data.brain.BrainGeneration
import com.aztlan.antigravity.services.BrainService
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * A one-shot client for the :brain doll (EthelRedAi v43) — the
 * apprenticeship's wire.
 *
 * The keeper ([Dolls]) is main-process-only: it binds the dolls
 * for the flight process, watches their binders and resurrects
 * them. The :shadow doll needs exactly ONE thing from :brain —
 * Teach's lookup generation — and it needs it without becoming a
 * second keeper. This client is that single call: bind the brain
 * service, send one ElmRequest (phase teach_lookup, the word in
 * the command field), wait for the reply, unbind. No resurrection
 * duties, no state kept between calls.
 *
 * GENERATION ONLY, the standing discipline: what crosses back is
 * Gemini's raw definition text (or a stated unavailable reason).
 * The :shadow doll's learn gate decides whether it is shelved;
 * this client disposes nothing.
 *
 * NEVER throws and never hangs: a bind failure, a dead doll or a
 * timeout all come back as a stated unavailable reason, bounded
 * by [LOOKUP_TIMEOUT_MS] — well inside the keeper's 300 s
 * backstop the Shadow's own callers live under.
 */
object BrainDollClient {

    /** One lookup's bound: connect + one Gemini round trip, with room to spare. */
    private const val LOOKUP_TIMEOUT_MS = 90_000L

    /** The lookup's outcome: her text, or why there is none. */
    class LookupReply(val text: String?, val unavailableReason: String?)

    /**
     * One Teach lookup through the brain doll. Blocking; call off
     * the UI thread (the :shadow doll's handler thread in
     * production).
     *
     * v46: [geminiKey] is the drawer's key, handed over by the
     * main process on the ShadowRequest that asked for this
     * lookup (the drawer law — the Shadow never opens the drawer
     * itself). It rides the ElmRequest to the doll and is used
     * for this one call only.
     */
    fun lookupDefinition(context: Context, word: String, geminiKey: String = ""): LookupReply {
        val appContext = context.applicationContext ?: context
        val latch = CountDownLatch(1)
        val replyRef = AtomicReference<LookupReply>(
            LookupReply(null, "the brain doll did not answer")
        )
        val replyThread = HandlerThread("brain-doll-client").apply { start() }
        val replyHandler = object : Handler(replyThread.looper) {
            override fun handleMessage(msg: Message) {
                if (msg.what != DollPayloads.MSG_ELM_RESULT) return
                try {
                    val json = msg.data.getString(DollPayloads.KEY_JSON) ?: "{}"
                    val payload = DollPayloads.ElmReply.fromJson(JSONObject(json))
                    val raw = BrainGeneration.fromPayload(payload)
                    replyRef.set(
                        when {
                            raw.guardDisabled -> LookupReply(
                                null,
                                "the brain guard is latched after a brain death — " +
                                    "say 'reset brain' to re-enable her brains"
                            )
                            !raw.talkerText.isNullOrBlank() ->
                                LookupReply(raw.talkerText, null)
                            else -> LookupReply(
                                null,
                                raw.unavailableReason ?: "Gemini did not answer"
                            )
                        }
                    )
                } catch (error: Throwable) {
                    replyRef.set(
                        LookupReply(
                            null,
                            "the brain doll's reply could not be read (" +
                                (error.message ?: error.toString()) + ")"
                        )
                    )
                } finally {
                    latch.countDown()
                }
            }
        }
        val replyMessenger = Messenger(replyHandler)
        var connection: ServiceConnection? = null
        try {
            val bound = CountDownLatch(1)
            val messengerRef = AtomicReference<Messenger?>(null)
            connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    messengerRef.set(Messenger(service))
                    bound.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    replyRef.set(
                        LookupReply(null, "the brain doll died during the lookup")
                    )
                    latch.countDown()
                }
            }
            val intent = Intent(appContext, BrainService::class.java)
            val binding = try {
                appContext.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            } catch (_: Throwable) {
                false
            }
            if (!binding) {
                return LookupReply(null, "the brain doll could not be bound")
            }
            if (!bound.await(15, TimeUnit.SECONDS)) {
                return LookupReply(null, "the brain doll did not connect")
            }
            val messenger = messengerRef.get()
                ?: return LookupReply(null, "the brain doll did not connect")
            val request = DollPayloads.ElmRequest()
            request.phase = BrainGeneration.PHASE_TEACH_LOOKUP
            request.command = word
            request.geminiKey = geminiKey
            val out = Message.obtain(null, DollPayloads.MSG_ELM_GENERATE)
            out.data = Bundle().apply {
                putString(DollPayloads.KEY_JSON, request.toJson().toString())
                putInt(DollPayloads.KEY_REQUEST_ID, 1)
            }
            out.replyTo = replyMessenger
            messenger.send(out)
            latch.await(LOOKUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            return replyRef.get()
        } catch (error: Throwable) {
            return LookupReply(
                null,
                "the lookup call failed (" + (error.message ?: error.toString()) + ")"
            )
        } finally {
            try {
                connection?.let { appContext.unbindService(it) }
            } catch (_: Throwable) {
                // Already unbound or never bound; nothing to clean.
            }
            replyThread.quitSafely()
        }
    }
}
