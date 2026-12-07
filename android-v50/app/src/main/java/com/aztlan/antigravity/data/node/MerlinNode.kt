package com.aztlan.antigravity.data.node

import android.content.Context
import com.aztlan.antigravity.data.backup.BackupConfig
import com.aztlan.antigravity.data.brain.BrainRoute
import com.aztlan.antigravity.data.brain.ElmMode
import com.aztlan.antigravity.data.bridge.BridgeClient
import com.aztlan.antigravity.data.bridge.BridgePlace
import com.aztlan.antigravity.data.bridge.FlightBridgeServer
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import java.util.concurrent.TimeUnit

/**
 * THE MERLIN NODE — the Android transport (EthelRedAi v46, Mar's
 * order 2026-12-06): Merlin's door into Ethel Red.
 *
 * TRANSPORT CHOICE, stated plainly: the tree's only Firebase
 * client is Cloud Storage (the memory-bundle backup target Mar
 * already configures — firebase-storage is the one Firebase
 * artifact on the classpath; there is no Firestore or Realtime
 * Database anywhere in the tree or the bench deps). So the node
 * speaks in Storage DOCUMENTS, through the same runtime-built
 * Firebase app pattern FirebaseBackupClient uses, fed by the
 * SAME Firebase card in the drawer (one card, two doors):
 *
 *   merlin-node/<nodeId>/inbox/<id>.json   — command documents in
 *   merlin-node/<nodeId>/outbox/<id>.json  — result documents out
 *   merlin-node/<nodeId>/state.json        — the heartbeat summary
 *
 * A poll loop (~5 s, this object's own thread, MAIN process only)
 * downloads each inbox document, runs it through MerlinNodeCore
 * (parse → seat verdict → route), executes what the gate runs
 * through BrainRoute.runNodeCommand (FlightToolExec — the one
 * apply door), writes the result document, and deletes the inbox
 * document. The heartbeat carries a state SUMMARY only (mode,
 * place, link, battery, last outcomes) — no camera frames, no
 * telemetry firehose. Stick frames are refused in the core's
 * parser, by shape, before any routing.
 *
 * THE SEAT: a node command is treated as the selected agent's
 * output only when MLM is selected and the node is enabled and
 * connected (MerlinNodeCore.seatVerdict). Otherwise the result
 * document carries the stated refusal — ELM/EGM are never
 * substituted for Merlin.
 *
 * The node ships DISABLED (the drawer's node compartment) and
 * does nothing at all until Mar enables it in Settings → LINK.
 * Unconfigured Firebase card → the status line says so; the loop
 * idles, never crashes.
 */
object MerlinNode {

    private const val APP_NAME = "ethel-merlin-node"
    private const val POLL_MS = 5_000L
    private const val AWAIT_SECONDS = 30L
    private const val MAX_DOC_BYTES = 64L * 1024L
    private const val MAX_PER_CYCLE = 10

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var running = false

    @Volatile
    private var connectedFlag = false

    @Volatile
    private var detail = "the node has not run yet"

    private var thread: Thread? = null

    private val seenIds = mutableListOf<String>()
    private val outcomes = ArrayDeque<String>()

    /** True when the last poll cycle completed against the channel. */
    fun connected(): Boolean = connectedFlag

    /** The node's state in one line, for Settings → LINK / AGENT. */
    fun statusLine(): String {
        val context = appContext
        if (context == null) return "Merlin Node: not started."
        val repo = try {
            AiPreferenceRepository(context)
        } catch (_: Throwable) {
            return "Merlin Node: the drawer could not be opened."
        }
        if (!repo.nodeEnabled()) {
            return "Merlin Node: OFF — enable it with the switch above. " +
                "While it is off, MLM states its unavailability and nothing is substituted."
        }
        val config = repo.backupConfig()
        if (!config.firebaseConfigured()) {
            return "Merlin Node: enabled, but the Firebase card in Settings → BACKUP is " +
                "incomplete — the node is fed by that card. Nothing is connected."
        }
        return if (connectedFlag) {
            "Merlin Node: LIVE on '${repo.nodeId()}' — $detail"
        } else {
            "Merlin Node: enabled on '${repo.nodeId()}', not connected yet — $detail"
        }
    }

    /** Starts the poll loop (main process). Idempotent; a disabled node idles inside the loop. */
    fun start(context: Context) {
        appContext = context.applicationContext ?: context
        if (thread?.isAlive == true) return
        running = true
        thread = Thread({ loop() }, "merlin-node").apply {
            isDaemon = true
            start()
        }
    }

    /** Stops the poll loop and drops the connected flag. */
    fun stop() {
        running = false
        connectedFlag = false
        detail = "the node was stopped"
    }

