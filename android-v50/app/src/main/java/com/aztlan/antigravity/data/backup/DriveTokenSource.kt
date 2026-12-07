package com.aztlan.antigravity.data.backup

import android.accounts.Account
import android.content.Context
import com.google.android.gms.auth.GoogleAuthUtil

/**
 * Where the Drive worker's OAuth token comes from (EthelRedAi
 * v44) — Mar's correction to Teach's handoff draft, enforced as
 * architecture:
 *
 * The token is minted AT RUNTIME, per backup run, by
 * GoogleAuthUtil against the Google account Mar connected in
 * Settings → BACKUP, for the drive.file scope ONLY. It is never
 * passed through WorkManager input data (Teach's draft did —
 * that would leave it sitting in WorkManager's database), never
 * written to a file, never logged, never stored in preferences.
 * It lives in one local variable for the length of one run.
 *
 * When the account needs Mar's consent (first use), GoogleAuthUtil
 * throws UserRecoverableAuthException; the worker states that in
 * words ("open Settings → BACKUP and tap APPROVE GOOGLE ACCESS
 * once") instead of failing silently or retrying forever.
 */
class DriveTokenSource(
    private val context: Context,
    private val accountEmail: String
) : DriveBackupClient.TokenSource {

    override fun token(): String? {
        val account = Account(accountEmail, "com.google")
        return GoogleAuthUtil.getToken(context, account, "oauth2:$DRIVE_FILE_SCOPE")
    }

    companion object {
        /** The ONLY scope the backup ever asks for. */
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

        /**
         * Builds the runtime source for one connected account, or
         * null when no account is connected. v46: the EMAIL arrives
         * from the caller — main read it from the drawer's Drive
         * compartment (directly, in BookRestore, or as the
         * BackupConfig snapshot, in the worker). Through v45 this
         * factory opened the drawer itself (fromSettings) — one
         * more construction outside the drawer's one owner.
         */
        fun fromAccount(context: Context, email: String?): DriveTokenSource? {
            val account = email?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return DriveTokenSource(context.applicationContext ?: context, account)
        }
    }
}
