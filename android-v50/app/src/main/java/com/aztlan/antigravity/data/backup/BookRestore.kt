package com.aztlan.antigravity.data.backup

import android.content.Context
import java.io.File

/**
 * Restore's download leg (EthelRedAi v44, main process): fetch
 * the newest memory bundle from a configured target into the
 * shared bundle path, so the :shadow doll can unpack it
 * (MSG_RESTORE_BOOK — the empty-book law is enforced there, by
 * MemoryBundle, where the book lives).
 *
 * Firebase is tried first when configured (her long arm), then
 * Mar's Drive. No target configured → stated in words. The
 * download lands on the shared path via a .tmp rename, so a
 * half-downloaded bundle never stands in for a good one.
 *
 * v46 — THE DRAWER LAW: the configuration arrives as a
 * BackupConfig from the caller (Settings, in the main process,
 * reads the drawer — the drawer's one owner). This object never
 * constructs the repository itself.
 */
object BookRestore {

    /** Downloads the newest bundle. Returns (landed, stated line). Never throws. */
    fun downloadBundle(context: Context, config: BackupConfig): Pair<Boolean, String> {
        val appContext = context.applicationContext ?: context
        val target = MemoryBundle.bundleFile(appContext.filesDir)
        val temp = File(target.parentFile, target.name + ".download")

        if (config.firebaseConfigured()) {
            try {
                FirebaseBackupClient.downloadLive(appContext, config, temp)
                return finish(temp, target, "Firebase Cloud Storage")
            } catch (error: Throwable) {
                temp.delete()
                // Fall through to Drive when it is connected;
                // the Firebase reason rides along in the line.
                val drive = downloadFromDrive(appContext, config, temp, target)
                if (drive.first) return drive
                return false to "Restore: Firebase failed (${error.message}) and ${drive.second}"
            }
        }
        val drive = downloadFromDrive(appContext, config, temp, target)
        if (drive.first) return drive
        return false to
            if (!config.firebaseConfigured() && !config.driveConnected())
                "Restore: backup not configured — connect Firebase or Google in Settings → BACKUP first."
            else drive.second
    }

    private fun downloadFromDrive(
        context: Context, config: BackupConfig,
        temp: File, target: File
    ): Pair<Boolean, String> {
        val email = config.googleAccount
        if (email.isBlank()) {
            return false to "Google Drive is not connected."
        }
        return try {
            val status = BackupStatusStore(context)
            val client = DriveBackupClient(
                DriveBackupClient.HTTP_TRANSPORT,
                DriveTokenSource(context, email)
            )
            val rootId = status.driveFolderId(BackupStatusStore.FOLDER_ROOT)
                ?: client.findFolder(BackupPlanner.DRIVE_ROOT_FOLDER, null)
                ?: return false to "Google Drive has no '${BackupPlanner.DRIVE_ROOT_FOLDER}' folder yet — run a backup first."
            val backupsId = status.driveFolderId(BackupStatusStore.FOLDER_BACKUPS)
                ?: client.findFolder(BackupPlanner.DRIVE_BACKUPS_FOLDER, rootId)
                ?: return false to "Google Drive has no Backups folder yet — run a backup first."
            val fileId = client.findFile(backupsId, MemoryBundle.BUNDLE_FILE_NAME)
                ?: return false to "Google Drive holds no memory bundle yet — run a backup first."
            client.downloadFile(fileId, temp)
            finish(temp, target, "Google Drive")
        } catch (error: Throwable) {
            temp.delete()
            false to "Google Drive failed (${error.message})."
        }
    }

    private fun finish(temp: File, target: File, sourceName: String): Pair<Boolean, String> {
        if (!temp.isFile || temp.length() == 0L) {
            temp.delete()
            return false to "Restore: $sourceName sent an empty bundle."
        }
        target.parentFile?.mkdirs()
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        return true to "Restore: the newest memory bundle (${target.length()} bytes) " +
            "came down from $sourceName."
    }
}
