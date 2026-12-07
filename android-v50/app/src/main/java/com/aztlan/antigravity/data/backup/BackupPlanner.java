package com.aztlan.antigravity.data.backup;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The backup worker's decisions, pure (EthelRedAi v44): given the
 * Settings state and the bundle's facts, what should one backup
 * run DO? The worker (MemoryBackupWorker, main process) executes
 * the plan; the bench pins the decisions — configured vs not,
 * create vs update, snapshot due vs not — without a network, a
 * phone, or a token.
 *
 * THE TARGETS (both Google, both Mar's — no Oracle, ever):
 *   FIREBASE — Firebase Cloud Storage, paths
 *     backups/ethelredai/ethel_memory_bundle.zip (the live bundle)
 *     backups/ethelredai/snapshots/ethel_memory_bundle-<yyyy-MM-dd>.zip
 *   DRIVE — Mar's own Google Drive, via Drive API v3 with the
 *     drive.file scope ONLY, in the folder scheme:
 *     "EthelRedAi" / "Backups" / ethel_memory_bundle.zip (live)
 *     "EthelRedAi" / "Backups" / snapshots/ethel_memory_bundle-<yyyy-MM-dd>.zip
 *   The app creates/resolves those folders by name on first use
 *   and persists their IDs; drive.file means the app can only ever
 *   see and touch files it created itself.
 *
 *   v47 — THE NAME (Mar's law, 2026-12-06): the app is ONE word,
 *   EthelRedAi. The Drive root folder is "EthelRedAi" from v47
 *   on. Backups already written live in the old "Ethel Red AI"
 *   folder and STAY there — nothing is moved or deleted; the app
 *   simply resolves/creates the new folder going forward
 *   (BackupStatusStore's folder-ID cache keys were versioned in
 *   v47 so a stale ID can never steer a write back into the old
 *   folder by accident).
 *
 * NOT CONFIGURED IS A QUIET SUCCESS: when neither target is
 * configured, the plan is empty and the worker logs "backup not
 * configured" and succeeds — never a crash, never an invented
 * project, never a retry storm.
 */
public final class BackupPlanner {

    /** Firebase Storage paths. */
    public static final String FIREBASE_LIVE_PATH =
            "backups/ethelredai/" + MemoryBundle.BUNDLE_FILE_NAME;
    public static final String FIREBASE_SNAPSHOT_PREFIX =
            "backups/ethelredai/snapshots/";

    /** The Drive folder scheme (created/resolved by name, IDs persisted). */
    public static final String DRIVE_ROOT_FOLDER = "EthelRedAi";
    public static final String DRIVE_BACKUPS_FOLDER = "Backups";
    public static final String DRIVE_SNAPSHOTS_FOLDER = "snapshots";

    private BackupPlanner() {}

    /** The Settings-side facts the plan reads. */
    public static final class Config {
        /** Firebase: all four runtime values Mar pastes in Settings → BACKUP. */
        public boolean firebaseConfigured;
        /** Drive: Mar connected a Google account in Settings → BACKUP. */
        public boolean driveConnected;
    }

    public enum Action {
        UPLOAD_FIREBASE_LIVE,
        UPLOAD_FIREBASE_SNAPSHOT,
        UPLOAD_DRIVE_LIVE,
        UPLOAD_DRIVE_SNAPSHOT
    }

    /** One run's plan: the ordered uploads to perform (may be empty). */
    public static final class Plan {
        public final List<Action> actions = new ArrayList<>();
        /** True when at least one target is configured. */
        public boolean anyTarget;
        /** The log line for the not-configured case (exact words). */
        public String notConfiguredLine = "";
    }

    /**
     * Plans one run. {@code lastSnapshotDay} is the yyyy-MM-dd of
     * the last dated snapshot ("" when none); a snapshot is due
     * when it differs from today — one dated copy per day per
     * target, beside the always-current live bundle.
     */
    public static Plan plan(Config config, String today, String lastSnapshotDay) {
        Plan plan = new Plan();
        if (config == null || (!config.firebaseConfigured && !config.driveConnected)) {
            plan.anyTarget = false;
            plan.notConfiguredLine = "backup not configured";
            return plan;
        }
        plan.anyTarget = true;
        boolean snapshotDue = lastSnapshotDay == null
                || !lastSnapshotDay.equals(today == null ? "" : today);
        if (config.firebaseConfigured) {
            plan.actions.add(Action.UPLOAD_FIREBASE_LIVE);
            if (snapshotDue) plan.actions.add(Action.UPLOAD_FIREBASE_SNAPSHOT);
        }
        if (config.driveConnected) {
            plan.actions.add(Action.UPLOAD_DRIVE_LIVE);
            if (snapshotDue) plan.actions.add(Action.UPLOAD_DRIVE_SNAPSHOT);
        }
        return plan;
    }

    /** yyyy-MM-dd for a timestamp, in the device's default zone. */
    public static String dayOf(long epochMillis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(new Date(epochMillis));
    }

    /** The dated snapshot file name for a day. */
    public static String snapshotName(String day) {
        return "ethel_memory_bundle-" + day + ".zip";
    }

    /** The Firebase snapshot path for a day. */
    public static String firebaseSnapshotPath(String day) {
        return FIREBASE_SNAPSHOT_PREFIX + snapshotName(day);
    }

    /** Create-or-update, decided from whether the target already holds the file. */
    public enum WriteDecision { CREATE, UPDATE }

    public static WriteDecision writeDecision(String existingFileId) {
        return (existingFileId == null || existingFileId.isEmpty())
                ? WriteDecision.CREATE : WriteDecision.UPDATE;
    }
}
