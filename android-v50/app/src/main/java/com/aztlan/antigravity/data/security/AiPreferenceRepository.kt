package com.aztlan.antigravity.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aztlan.antigravity.data.backup.BackupConfig
import com.aztlan.antigravity.data.brain.ElmMode
import com.aztlan.antigravity.data.brain.ElmRouter
import com.aztlan.antigravity.ui.SupportedAiEngine

/**
 * THE DRAWER (EthelRedAi v46 — Mar's design, 2026-12-06
 * 19:14–19:16 PST): one drawer, with compartments, and ONE
 * owner.
 *
 * THE FIELD DIAGNOSIS (2026-12-06 18:50 PST): in v45 this
 * repository was constructed independently in all three doll
 * processes. EncryptedSharedPreferences is single-process: each
 * process cached its own in-memory map, so :brain and :shadow
 * dolls that loaded the drawer before Mar saved his Gemini key
 * never saw it ("the key doesn't save"; EGM silent) — until a
 * force-stop made every process re-read the drawer from disk,
 * where the key had been written all along. Mar's force-stop
 * test proved it in the field.
 *
 * THE LAW FROM v46: this class is constructed ONLY in the main
 * process. The dolls never open the drawer:
 *   - the Gemini key crosses to :brain inside the BrainGeneration
 *     IPC payload at call time (DollPayloads.ElmRequest.geminiKey)
 *     — main reads it, the payload carries it, the doll uses it
 *     for that pass and discards it;
 *   - the Shadow's Teach lane gets the key the same way, on the
 *     ShadowRequest that asks for the lookup;
 *   - the backup worker receives its configuration as a snapshot
 *     (BackupConfig) that BackupScheduler — main-process — reads
 *     here at enqueue time.
 *
 * THE COMPARTMENTS (DrawerKeys): every saved thing is a card in
 * its own compartment — card.gemini.* → the brain, card.firebase.*
 * and card.drive.* → backup, card.merlin_node.* → the Merlin
 * Node — so saving one card never touches another.
 *
 * THE PROOF: a save is not believed until it is read back.
 * [saveApiKeyVerified] writes, then reads the drawer again in the
 * same session and compares — Settings states the result in
 * words, and no force-stop funeral is ever needed again.
 */
class AiPreferenceRepository(context: Context) {

    companion object {
        const val PREF_FILE_NAME = "ethyl_red_secure_prefs"

        /** The channel name the Merlin Node answers to until Mar names it. */
        const val DEFAULT_NODE_ID = "ethel-node"
    }

    private val masterKey: MasterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val sharedPreferences: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        PREF_FILE_NAME,
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun saveSelectedEngine(engine: SupportedAiEngine) {
        // Gemini is intentionally the only supported engine.
        sharedPreferences.edit().putString(DrawerKeys.SELECTED_ENGINE, SupportedAiEngine.GEMINI_FLASH_LITE.name).apply()
    }

    fun getSelectedEngine(): SupportedAiEngine = SupportedAiEngine.GEMINI_FLASH_LITE

    /**
     * The ELM / EGM / MLM brain toggle (v40; MLM added v46,
     * Settings → AGENT). ELM is the default: her two bundled local
     * brains, no key, no network. EGM selects Gemini 3.5 Flash
     * Lite. MLM selects Merlin through the Merlin Node. The law
     * (ElmRouter): the button Mar presses IS the brain — ELM never
     * consults Gemini, an unreachable EGM is an explicit
     * UNAVAILABLE statement, and MLM never falls back to either.
     */
    fun getBrainMode(): ElmMode =
        ElmRouter.parseMode(sharedPreferences.getString(DrawerKeys.BRAIN_MODE, null))

    fun setBrainMode(mode: ElmMode) {
        sharedPreferences.edit().putString(DrawerKeys.BRAIN_MODE, mode.name).apply()
    }

    private fun keySlot(engine: SupportedAiEngine): String = DrawerKeys.GEMINI_API_KEY

    fun saveApiKey(engine: SupportedAiEngine, apiKey: String) {
        sharedPreferences.edit().putString(keySlot(engine), apiKey.trim()).apply()
    }

