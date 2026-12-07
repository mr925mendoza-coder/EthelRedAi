package com.aztlan.antigravity.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The backup snapshot (v46): the BackupConfig BackupScheduler
 * hands the worker as WorkManager input data (the drawer law —
 * the worker never constructs the repository). Round-trips
 * whole; malformed input reads as the empty, unconfigured
 * snapshot; the configured flags are all-or-nothing per target.
 */
class BackupConfigTest {

    @Test fun jsonRoundTrips() {
        val config = BackupConfig(
            firebaseProjectId = "proj", firebaseAppId = "app",
            firebaseApiKey = "key", firebaseBucket = "bucket",
            googleAccount = "mar@example.com"
        )
        assertEquals(config, BackupConfig.fromJson(config.toJson()))
    }

    @Test fun malformedReadsAsUnconfigured() {
        assertEquals(BackupConfig(), BackupConfig.fromJson(null))
        assertEquals(BackupConfig(), BackupConfig.fromJson(""))
        assertEquals(BackupConfig(), BackupConfig.fromJson("not json"))
        assertEquals(BackupConfig(), BackupConfig.fromJson("{}"))
    }

    @Test fun configuredFlagsAreHonest() {
        assertFalse(BackupConfig().firebaseConfigured())
        assertFalse(BackupConfig(firebaseProjectId = "p").firebaseConfigured())
        assertTrue(
            BackupConfig(
                firebaseProjectId = "p", firebaseAppId = "a",
                firebaseApiKey = "k", firebaseBucket = "b"
            ).firebaseConfigured()
        )
        assertFalse(BackupConfig().driveConnected())
        assertTrue(BackupConfig(googleAccount = "mar@example.com").driveConnected())
    }

    @Test fun theWorkKeyIsStable() {
        // MemoryBackupWorker reads exactly this key; a rename must
        // break loudly here, not silently in the field.
        assertEquals("backup_config_json", BackupConfig.WORK_KEY)
    }
}
