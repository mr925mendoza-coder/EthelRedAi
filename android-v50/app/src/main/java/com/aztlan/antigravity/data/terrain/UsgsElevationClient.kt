package com.aztlan.antigravity.data.terrain

import com.aztlan.antigravity.data.terrain.DemGrid
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.cos

sealed interface ElevationGridResult {
    data class Success(
        val grid: DemGrid,
        val centerLatitude: Double,
        val centerLongitude: Double,
        val spacingMeters: Double,
        val provider: String = "USGS Elevation Point Query Service (EPQS)"
    ) : ElevationGridResult

    data class Failure(val message: String) : ElevationGridResult
}

/**
 * Fetches point elevations from the USGS Elevation Point Query Service
 * (EPQS, public) and assembles them into a small [DemGrid] centered on a
 * confirmed property location. Follows the same networking pattern as
 * [CensusGeocoder]: HttpURLConnection, org.json, honest failure results —
 * if any sample in the grid fails, the whole fetch fails rather than
 * fabricating a partial terrain.
 */
class UsgsElevationClient {

    suspend fun fetchGrid(
        centerLatitude: Double,
        centerLongitude: Double,
        gridSize: Int = 7,
        spacingMeters: Double = 30.0
    ): ElevationGridResult = withContext(Dispatchers.IO) {
        require(gridSize in 3..15 && gridSize % 2 == 1) { "Grid size must be odd, 3..15." }
        val half = gridSize / 2
        val metersPerDegreeLat = 111_320.0
        val metersPerDegreeLon = metersPerDegreeLat * cos(Math.toRadians(centerLatitude))
        val data = DoubleArray(gridSize * gridSize)
        for (row in 0 until gridSize) {
            for (col in 0 until gridSize) {
                // Row 0 is the northern edge, matching DemGrid's convention.
                val lat = centerLatitude + (half - row) * spacingMeters / metersPerDegreeLat
                val lon = centerLongitude + (col - half) * spacingMeters / metersPerDegreeLon
                val elevation = fetchPoint(lat, lon)
                    ?: return@withContext ElevationGridResult.Failure(
                        "USGS elevation lookup failed for one sample in the grid. " +
                            "Check the connection and try again; no partial terrain was kept."
                    )
                data[row * gridSize + col] = elevation
            }
        }
        ElevationGridResult.Success(
            grid = DemGrid(gridSize, gridSize, spacingMeters, data),
            centerLatitude = centerLatitude,
            centerLongitude = centerLongitude,
            spacingMeters = spacingMeters
        )
    }

    private fun fetchPoint(latitude: Double, longitude: Double): Double? {
        val url = URL(
            "https://epqs.nationalmap.gov/v1/json?x=$longitude&y=$latitude" +
                "&wkid=4326&units=Meters&includeDate=false"
        )
        return try {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "EthelredAI-Fleet (route terrain check)")
            }
            try {
                if (connection.responseCode !in 200..299) return null
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                UsgsElevationParser.parsePoint(body)
            } finally {
                connection.disconnect()
            }
        } catch (failure: Exception) {
            null
        }
    }
}

object UsgsElevationParser {
    /**
     * Parses an EPQS point response. Handles both the current shape
     * ({ "value": "123.4", ... }) and the legacy nested shape
     * ({ "USGS_Elevation_Point_Query_Service": { "Elevation_Query":
     * { "Elevation": 123.4 } } }). USGS nodata (-1000000) and unreadable
     * payloads return null.
     */
    fun parsePoint(body: String): Double? = try {
        val root = JSONObject(body)
        val raw: Any? = when {
            root.has("value") -> root.get("value")
            root.has("USGS_Elevation_Point_Query_Service") -> root
                .getJSONObject("USGS_Elevation_Point_Query_Service")
                .getJSONObject("Elevation_Query")
                .get("Elevation")
            else -> null
        }
        val value = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.toDoubleOrNull()
            else -> null
        }
        value?.takeIf { it.isFinite() && it > -999_999.0 }
    } catch (failure: Exception) {
        null
    }
}