    /**
     * Saves the Gemini key and PROVES it in the same session:
     * write, then read the drawer back and compare. True only
     * when the read-back matches what was saved — the status
     * Settings shows, and the end of the force-stop workaround.
     */
    fun saveApiKeyVerified(engine: SupportedAiEngine, apiKey: String): Boolean {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) return false
        saveApiKey(engine, trimmed)
        return getApiKey(engine) == trimmed
    }

    fun getApiKey(engine: SupportedAiEngine): String? =
        sharedPreferences.getString(keySlot(engine), null)?.trim()?.takeIf { it.isNotEmpty() }

    fun getActiveApiKey(): String? = getApiKey(SupportedAiEngine.GEMINI_FLASH_LITE)

    fun clearCredentials(engine: SupportedAiEngine) {
        sharedPreferences.edit().remove(keySlot(engine)).apply()
    }

    // --- the Firebase + Drive cards → backup --------------------------------
    //
    // The memory bundle's cloud configuration, in the same drawer,
    // each card in its own compartment. NOTHING here is baked into
    // the APK and nothing is invented: a target Mar has not
    // configured reads as "not configured" and the backup worker
    // says exactly that and succeeds quietly.
    //
    // Firebase: the four runtime values of Mar's own Firebase
    // project (the app builds its FirebaseOptions from them at
    // backup time — no google-services.json is compiled in).
    // Drive: the EMAIL of the Google account Mar connects; the
    // OAuth token itself is NEVER stored — GoogleAuthUtil mints
    // it at runtime, per call (DriveTokenSource).

    fun saveFirebaseBackupConfig(projectId: String, appId: String, apiKey: String, bucket: String) {
        sharedPreferences.edit()
            .putString(DrawerKeys.FIREBASE_PROJECT_ID, projectId.trim())
            .putString(DrawerKeys.FIREBASE_APP_ID, appId.trim())
            .putString(DrawerKeys.FIREBASE_API_KEY, apiKey.trim())
            .putString(DrawerKeys.FIREBASE_BUCKET, bucket.trim())
            .apply()
    }

    /** Read-back proof for the backup cards, same law as the key: write believed only when re-read. */
    fun firebaseBackupConfigVerified(projectId: String, appId: String, apiKey: String, bucket: String): Boolean =
        firebaseProjectId() == projectId.trim() && firebaseAppId() == appId.trim() &&
            firebaseApiKey() == apiKey.trim() && firebaseBucket() == bucket.trim()

    fun firebaseProjectId(): String? = pref(DrawerKeys.FIREBASE_PROJECT_ID)
    fun firebaseAppId(): String? = pref(DrawerKeys.FIREBASE_APP_ID)
    fun firebaseApiKey(): String? = pref(DrawerKeys.FIREBASE_API_KEY)
    fun firebaseBucket(): String? = pref(DrawerKeys.FIREBASE_BUCKET)

    /** All four values present = the Firebase target is configured. */
    fun firebaseBackupConfigured(): Boolean =
        firebaseProjectId() != null && firebaseAppId() != null &&
            firebaseApiKey() != null && firebaseBucket() != null

    fun saveGoogleAccount(email: String) {
        sharedPreferences.edit().putString(DrawerKeys.DRIVE_GOOGLE_ACCOUNT, email.trim()).apply()
    }

    fun googleAccount(): String? = pref(DrawerKeys.DRIVE_GOOGLE_ACCOUNT)

    /** The whole backup configuration as one snapshot (BackupScheduler hands it to the worker). */
    fun backupConfig(): BackupConfig = BackupConfig(
        firebaseProjectId = firebaseProjectId() ?: "",
        firebaseAppId = firebaseAppId() ?: "",
        firebaseApiKey = firebaseApiKey() ?: "",
        firebaseBucket = firebaseBucket() ?: "",
        googleAccount = googleAccount() ?: ""
    )

    // --- the Merlin Node card → the node --------------------------------------
    //
    // The node's own compartment: its fleet/node id and its enable
    // switch. The node ships DISABLED — Mar enables it in
    // Settings → LINK. The Firebase card above feeds the node's
    // channel (the same Firebase project carries backup and the
    // node; one card, two doors).

    /** The node's channel name; Mar's default until he names his fleet's node. */
    fun nodeId(): String = pref(DrawerKeys.NODE_ID) ?: DEFAULT_NODE_ID

    fun nodeEnabled(): Boolean =
        sharedPreferences.getBoolean(DrawerKeys.NODE_ENABLED, false)

    fun saveNodeConfig(nodeId: String, enabled: Boolean) {
        sharedPreferences.edit()
            .putString(DrawerKeys.NODE_ID, nodeId.trim().ifEmpty { DEFAULT_NODE_ID })
            .putBoolean(DrawerKeys.NODE_ENABLED, enabled)
            .apply()
    }

    fun setNodeEnabled(enabled: Boolean) {
        sharedPreferences.edit().putBoolean(DrawerKeys.NODE_ENABLED, enabled).apply()
    }

    // --- the council card → the five ears -------------------------------------
    //
    // v47: the council compartment (CouncilDrawerKeys) — one mute
    // flag per teacher channel. Ears are OPEN by default: an
    // absent flag reads open, and only Mar's explicit mute in
    // Settings → COUNCIL closes one. Read here, in the main
    // process (the drawer's one owner), into the CouncilState
    // snapshot that crosses to the dolls and rides the node's
    // state document.

    /** True when [channel]'s ear is open (not muted). Unknown channels read open. */
    fun councilEarOpen(channel: String): Boolean {
        val key = com.aztlan.antigravity.data.council.CouncilDrawerKeys.keyFor(channel)
        if (key.isEmpty()) return true
        return sharedPreferences.getBoolean(key, true)
    }

    /** Mar's mute switch for one ear (Settings → COUNCIL). */
    fun setCouncilEarOpen(channel: String, open: Boolean) {
        val key = com.aztlan.antigravity.data.council.CouncilDrawerKeys.keyFor(channel)
        if (key.isEmpty()) return
        sharedPreferences.edit().putBoolean(key, open).apply()
    }

    /** The council snapshot's drawer half: every ear's flag, as the registry reads it. */
    fun councilState(): com.aztlan.antigravity.data.council.CouncilState {
        val state = com.aztlan.antigravity.data.council.CouncilState()
        for (channel in com.aztlan.antigravity.data.council.CouncilChannels.ALL) {
            state.setEnabled(channel, councilEarOpen(channel))
        }
        return state
    }

    private fun pref(key: String): String? =
        sharedPreferences.getString(key, null)?.trim()?.takeIf { it.isNotEmpty() }
}
