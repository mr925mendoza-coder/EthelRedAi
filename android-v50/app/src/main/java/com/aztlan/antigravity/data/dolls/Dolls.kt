package com.aztlan.antigravity.data.dolls

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import com.aztlan.antigravity.services.BrainService
import com.aztlan.antigravity.services.ShadowService
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The dolls' keeper (EthelRedAi v41, main process only): binds the
 * :brain and :shadow dolls, carries their messages, watches their
 * binders, and resurrects them when they die.
 *
 * RESURRECTION, honestly stated: when a bound doll's process dies,
 * Android delivers onServiceDisconnected to the main process —
 * that delivery is the reliable part. The keeper writes the death
 * in the death book (DollDeathLog: agent_deaths.log in her files
 * dir, beside the crash black box), asks the book's pure decision
 * logic whether and when to restart, and rebinds on that schedule.
 * A doll that dies too often inside the book's window is NOT
 * restarted forever: the book says stop, the status line says why,
 * and her deterministic door keeps working meanwhile — the dolls
 * are an addition, never a single point of failure.
 *
 * Requests are request/reply over Messenger with ids; a pending
 * request whose doll dies mid-flight is failed immediately with
 * the death as the reason (never left hanging), and a generous
 * timeout backs that up for the hang case.
 */
object Dolls {

    /** Backstop for a doll that hangs without dying. Generation on the A14 is slow; this is generous on purpose. */
    private const val REQUEST_TIMEOUT_MS = 300_000L

    @Volatile
    private var started = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var brainMessenger: Messenger? = null

    @Volatile
    private var shadowMessenger: Messenger? = null

    @Volatile
    var brainAlive: Boolean = false
        private set

    @Volatile
    var shadowAlive: Boolean = false
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private val replyThread = HandlerThread("doll-replies").apply { start() }

    /** A pending request: which doll it rides on, and where its reply goes. */
    private class Pending(val agent: String, val callback: (Bundle?) -> Unit)

    private val pending = ConcurrentHashMap<Int, Pending>()
    private val nextRequestId = AtomicInteger(1)

    private val replyHandler = object : Handler(replyThread.looper) {
        override fun handleMessage(msg: Message) {
            val id = msg.data.getInt(DollPayloads.KEY_REQUEST_ID, 0)
            val entry = pending.remove(id) ?: return
            entry.callback(msg.data)
        }
    }
    private val replyMessenger = Messenger(replyHandler)

    /** Starts the keeper: binds both dolls. Main process only; call once from Application.onCreate. */
    /**
     * v46: the application context this keeper was started with,
     * for main-process callers that hold no context of their own
     * (MissionLook) and must read the drawer — the drawer's home
     * is the main process, and this keeper only ever starts there.
     */
    fun appContextOrNull(): Context? = appContext

    fun start(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext ?: context
        bindBrain()
        bindShadow()
        // v44: the memory bundle's periodic backup is scheduled
        // from the same main-process start (WorkManager lives
        // here, never in a doll).
        com.aztlan.antigravity.data.backup.BackupScheduler.schedulePeriodic(context)
    }

    // --- binding + resurrection ------------------------------------------

