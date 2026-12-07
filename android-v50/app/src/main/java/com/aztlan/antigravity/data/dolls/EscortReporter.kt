package com.aztlan.antigravity.data.dolls

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.aztlan.antigravity.services.BrainService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The main process's road INTO the escort gateway (EthelRedAi
 * v44). One Gemini surface cannot move its generation into the
 * :brain doll: the Ai Super Vision Gemini provider, whose
 * Interactions-API session (history, frames, device-action
 * tools) is its own shape. Mar's law still covers it — every
 * Gemini call is escorted — so its runs are REPORTED to the one
 * gateway: this reporter binds the brain service, sends
 * MSG_ESCORT_RECORD with a recipe draft, and unbinds. The
 * gateway (EscortGateway.recordReported, in the doll) rebuilds
 * the draft through the redaction law before the recipe book
 * ever sees it.
 *
 * Fire-and-forget, bounded, never throws: a report that cannot
 * be delivered is dropped. The application context is captured
 * once from EthelRedApplication (attach) — reporters never hold
 * an Activity.
 */
object EscortReporter {

    @Volatile
    private var appContext: Context? = null

    fun attach(context: Context) {
        appContext = context.applicationContext ?: context
    }

    /** Reports one finished Gemini run to the gateway. Never throws, never blocks long. */
    fun report(draftJson: String) {
        val context = appContext ?: return
        Thread {
            var connection: ServiceConnection? = null
            try {
                val bound = CountDownLatch(1)
                val messengerRef = java.util.concurrent.atomic.AtomicReference<Messenger?>(null)
                connection = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        messengerRef.set(Messenger(service))
                        bound.countDown()
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        bound.countDown()
                    }
                }
                val binding = try {
                    context.bindService(
                        Intent(context, BrainService::class.java),
                        connection, Context.BIND_AUTO_CREATE
                    )
                } catch (_: Throwable) {
                    false
                }
                if (!binding) return@Thread
                if (!bound.await(10, TimeUnit.SECONDS)) return@Thread
                val messenger = messengerRef.get() ?: return@Thread
                val out = Message.obtain(null, DollPayloads.MSG_ESCORT_RECORD)
                out.data = Bundle().apply {
                    putString(DollPayloads.KEY_JSON, draftJson)
                    putInt(DollPayloads.KEY_REQUEST_ID, 0)
                }
                messenger.send(out)
            } catch (_: Throwable) {
                // Dropped, by design: the escort never disturbs the run.
            } finally {
                try {
                    connection?.let { context.unbindService(it) }
                } catch (_: Throwable) {
                    // Already unbound or never bound.
                }
            }
        }.apply { isDaemon = true; name = "escort-reporter" }.start()
    }
}
