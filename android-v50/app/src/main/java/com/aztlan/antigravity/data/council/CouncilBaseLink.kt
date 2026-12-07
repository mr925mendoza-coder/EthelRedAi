package com.aztlan.antigravity.data.council

import android.content.Context
import com.aztlan.antigravity.data.backup.BackupConfig
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * THE BASE EARS' TRANSPORT (EthelRedAi v47): the MIRIL and
 * RESIDENT channels' inbox reader — the same Firebase Storage
 * document family as the Merlin Node (the tree's one Firebase
 * transport), fed by the same Firebase card in the drawer:
 *
 *   council_inbox/miril.json     — one document from Miril
 *   council_inbox/resident.json  — one document from the Resident
 *
 * A document is a word from the base: {"speaker": "...",
 * "text": "...", "state": "...", "action": "...",
 * "profile": "tello", "ts": ...}. On arrival it is filed
 * through the council's gate (CouncilBookGate): the words land
 * in the big sandbox as deliberation, and a (state → action)
 * pair lands in the pilot's logbook through the learn gate,
 * wearing the channel's stamp. The document is then deleted —
 * consumed once, like the node's inbox.
 *
 * THE HONESTY LAW: these ears state UNAVAILABLE until the base
 * actually speaks. Miril is NOT installed on ai-corp-arm-1 yet
 * and the Resident is not chosen; there is no fake data anywhere
 * in this file — availability flips only when a real document
 * is listed in the inbox. A muted ear's documents are LEFT in
 * the inbox, unfiled, until Mar unmutes — muting pauses filings,
 * it does not shred a teacher's words.
 *
 * MAIN PROCESS ONLY (started by EthelRedApplication beside the
 * node). The loop idles quietly whenever the Firebase card is
 * incomplete; it never crashes and never invents a connection.
 */
object CouncilBaseLink {

    private const val APP_NAME = "ethel-council-base"
    private const val POLL_MS = 15_000L
    private const val AWAIT_SECONDS = 30L
    private const val MAX_DOC_BYTES = 64L * 1024L
    private const val INBOX_DIR = "council_inbox"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var running = false

    private var thread: Thread? = null

    /** Per base channel: has a real document ever been listed on its ear? */
    private val heard = mutableMapOf<String, Boolean>()

    /** Per base channel: the last stated line about its ear. */
    private val heardNote = mutableMapOf<String, String>()

    /** Starts the poll loop (main process). Idempotent. */
    fun start(context: Context) {
        appContext = context.applicationContext ?: context
        if (thread?.isAlive == true) return
        running = true
        thread = Thread({ loop() }, "council-base").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running = false
    }

    /** True when a real document from the base has been listed on this channel's ear. */
    fun hasHeard(channel: String): Boolean = heard[channel] == true

    /** The last stated line about a base channel's ear ("" when nothing has been said). */
    fun note(channel: String): String = heardNote[channel] ?: ""

    private fun loop() {
        while (running) {
            try {
                cycle()
            } catch (error: Throwable) {
                for (channel in listOf(CouncilChannels.MIRIL, CouncilChannels.RESIDENT)) {
                    heardNote[channel] =
                        "the base inbox could not be read: ${error.message ?: error.toString()}"
                }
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
        val config = repo.backupConfig()
        if (!config.firebaseConfigured()) {
            for (channel in listOf(CouncilChannels.MIRIL, CouncilChannels.RESIDENT)) {
                heardNote[channel] =
                    "the Firebase card in Settings → BACKUP is incomplete — the base ears are fed by that card"
            }
            return
        }
        val inbox = storage(context, config).reference.child(INBOX_DIR)
        val listing = Tasks.await(inbox.listAll(), AWAIT_SECONDS, TimeUnit.SECONDS)
        val present = listing.items.map { it.name }.toSet()
        val state = repo.councilState()
        val workspace = File(context.filesDir, "shadow")
        for (channel in listOf(CouncilChannels.MIRIL, CouncilChannels.RESIDENT)) {
            val fileName = channel.lowercase() + ".json"
            if (fileName !in present) {
                if (heard[channel] != true) {
                    heardNote[channel] = when (channel) {
                        CouncilChannels.MIRIL ->
                            "no word from the base yet — Miril's home on ai-corp-arm-1 is framed, she is not installed in it"
                        else ->
                            "no word from the base yet — the Resident is not installed on ai-corp-arm-1"
                    }
                }
                continue
            }
            heard[channel] = true
            if (!state.isEnabled(channel)) {
                heardNote[channel] =
                    "a word from the base is waiting in the inbox, unfiled — the ear is MUTED (Settings → COUNCIL)"
                continue
            }
            heardNote[channel] = fileDocument(context, inbox.child(fileName), state, workspace, channel)
        }
    }

    /**
     * Downloads one base document, files it through the gate
     * (sandbox deliberation + a logbook lesson when the document
     * carries a state → action pair), and deletes it. Returns
     * the stated outcome line. Never throws.
     */
    private fun fileDocument(
        context: Context,
        item: StorageReference,
        state: CouncilState,
        workspace: File,
        channel: String
    ): String {
        return try {
            val bytes = Tasks.await(item.getBytes(MAX_DOC_BYTES), AWAIT_SECONDS, TimeUnit.SECONDS)
            val doc = JSONObject(String(bytes, Charsets.UTF_8))
            val speaker = doc.optString("speaker", "").ifBlank { CouncilChannels.displayName(channel) }
            val text = doc.optString("text", "").trim()
            val lines = mutableListOf<String>()
            if (text.isNotEmpty()) {
                lines += CouncilBookGate.deliberate(workspace, state, channel, speaker, text)
            }
            val lessonState = doc.optString("state", "").trim()
            val action = doc.optString("action", "").trim()
            if (lessonState.isNotEmpty() && action.isNotEmpty()) {
                val profile = doc.optString("profile", "").ifBlank {
                    com.aztlan.antigravity.data.shadow.FlightLogbook.PROFILE_TELLO
                }
                lines += CouncilBookGate.fileLesson(
                    workspace, state, channel, profile, lessonState, action,
                    doc.optString("note", "")
                )
            }
            try {
                Tasks.await(item.delete(), AWAIT_SECONDS, TimeUnit.SECONDS)
            } catch (_: Throwable) {
                // A document that will not delete will be re-filed
                // next cycle; the logbook dedupes by hash and the
                // sandbox keeps the second telling visible — stated
                // in the note below, never hidden.
                lines += "(the inbox document would not delete — it may be filed once more)"
            }
            "the base spoke on the $channel ear: " + lines.joinToString(" · ")
        } catch (error: Throwable) {
            "a $channel document arrived but could not be filed: ${error.message ?: error.toString()}"
        }
    }

    /** This link's own runtime Firebase app, built from the drawer's Firebase card (the node's pattern). */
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
