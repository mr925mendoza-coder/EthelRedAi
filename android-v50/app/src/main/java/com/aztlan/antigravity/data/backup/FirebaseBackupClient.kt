package com.aztlan.antigravity.data.backup

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The backup's Firebase target (EthelRedAi v44): Firebase Cloud
 * Storage — her existing long arm — fed the SAME memory bundle
 * the Drive target gets.
 *
 * The Firebase app is built AT RUNTIME from the configuration Mar
 * pastes into Settings → BACKUP (project id, app id, API key,
 * storage bucket). No google-services.json is compiled into the
 * APK and no project is invented: unconfigured reads as
 * "backup not configured" in the worker, quietly.
 *
 * Uploads are blocking (Tasks.await with a stated bound) because
 * the caller is the backup worker's IO thread. Any failure throws
 * with the reason — the worker states it and retries by
 * WorkManager's own backoff.
 *
 * v46 — THE DRAWER LAW: the Firebase configuration arrives as a
 * BackupConfig from the caller (the worker's snapshot, or
 * BookRestore's main-process read). This client never constructs
 * AiPreferenceRepository — through v45 it did, in whatever
 * process happened to call it.
 */
object FirebaseBackupClient {

    private const val APP_NAME = "ethel-backup"
    private const val AWAIT_SECONDS = 600L

    /** True when the handed-over configuration is a full Firebase card. */
    fun configured(config: BackupConfig): Boolean = config.firebaseConfigured()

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
        ) ?: throw IllegalStateException("Firebase would not initialize from the Settings configuration")
        return FirebaseStorage.getInstance(app)
    }

    /** Uploads the bundle to one Storage path (live or a dated snapshot). */
    fun upload(context: Context, config: BackupConfig, bundle: File, storagePath: String) {
        val metadata = StorageMetadata.Builder()
            .setContentType("application/zip")
            .setCustomMetadata("source_law", "ELM_UNDER_EGM")
            .setCustomMetadata("kind", "ethel-memory-bundle")
            .build()
        val task = storage(context, config).reference.child(storagePath)
            .putFile(Uri.fromFile(bundle), metadata)
        Tasks.await(task, AWAIT_SECONDS, TimeUnit.SECONDS)
        if (!task.isSuccessful) {
            throw IllegalStateException(
                "Firebase upload failed: " + (task.exception?.message ?: "unknown error")
            )
        }
    }

    /** Downloads the live bundle (restore's road) to a local file. */
    fun downloadLive(context: Context, config: BackupConfig, target: File) {
        target.parentFile?.mkdirs()
        val task = storage(context, config).reference
            .child(BackupPlanner.FIREBASE_LIVE_PATH)
            .getFile(target)
        Tasks.await(task, AWAIT_SECONDS, TimeUnit.SECONDS)
        if (!task.isSuccessful) {
            throw IllegalStateException(
                "Firebase download failed: " + (task.exception?.message ?: "unknown error")
            )
        }
    }
}
