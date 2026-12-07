package com.aztlan.antigravity.data.dolls

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.aztlan.antigravity.services.ShadowService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A one-shot, fire-and-forget client for the :shadow doll's
 * recipe book (EthelRedAi v44) — the work van's delivery wire.
 *
 * The escort gateway (in :brain) finishes a Gemini run with a
 * recipe in hand; the book lives in the Shadow's workspace. This
 * client is the single hop between them: bind the shadow
 * service, send MSG_RECIPE_RECORD with the recipe JSON, unbind.
 * It keeps no state, resurrects nothing (the keeper's job), and
 * owes no reply — a recipe that cannot be delivered is dropped
 * and logged by the gateway, NEVER retried in a way that could
 * block, delay or crash the run it rode along on (the escort
 * law). The bind is bounded ([BIND_TIMEOUT_MS]); the send itself
 * is one Messenger call.
 */
object RecipeDollClient {

    private const val BIND_TIMEOUT_MS = 10_000L

    /**
     * Delivers one recipe JSON to the Shadow's book. Returns true
     * when the message was sent (the Shadow appends it through
     * the book's own dedup). NEVER throws.
     */
    fun recordRecipe(context: Context, recipeJson: String): Boolean {
        val appContext = context.applicationContext ?: context
        var connection: ServiceConnection? = null
        return try {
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
                appContext.bindService(
                    Intent(appContext, ShadowService::class.java),
                    connection, Context.BIND_AUTO_CREATE
                )
            } catch (_: Throwable) {
                false
            }
            if (!binding) return false
            if (!bound.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)) return false
            val messenger = messengerRef.get() ?: return false
            val request = DollPayloads.ShadowRequest()
            request.kind = DollPayloads.MSG_RECIPE_RECORD
            request.recipeJson = recipeJson
            // v47: the council snapshot rides this road too, so
            // the Shadow hears the GEMINI ear's state from the
            // same hand-over as every other request.
            request.councilJson = try {
                com.aztlan.antigravity.data.council.Council.snapshotJson(appContext)
            } catch (_: Throwable) {
                ""
            }
            val out = Message.obtain(null, DollPayloads.MSG_RECIPE_RECORD)
            out.data = Bundle().apply {
                putString(DollPayloads.KEY_JSON, request.toJson().toString())
                putInt(DollPayloads.KEY_REQUEST_ID, 0)
            }
            messenger.send(out)
            true
        } catch (_: Throwable) {
            false
        } finally {
            try {
                connection?.let { appContext.unbindService(it) }
            } catch (_: Throwable) {
                // Already unbound or never bound; nothing to clean.
            }
        }
    }
}
