package com.aztlan.antigravity.data.map

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection

data class RouteResult(
    val coordinates: List<Pair<Double, Double>>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteStep> = emptyList()
)

data class RouteStep(
    val instruction: String,
    val location: Pair<Double, Double>,
    val distanceMeters: Double
)

/** Public OSRM/OpenStreetMap routing endpoint, ported from SuperTowCenter. */
class OpenRouteClient {
    suspend fun route(from: Pair<Double, Double>, to: Pair<Double, Double>): Result<RouteResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://router.project-osrm.org/route/v1/driving/" +
                    "${from.second},${from.first};${to.second},${to.first}" +
                    "?overview=full&geometries=geojson&steps=true"
                val connection = com.aztlan.antigravity.data.net.NetworkLanes.open(url).apply {
                    requestMethod = "GET"
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "EthelRed/1.1.0 MapLibre routing")
                }
                try {
                    if (connection.responseCode !in 200..299) {
                        throw IllegalStateException("Routing HTTP ${connection.responseCode}")
                    }
                    val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    if (root.optString("code") != "Ok") {
                        throw IllegalStateException(root.optString("message", "No route found"))
                    }
                    val route = root.optJSONArray("routes")?.optJSONObject(0)
                        ?: throw IllegalStateException("No route found")
                    val coordinates = route.optJSONObject("geometry")?.optJSONArray("coordinates")
                        ?: throw IllegalStateException("Route geometry missing")
                    val points = buildList {
                        for (index in 0 until coordinates.length()) {
                            val point = coordinates.optJSONArray(index) ?: continue
                            add(point.optDouble(1) to point.optDouble(0))
                        }
                    }
                    if (points.size < 2) throw IllegalStateException("Route geometry was empty")
                    val steps = buildList {
                        val legs = route.optJSONArray("legs") ?: return@buildList
                        for (legIndex in 0 until legs.length()) {
                            val legSteps = legs.optJSONObject(legIndex)?.optJSONArray("steps") ?: continue
                            for (stepIndex in 0 until legSteps.length()) {
                                val step = legSteps.optJSONObject(stepIndex) ?: continue
                                val maneuver = step.optJSONObject("maneuver") ?: continue
                                val type = maneuver.optString("type")
                                val modifier = maneuver.optString("modifier").replace('-', ' ')
                                val road = step.optString("name").ifBlank { "the road" }
                                val instruction = when (type) {
                                    "arrive" -> "You have arrived at your destination."
                                    "depart" -> "Head toward $road."
                                    "roundabout", "rotary" -> "Enter the roundabout on $road."
                                    else -> "${modifier.replaceFirstChar { it.uppercase() }} onto $road."
                                }
                                val location = maneuver.optJSONArray("location") ?: continue
                                add(
                                    RouteStep(
                                        instruction,
                                        location.optDouble(1) to location.optDouble(0),
                                        step.optDouble("distance")
                                    )
                                )
                            }
                        }
                    }
                    RouteResult(points, route.optDouble("distance"), route.optDouble("duration"), steps)
                } finally {
                    connection.disconnect()
                }
            }
        }
}
