package com.aztlan.antigravity.data.backup;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * JVM tests for v44's backup decisions (BackupPlanner): not
 * configured is a quiet, empty plan with the exact log line;
 * each configured target gets the live bundle; a dated snapshot
 * is due once per day per target; create vs update follows
 * whether the target already holds the file.
 */
public class BackupPlannerTest {

    private BackupPlanner.Config config(boolean firebase, boolean drive) {
        BackupPlanner.Config config = new BackupPlanner.Config();
        config.firebaseConfigured = firebase;
        config.driveConnected = drive;
        return config;
    }

    @Test
    public void notConfiguredIsAnEmptyQuietPlan() {
        BackupPlanner.Plan plan = BackupPlanner.plan(config(false, false), "2026-12-06", "");
        assertFalse(plan.anyTarget);
        assertTrue(plan.actions.isEmpty());
        assertEquals("backup not configured", plan.notConfiguredLine);
    }

    @Test
    public void firebaseOnlyShipsLivePlusFirstSnapshot() {
        BackupPlanner.Plan plan = BackupPlanner.plan(config(true, false), "2026-12-06", "");
        assertTrue(plan.anyTarget);
        assertEquals(2, plan.actions.size());
        assertTrue(plan.actions.contains(BackupPlanner.Action.UPLOAD_FIREBASE_LIVE));
        assertTrue(plan.actions.contains(BackupPlanner.Action.UPLOAD_FIREBASE_SNAPSHOT));
        assertFalse(plan.actions.contains(BackupPlanner.Action.UPLOAD_DRIVE_LIVE));
    }

    @Test
    public void snapshotIsDueOncePerDay() {
        BackupPlanner.Plan plan = BackupPlanner.plan(config(true, true), "2026-12-06", "2026-12-06");
        assertEquals(2, plan.actions.size());
        assertFalse(plan.actions.contains(BackupPlanner.Action.UPLOAD_FIREBASE_SNAPSHOT));
        assertFalse(plan.actions.contains(BackupPlanner.Action.UPLOAD_DRIVE_SNAPSHOT));

        BackupPlanner.Plan nextDay = BackupPlanner.plan(config(true, true), "2026-12-07", "2026-12-06");
        assertEquals(4, nextDay.actions.size());
    }

    @Test
    public void snapshotNamingAndPaths() {
        assertEquals("ethel_memory_bundle-2026-12-06.zip",
                BackupPlanner.snapshotName("2026-12-06"));
        assertEquals("backups/ethelredai/snapshots/ethel_memory_bundle-2026-12-06.zip",
                BackupPlanner.firebaseSnapshotPath("2026-12-06"));
        assertEquals("backups/ethelredai/ethel_memory_bundle.zip",
                BackupPlanner.FIREBASE_LIVE_PATH);
    }

    @Test
    public void createVersusUpdateFollowsExistence() {
        assertEquals(BackupPlanner.WriteDecision.CREATE, BackupPlanner.writeDecision(null));
        assertEquals(BackupPlanner.WriteDecision.CREATE, BackupPlanner.writeDecision(""));
        assertEquals(BackupPlanner.WriteDecision.UPDATE, BackupPlanner.writeDecision("file-123"));
    }
}