    private fun loop() {
        while (running) {
            try {
                cycle()
            } catch (error: Throwable) {
                connectedFlag = false
                detail = "last cycle failed: ${error.message ?: error.toString()}"
            }
            try {
                Thread.sleep(POLL_MS)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun cycle() {
        val context = appContext ?: return
        val repo = AiPreferenceRepository(context)
        if (!repo.nodeEnabled()) {
            connectedFlag = false
            detail = "the node is off"
            return
        }
        val config = repo.backupConfig()
        if (!config.firebaseConfigured()) {
            connectedFlag = false
            detail = "the Firebase card is incomplete"
            return
        }
        val root = storage(context, config).reference
            .child("merlin-node/" + repo.nodeId())
        val mode = repo.getBrainMode()

        // The inbox: each document is one command (or a refusal).
        val inbox = root.child("inbox")
        val listing = Tasks.await(inbox.listAll(), AWAIT_SECONDS, TimeUnit.SECONDS)
        connectedFlag = true
        var processed = 0
        for (item in listing.items) {
            if (processed >= MAX_PER_CYCLE) break
            processed++
            handleDocument(context, root, item, mode, repo)
        }

        // The heartbeat: a summary out, every cycle.
        // v47: the state document carries the wrapper's FULL
        // surface — the council snapshot (the five ears), the big
        // sandbox's tail, and the backup's last-run line — so the
        // wrapper that hosts her control surface renders the app
        // itself, not a summary of a summary.
        val peer = BridgeClient.peerState
        val state = MerlinNodeCore.stateJson(
            repo.nodeId(), mode.name, true,
            BridgePlace.place.value.name,
            BridgeClient.connected,
            FlightBridgeServer.state.value.linked,
            peer?.batteryPercent ?: -1,
            MerlinNodeCore.copyOf(outcomes.toList()),
            com.aztlan.antigravity.data.council.Council.snapshotJson(context),
            com.aztlan.antigravity.data.council.Council.sandboxTail(context, 8),
            com.aztlan.antigravity.data.backup.BackupStatusStore(context).lastLine(),
            System.currentTimeMillis()
        )
        Tasks.await(
            root.child("state.json").putBytes(state.toByteArray(Charsets.UTF_8)),
            AWAIT_SECONDS, TimeUnit.SECONDS
        )
        detail = "last heartbeat " + java.text.SimpleDateFormat(
            "HH:mm:ss", java.util.Locale.US
        ).format(java.util.Date())
    }

    private fun handleDocument(
        context: Context,
        root: StorageReference,
        item: StorageReference,
        mode: ElmMode,
        repo: AiPreferenceRepository
    ) {
        val fallbackId = item.name.removeSuffix(".json")
        try {
            val bytes = Tasks.await(item.getBytes(MAX_DOC_BYTES), AWAIT_SECONDS, TimeUnit.SECONDS)
            val parsed = MerlinNodeCore.parseCommand(String(bytes, Charsets.UTF_8))
            val id = parsed.id.ifBlank { fallbackId }
            val lines: List<String>
            var ok = false
            when (parsed.kind) {
                MerlinNodeCore.Parsed.Kind.STICKS_REJECTED,
                MerlinNodeCore.Parsed.Kind.REJECTED -> lines = listOf(parsed.reason)
                MerlinNodeCore.Parsed.Kind.COMMAND -> {
                    val verdict = MerlinNodeCore.seatVerdict(mode.name, true, true)
                    if (!verdict.live) {
                        lines = listOf(verdict.statement)
                    } else if (!MerlinNodeCore.isFresh(parsed.id, seenIds)) {
                        lines = listOf("merlin node: command '$id' was already handled — not run twice.")
                        ok = true
                    } else {
                        lines = BrainRoute.runNodeCommand(context, parsed.call, parsed.words)
                        ok = lines.isNotEmpty()
                    }
                }
            }
            noteOutcome((if (ok) "ran: " else "stated: ") + lines.firstOrNull().orEmpty())
            // v47 THE MERLIN EAR: a handled node command is a word
            // spoken on Merlin's channel — it enters the big
            // sandbox as deliberation, wearing the node's stamp.
            // (CouncilBookGate enforces the mute law: a muted
            // MERLIN ear files nothing; the node's own switch and
            // the MLM seat still govern execution, as in v46.)
            try {
                val repo2 = AiPreferenceRepository(context)
                com.aztlan.antigravity.data.council.CouncilBookGate.deliberate(
                    com.aztlan.antigravity.data.council.Council.workspace(context),
                    repo2.councilState(),
                    com.aztlan.antigravity.data.council.CouncilChannels.MERLIN,
                    "Merlin (the node)",
                    "node command '" + (parsed.call?.rawName ?: item.name.removeSuffix(".json")) +
                        "' → " + lines.firstOrNull().orEmpty()
                )
            } catch (_: Throwable) {
                // The sandbox filing is the council's bookkeeping;
                // the command's outcome already stands on its own.
            }
            val result = MerlinNodeCore.resultJson(id, ok, lines, System.currentTimeMillis())
            Tasks.await(
                root.child("outbox/$id.json").putBytes(result.toByteArray(Charsets.UTF_8)),
                AWAIT_SECONDS, TimeUnit.SECONDS
            )
        } catch (error: Throwable) {
            noteOutcome("a document could not be handled: ${error.message ?: error.toString()}")
        } finally {
            try {
                Tasks.await(item.delete(), AWAIT_SECONDS, TimeUnit.SECONDS)
            } catch (_: Throwable) {
                // A document that will not delete is deduped by id
                // on its next read (isFresh) — never run twice.
            }
        }
    }

    private fun noteOutcome(line: String) {
        synchronized(outcomes) {
            outcomes.addLast(line)
            while (outcomes.size > 8) outcomes.removeFirst()
        }
    }

    /** The node's own runtime Firebase app, built from the drawer's Firebase card (FirebaseBackupClient's pattern). */
    private fun storage(context: Context, config: BackupConfig): FirebaseStorage {
        val existing = FirebaseApp.getApps(context).firstOrNull { it.name == APP_NAME }
        val app = existing ?: FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setProjectId(config.firebaseProjectId)
                .setApplicationId(config.firebaseAppId)
                .setApiKey(config.firebaseApiKey)
                .setStorageBucket(config.firebaseBucket)
                .build(),
            APP_NAME
        ) ?: throw IllegalStateException("Firebase would not initialize from the drawer's Firebase card")
        return FirebaseStorage.getInstance(app)
    }
}
