package com.aztlan.antigravity.command

import com.aztlan.antigravity.command.app.OfflineMapPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapPolicyTest {
    @Test
    fun smallUserSelectedAreaFitsThePublicTileQuota() {
        val bounds = OfflineMapPolicy.Bounds(-117.17, 32.71, -117.15, 32.73)
        val estimated = OfflineMapPolicy.estimateTileCount(bounds, 12, 14)
        assertNotNull(estimated)
        assertTrue(estimated!! in 1..OfflineMapPolicy.MAX_TILES)
        assertTrue(OfflineMapPolicy.isWithinTileLimit(bounds, 12, 14))
    }

    @Test
    fun worldAreaIsRejectedBeforeDownload() {
        val bounds = OfflineMapPolicy.Bounds(-179.0, -80.0, 179.0, 80.0)
        val estimated = OfflineMapPolicy.estimateTileCount(bounds, 0, 8)
        assertNotNull(estimated)
        assertTrue(estimated!! > OfflineMapPolicy.MAX_TILES)
        assertFalse(OfflineMapPolicy.isWithinTileLimit(bounds, 0, 8))
    }

    @Test
    fun invalidAndAntimeridianBoundsFailClosed() {
        assertNull(OfflineMapPolicy.estimateTileCount(
            OfflineMapPolicy.Bounds(10.0, -1.0, -10.0, 1.0), 8, 10
        ))
        assertNull(OfflineMapPolicy.estimateTileCount(
            OfflineMapPolicy.Bounds(-181.0, -1.0, 10.0, 1.0), 8, 10
        ))
        assertNull(OfflineMapPolicy.estimateTileCount(
            OfflineMapPolicy.Bounds(-10.0, -90.0, 10.0, 1.0), 8, 10
        ))
    }

    @Test
    fun serviceLimitsAreFixedToPublishedTerms() {
        assertEquals(3_000L, OfflineMapPolicy.MAX_TILES)
        assertEquals(50_000_000L, OfflineMapPolicy.MAX_BYTES)
        assertEquals(4, OfflineMapPolicy.MAX_PARALLEL_REQUESTS)
    }
}
