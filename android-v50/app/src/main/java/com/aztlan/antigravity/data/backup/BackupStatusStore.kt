package com.aztlan.antigravity.data.backup

import android.content.Context

/**
 * The backup's non-secret bookkeeping (EthelRedAi v44): the last
 * backup's time/target/size line for Settings → BACKUP, the last
 * dated-snapshot day, and the persisted Drive folder IDs (the
 * resolve-by-name scheme's memory). Plain SharedPreferences —
 * none of this is a credential; the Drive TOKEN is never stored
 * anywhere (DriveTokenSource mints it at runtime).
 */
class BackupStatusStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun recordBackup(line: String, snapshotDay: String?) {
        prefs.edit().apply {
            putString(KEY_LAST_LINE, line)
            if (snapshotDay != null) putString(KEY_SNAPSHOT_DAY, snapshotDay)
            apply()
        }
    }

    fun lastLine(): String =
        prefs.getString(KEY_LAST_LINE, null)
            ?: "No backup has run yet on this phone."

    fun lastSnapshotDay(): String = prefs.getString(KEY_SNAPSHOT_DAY, "") ?: ""

    fun driveFolderId(key: String): String? =
        prefs.getString("drive_folder_$key", null)?.takeIf { it.isNotEmpty() }

    fun saveDriveFolderId(key: String, id: String) {
        prefs.edit().putString("drive_folder_$key", id).apply()
    }

    companion object {
        private const val PREFS = "ethel_backup_status"
        private const val KEY_LAST_LINE = "last_backup_line"
        private const val KEY_SNAPSHOT_DAY = "last_snapshot_day"

        // v47: the cache keys carry the folder scheme's version —
        // the Drive root folder was renamed ("Ethel Red AI" →
        // "EthelRedAi", Mar's one-word law), and an ID cached
        // under the old scheme points into the OLD folder tree.
        // Versioned keys make the worker resolve the new tree by
        // name on its first v47 run; the old folder and its
        // backups are left exactly as they stand.
        const val FOLDER_ROOT = "root_ethelredai"
        const val FOLDER_BACKUPS = "backups_ethelredai"
        const val FOLDER_SNAPSHOTS = "snapshots_ethelredai"
    }
}
