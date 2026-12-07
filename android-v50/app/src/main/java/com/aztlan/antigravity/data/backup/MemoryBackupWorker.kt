package com.aztlan.antigravity.data.backup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aztlan.antigravity.data.dolls.DollPayloads
import com.aztlan.antigravity.data.dolls.Dolls
import com.google.android.gms.auth.UserRecoverableAuthException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The memory-bundle backup worker (EthelRedAi v44) — WorkManager,
 * MAIN process (WorkManager cannot live in :shadow; the keeper
 * and the scheduler are main-process citizens).
 *
 * One run:
 *   1. The :shadow doll packs a FRESH bundle (MSG_BUILD_BUNDLE —
 *      the Shadow owns the books). If the doll is down, the last
 *      bundle standing at the shared path ships instead; if none
 *      stands, the run retries later, stated in the log.
 *   2. BackupPlanner decides from the Settings state: no target
 *      configured → log "backup not configured", SUCCEED quietly
 *      (never a crash, never an invented project).
 *   3. The SAME bundle file uploads to every configured target —
 *      Firebase Cloud Storage (live + dated snapshot) and Mar's
 *      Google Drive (live + dated snapshot, drive.file only,
 *      token minted at runtime by DriveTokenSource).
 *   4. The status store records time/targets/size for
 *      Settings → BACKUP.
 *
 * The bundle file crosses between the processes through the
 * shared app-private path (filesDir/backup/ — one app, one files
 * dir, all her processes) — the Shadow writes it, this worker
 * ships it. No bundle bytes ride a doll payload.
 *
 * v46 — THE DRAWER LAW: this worker never constructs
 * AiPreferenceRepository. Its configuration arrives as the
 * BackupConfig snapshot BackupScheduler (main process, the
 * drawer's owner side) read at enqueue time and attached as
 * WorkManager input data. Configuration + the Drive account's
 * email ride; the OAuth token still never does.
 */
class MemoryBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val status = BackupStatusStore(context)
        try {
            // 1 — a fresh bundle from the Shadow.
            val request = DollPayloads.ShadowRequest()
            request.kind = DollPayloads.MSG_BUILD_BUNDLE
            val reply = try {
                Dolls.awaitShadow(DollPayloads.MSG_BUILD_BUNDLE, request)
            } catch (_: Throwable) {
                null
            }
            val bundle = MemoryBundle.bundleFile(context.filesDir)
            if (reply == null && !bundle.isFile) {
                Log.i(TAG, "backup: the Shadow doll is down and no bundle stands by — retrying later")
                return@withContext Result.retry()
            }
            if (!bundle.isFile) {
                Log.i(TAG, "backup: no bundle to ship (${reply?.joined() ?: "the Shadow did not answer"})")
                return@withContext Result.retry()
            }

            // 2 — the plan from the configuration snapshot main
            // handed over at enqueue time (the drawer law).
            val snapshot = BackupConfig.fromJson(inputData.getString(BackupConfig.WORK_KEY))
            val config = BackupPlanner.Config().apply {
                firebaseConfigured = snapshot.firebaseConfigured()
                driveConnected = snapshot.driveConnected()
            }
            val today = BackupPlanner.dayOf(System.currentTimeMillis())
            val plan = BackupPlanner.plan(config, today, status.lastSnapshotDay())
            if (!plan.anyTarget) {
                Log.i(TAG, plan.notConfiguredLine)
                status.recordBackup("Last run: ${plan.notConfiguredLine} — connect Firebase or Google in Settings → BACKUP.", null)
                return@withContext Result.success()
            }

            // 3 — ship the same bundle to every configured target.
            val done = mutableListOf<String>()
            var snapshotDone = false
            for (action in plan.actions) {
                when (action) {
                    BackupPlanner.Action.UPLOAD_FIREBASE_LIVE -> {
                        FirebaseBackupClient.upload(context, snapshot, bundle, BackupPlanner.FIREBASE_LIVE_PATH)
                        done.add("Firebase")
                    }
                    BackupPlanner.Action.UPLOAD_FIREBASE_SNAPSHOT -> {
                        FirebaseBackupClient.upload(
                            context, snapshot, bundle, BackupPlanner.firebaseSnapshotPath(today)
                        )
                        snapshotDone = true
                    }
                    BackupPlanner.Action.UPLOAD_DRIVE_LIVE -> {
                        uploadToDrive(context, status, bundle, snapshot.googleAccount, snapshot = false, today = today)
                        done.add("Google Drive")
                    }
                    BackupPlanner.Action.UPLOAD_DRIVE_SNAPSHOT -> {
                        uploadToDrive(context, status, bundle, snapshot.googleAccount, snapshot = true, today = today)
                        snapshotDone = true
                    }
                }
            }

            // 4 — the status line Settings shows.
            val line = "Last backup: ${BackupPlanner.dayOf(System.currentTimeMillis())} — " +
                "${bundle.length()} bytes to ${done.joinToString(" + ")}" +
                if (snapshotDone) " (plus today's dated snapshot)" else ""
            status.recordBackup(line, if (snapshotDone) today else null)
            Log.i(TAG, line)
            Result.success()
        } catch (error: UserRecoverableAuthException) {
            // Mar's consent is needed once — state it, don't retry-storm.
            val line = "Google Drive backup needs your OK once: open Settings → BACKUP " +
                "and tap APPROVE GOOGLE ACCESS."
            status.recordBackup(line, null)
            Log.i(TAG, line)
            Result.success()
        } catch (error: Throwable) {
            Log.i(TAG, "backup failed: ${error.message} — WorkManager will retry with backoff")
            Result.retry()
        }
    }

    /**
     * One Drive leg: resolve the folder scheme (persisted IDs
     * first, by name on first use), then create-or-update the
     * bundle in place — or the dated snapshot in snapshots/.
     * The token is minted inside DriveTokenSource at call time.
     */
    private fun uploadToDrive(
        context: Context, status: BackupStatusStore,
        bundle: File, accountEmail: String, snapshot: Boolean, today: String
    ) {
        val tokenSource = DriveTokenSource.fromAccount(context, accountEmail)
            ?: throw IllegalStateException("no Google account connected")
        val client = DriveBackupClient(DriveBackupClient.HTTP_TRANSPORT, tokenSource)

        val rootId = status.driveFolderId(BackupStatusStore.FOLDER_ROOT)
            ?: client.resolveFolder(BackupPlanner.DRIVE_ROOT_FOLDER, null).also {
                status.saveDriveFolderId(BackupStatusStore.FOLDER_ROOT, it)
            }
        val backupsId = status.driveFolderId(BackupStatusStore.FOLDER_BACKUPS)
            ?: client.resolveFolder(BackupPlanner.DRIVE_BACKUPS_FOLDER, rootId).also {
                status.saveDriveFolderId(BackupStatusStore.FOLDER_BACKUPS, it)
            }
        if (!snapshot) {
            client.uploadFile(backupsId, MemoryBundle.BUNDLE_FILE_NAME, bundle)
        } else {
            val snapshotsId = status.driveFolderId(BackupStatusStore.FOLDER_SNAPSHOTS)
                ?: client.resolveFolder(BackupPlanner.DRIVE_SNAPSHOTS_FOLDER, backupsId).also {
                    status.saveDriveFolderId(BackupStatusStore.FOLDER_SNAPSHOTS, it)
                }
            client.uploadFile(snapshotsId, BackupPlanner.snapshotName(today), bundle)
        }
    }

    companion object {
        private const val TAG = "MemoryBackupWorker"
    }
}