    private val brainConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            brainMessenger = Messenger(service)
            brainAlive = true
            recordRestart(DollProcess.BRAIN)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            onDollDied(DollProcess.BRAIN, "the brain doll's process died (binder disconnected)")
        }
    }

    private val shadowConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            shadowMessenger = Messenger(service)
            shadowAlive = true
            recordRestart(DollProcess.SHADOW)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            onDollDied(DollProcess.SHADOW, "the shadow doll's process died (binder disconnected)")
        }
    }

    private fun bindBrain() {
        val context = appContext ?: return
        try {
            context.bindService(
                Intent(context, BrainService::class.java),
                brainConnection, Context.BIND_AUTO_CREATE
            )
        } catch (_: Throwable) {
            onDollDied(DollProcess.BRAIN, "the brain doll could not be bound")
        }
    }

    private fun bindShadow() {
        val context = appContext ?: return
        try {
            context.bindService(
                Intent(context, ShadowService::class.java),
                shadowConnection, Context.BIND_AUTO_CREATE
            )
        } catch (_: Throwable) {
            onDollDied(DollProcess.SHADOW, "the shadow doll could not be bound")
        }
    }

    private fun onDollDied(agent: String, detail: String) {
        val wasAlive = if (agent == DollProcess.BRAIN) brainAlive else shadowAlive
        if (agent == DollProcess.BRAIN) {
            brainAlive = false
            brainMessenger = null
        } else {
            shadowAlive = false
            shadowMessenger = null
        }
        failPendingFor(agent, detail)
        val context = appContext ?: return
        val file = DollDeathLog.logFile(context.filesDir)
        val decision = DollDeathLog.recordDeath(
            file, agent, detail, System.currentTimeMillis()
        )
        if (!wasAlive && !started) return
        if (decision.shouldRestart) {
            mainHandler.postDelayed({
                if (agent == DollProcess.BRAIN) bindBrain() else bindShadow()
            }, decision.delayMs)
        }
        // When the book says stop, the doll stays down and the
        // status line carries the book's reason — stated, not silent.
    }

    private fun recordRestart(agent: String) {
        val context = appContext ?: return
        DollDeathLog.recordRestart(
            DollDeathLog.logFile(context.filesDir), agent, System.currentTimeMillis()
        )
    }

    /** Fails every pending request riding on the dead doll, with the death as the reason. */
    private fun failPendingFor(agent: String, detail: String) {
        val callbacks = ArrayList<(Bundle?) -> Unit>()
        val iterator = pending.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.agent == agent) {
                callbacks.add(entry.value.callback)
                iterator.remove()
            }
        }
        for (callback in callbacks) callback(null)
    }

    // --- requests -----------------------------------------------------------

    /**
     * One ELM generation pass in the :brain doll. Blocking (call
     * off the UI thread). Returns the raw reply, or null when the
     * doll is down, died mid-pass, or timed out — the caller states
     * the fall.
     */
    fun awaitBrainGeneration(request: DollPayloads.ElmRequest): DollPayloads.ElmReply? {
        val messenger = brainMessenger ?: return null
        val data = awaitReply(
            messenger, DollProcess.BRAIN,
            DollPayloads.MSG_ELM_GENERATE, request.toJson().toString()
        ) ?: return null
        return try {
            DollPayloads.ElmReply.fromJson(
                JSONObject(data.getString(DollPayloads.KEY_JSON) ?: "{}")
            )
        } catch (_: Throwable) {
            null
        }
    }

    /** One request to the :shadow doll. Blocking (call off the UI thread). */
    fun awaitShadow(what: Int, request: DollPayloads.ShadowRequest): DollPayloads.ShadowReply? {
        stampCouncil(request)
        val messenger = shadowMessenger ?: return null
        val data = awaitReply(
            messenger, DollProcess.SHADOW, what, request.toJson().toString()
        ) ?: return null
        return try {
            val reply = DollPayloads.ShadowReply.fromJson(
                JSONObject(data.getString(DollPayloads.KEY_JSON) ?: "{}")
            )
            // v44 THE GATE-COMMIT TRIGGER: the Shadow says her
            // books changed (a learned entry, a curated model, a
            // shelved build, a recipe) — enqueue the debounced
            // memory-bundle backup. Fire-and-forget; the reply is
            // already in hand and nothing here can delay it.
            if (reply.bookChanged) {
                appContext?.let {
                    com.aztlan.antigravity.data.backup.BackupScheduler.enqueueSoon(it)
                }
            }
            reply
        } catch (_: Throwable) {
            null
        }
    }

    /** Fire-and-forget to the :shadow doll (twin snapshots ride this). */
    fun sendShadow(what: Int, request: DollPayloads.ShadowRequest) {
        val messenger = shadowMessenger ?: return
        try {
            val msg = Message.obtain(null, what)
            msg.data = Bundle().apply {
                putString(DollPayloads.KEY_JSON, request.toJson().toString())
            }
            messenger.send(msg)
        } catch (_: Throwable) {
            // A snapshot that does not land is simply superseded by
            // the next one; nothing blocks on it.
        }
    }

    /**
     * v47: stamps the council snapshot (the drawer's ear flags,
     * read here in the main process) onto a ShadowRequest that
     * does not already carry one — the same hand-over discipline
     * as the Gemini key. Best-effort: a snapshot that cannot be
     * composed rides as "" and the doll reads the defaults (all
     * ears open), never a crash.
     */
    private fun stampCouncil(request: DollPayloads.ShadowRequest) {
        if (request.councilJson.isNotBlank()) return
        val context = appContext ?: return
        request.councilJson = try {
            com.aztlan.antigravity.data.council.Council.snapshotJson(context)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun awaitReply(messenger: Messenger, agent: String, what: Int, json: String): Bundle? {
        val id = nextRequestId.getAndIncrement()
        val latch = CountDownLatch(1)
        var result: Bundle? = null
        pending[id] = Pending(agent) { data ->
            result = data
            latch.countDown()
        }
        try {
            val msg = Message.obtain(null, what)
            msg.data = Bundle().apply {
                putString(DollPayloads.KEY_JSON, json)
                putInt(DollPayloads.KEY_REQUEST_ID, id)
            }
            msg.replyTo = replyMessenger
            messenger.send(msg)
        } catch (_: Throwable) {
            pending.remove(id)
            return null
        }
        val answered = try {
            latch.await(REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!answered) {
            pending.remove(id)
            return null
        }
        return result
    }

    // --- status ----------------------------------------------------------------

    /** The dolls' state in words, for status surfaces. */
    fun statusLine(context: Context): String {
        val history = DollDeathLog.read(DollDeathLog.logFile(context.filesDir))
        val brainDeath = DollDeathLog.lastDeathLine(history, DollProcess.BRAIN)
        val shadowDeath = DollDeathLog.lastDeathLine(history, DollProcess.SHADOW)
        val brain = if (brainAlive) "brain doll: alive (its own process)"
        else "brain doll: DOWN" + if (brainDeath.isNotEmpty()) " — $brainDeath" else " — not bound yet"
        val shadow = if (shadowAlive) "shadow doll: alive (its own process)"
        else "shadow doll: DOWN" + if (shadowDeath.isNotEmpty()) " — $shadowDeath" else " — not bound yet"
        return "Dolls: $brain; $shadow. Deaths and restarts are written in agent_deaths.log."
    }
}
