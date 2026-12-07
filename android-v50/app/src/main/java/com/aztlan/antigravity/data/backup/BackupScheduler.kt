package com.aztlan.antigravity.data.backup

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.aztlan.antigravity.data.security.AiPreferenceRepository
import java.util.concurrent.TimeUnit

/**
 * When the memory-bundle backup runs (EthelRedAi v44):
 *
 *   PERIODIC — every ~6 hours, on unmetered Wi-Fi, while
 *   charging (backups are never urgent; the phone charges daily
 *   and the book is patient).
 *
 *   AFTER A GATE COMMIT — debounced: when the Shadow reports a
 *   book change on a reply (Dolls.awaitShadow reads
 *   ShadowReply.bookChanged), one run is enqueued with a short
 *   delay on unmetered Wi-Fi; further commits inside the window
 *   KEEP the pending run instead of stacking new ones.
 *
 * Scheduling is main-process only and never throws: a phone
 * where WorkManager cannot start simply keeps her book locally,
 * and Settings → BACKUP says no backup has run.
 *
 * v46 — THE DRAWER LAW: this scheduler is a main-process citizen,
 * so IT reads the drawer (AiPreferenceRepository.backupConfig)
 * at enqueue time and hands the worker a BackupConfig snapshot
 * as WorkManager input data. The worker never constructs the
 * repository (through v45 it did — the third construction of the
 * drawer, same disease as the dolls'). What rides is
 * configuration + the Drive account's email; the OAuth TOKEN is
 * still minted at runtime by DriveTokenSource and never rides.
 * The periodic request uses ExistingPeriodicWorkPolicy.UPDATE so
 * a Settings → BACKUP save re-arms the standing run with the
 * fresh configuration in the same session.
 */
object BackupScheduler {

    private const val TAG = "BackupScheduler"
    private const val PERIODIC_NAME = "ethel_memory_bundle_periodic"
    private const val SOON_NAME = "ethel_memory_bundle_soon"
    private const val DEBOUNCE_MINUTES = 5L

    /** The drawer's backup snapshot as WorkManager input data (main reads; the worker only receives). */
    private fun configData(context: Context): Data {
        val config = try {
            AiPreferenceRepository(context.applicationContext ?: context).backupConfig()
        } catch (_: Throwable) {
            BackupConfig()
        }
        return Data.Builder().putString(BackupConfig.WORK_KEY, config.toJson()).build()
    }

    fun schedulePeriodic(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresCharging(true)
                .build()
            val request = PeriodicWorkRequestBuilder<MemoryBackupWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(configData(context))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request
            )
        } catch (error: Throwable) {
            Log.i(TAG, "periodic backup not scheduled: ${error.message}")
        }
    }

    /** The gate-commit trigger: one debounced run, unmetered Wi-Fi. */
    fun enqueueSoon(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .build()
            val request = OneTimeWorkRequestBuilder<MemoryBackupWorker>()
                .setConstraints(constraints)
                .setInitialDelay(DEBOUNCE_MINUTES, TimeUnit.MINUTES)
                .setInputData(configData(context))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                SOON_NAME, ExistingWorkPolicy.KEEP, request
            )
        } catch (error: Throwable) {
            Log.i(TAG, "post-commit backup not enqueued: ${error.message}")
        }
    }

    /** Settings → BACKUP's "BACK UP NOW": an immediate run, any network Mar is on. */
    fun enqueueNow(context: Context) {
        try {
            val request = OneTimeWorkRequestBuilder<MemoryBackupWorker>()
                .setInputData(configData(context))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueue(request)
        } catch (error: Throwable) {
            Log.i(TAG, "backup-now not enqueued: ${error.message}")
        }
    }
}
