package com.aztlan.antigravity.data.backup

import org.json.JSONObject

/**
 * The backup configuration as plain data (EthelRedAi v46).
 *
 * v44 read this configuration inside MemoryBackupWorker by
 * constructing AiPreferenceRepository in the worker's process —
 * one of the three constructions of the encrypted drawer outside
 * its owner, the multi-process disease Mar diagnosed in the
 * field (the key that "doesn't save": each process cached its
 * own copy of the drawer, and dolls that loaded it before a save
 * never saw the save).
 *
 * v46's law (Mar's drawer design): the drawer has ONE owner —
 * the main process. BackupScheduler, a main-process citizen,
 * reads the drawer's Firebase and Drive compartments at enqueue
 * time and hands this snapshot to the worker as WorkManager
 * input data. The worker never constructs the repository.
 *
 * What rides here is CONFIGURATION: the Firebase project's four
 * runtime values and the connected Google account's EMAIL. The
 * Drive OAuth TOKEN never rides anywhere — it is minted at
 * runtime by GoogleAuthUtil against the account (DriveTokenSource,
 * unchanged law), never passed through WorkManager data, never
 * stored.
 *
 * Pure Kotlin + org.json: JVM-unit-testable.
 */
data class BackupConfig(
    val firebaseProjectId: String = "",
    val firebaseAppId: String = "",
    val firebaseApiKey: String = "",
    val firebaseBucket: String = "",
    val googleAccount: String = ""
) {
    /** All four Firebase values present = the Firebase target is configured. */
    fun firebaseConfigured(): Boolean =
        firebaseProjectId.isNotBlank() && firebaseAppId.isNotBlank() &&
            firebaseApiKey.isNotBlank() && firebaseBucket.isNotBlank()

    /** A Google account email is connected = the Drive target is configured. */
    fun driveConnected(): Boolean = googleAccount.isNotBlank()

    fun toJson(): String {
        val json = JSONObject()
        json.put("firebaseProjectId", firebaseProjectId)
        json.put("firebaseAppId", firebaseAppId)
        json.put("firebaseApiKey", firebaseApiKey)
        json.put("firebaseBucket", firebaseBucket)
        json.put("googleAccount", googleAccount)
        return json.toString()
    }

    companion object {
        /** The WorkManager input-data key the snapshot rides under. */
        const val WORK_KEY = "backup_config_json"

        /** Parses a snapshot; anything malformed is the empty (unconfigured) config. */
        fun fromJson(text: String?): BackupConfig {
            if (text.isNullOrBlank()) return BackupConfig()
            return try {
                val json = JSONObject(text)
                BackupConfig(
                    firebaseProjectId = json.optString("firebaseProjectId", "").trim(),
                    firebaseAppId = json.optString("firebaseAppId", "").trim(),
                    firebaseApiKey = json.optString("firebaseApiKey", "").trim(),
                    firebaseBucket = json.optString("firebaseBucket", "").trim(),
                    googleAccount = json.optString("googleAccount", "").trim()
                )
            } catch (_: Throwable) {
                BackupConfig()
            }
        }
    }
}
