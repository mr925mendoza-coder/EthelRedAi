package com.aztlan.antigravity.command.app

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.cos

/** Limits for user-requested OpenFreeMap public-instance offline regions. */
object OfflineMapPolicy {
    const val MAX_TILES = 3_000L
    const val MAX_BYTES = 50_000_000L
    const val MAX_PARALLEL_REQUESTS = 4

    data class Bounds(
        val westLongitude: Double,
        val southLatitude: Double,
        val eastLongitude: Double,
        val northLatitude: Double
    )

    fun estimateTileCount(bounds: Bounds, minZoom: Int, maxZoom: Int): Long? {
        if (!bounds.westLongitude.isFinite() || !bounds.eastLongitude.isFinite() ||
            !bounds.southLatitude.isFinite() || !bounds.northLatitude.isFinite() ||
            bounds.westLongitude !in -180.0..180.0 || bounds.eastLongitude !in -180.0..180.0 ||
            bounds.southLatitude !in -85.05112878..85.05112878 ||
            bounds.northLatitude !in -85.05112878..85.05112878 ||
            bounds.westLongitude >= bounds.eastLongitude ||
            bounds.southLatitude >= bounds.northLatitude ||
            minZoom < 0 || maxZoom < minZoom || maxZoom > 22
        ) return null

        var total = 0L
        for (zoom in minZoom..maxZoom) {
            val scale = 2.0.pow(zoom.toDouble())
            val westX = floor((bounds.westLongitude + 180.0) / 360.0 * scale).toLong()
            val eastX = floor((bounds.eastLongitude + 180.0) / 360.0 * scale).toLong()
            val northY = floor(tileY(bounds.northLatitude, scale)).toLong()
            val southY = floor(tileY(bounds.southLatitude, scale)).toLong()
            val xCount = (eastX - westX + 1L).coerceAtLeast(0L)
            val yCount = (southY - northY + 1L).coerceAtLeast(0L)
            if (xCount > MAX_TILES || yCount > MAX_TILES || xCount * yCount > MAX_TILES) return MAX_TILES + 1
            total += xCount * yCount
            if (total > MAX_TILES) return total
        }
        return total
    }

    fun isWithinTileLimit(bounds: Bounds, minZoom: Int, maxZoom: Int): Boolean =
        estimateTileCount(bounds, minZoom, maxZoom)?.let { it in 1..MAX_TILES } == true

    private fun tileY(latitude: Double, scale: Double): Double {
        val radians = latitude * PI / 180.0
        val sinValue = sin(radians).coerceIn(-0.999999, 0.999999)
        return (1.0 - ln((1.0 + sinValue) / (1.0 - sinValue)) / (2.0 * PI)) / 2.0 * scale
    }
}
