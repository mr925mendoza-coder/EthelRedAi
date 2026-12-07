package com.aztlan.antigravity.data.map

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder

data class AddressCandidate(
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val provider: String
)

/** Census-first US geocoder with Photon/OpenStreetMap fallback, ported from SuperTowCenter. */
class AddressSearchClient {
    suspend fun search(query: String): Result<List<AddressCandidate>> = withContext(Dispatchers.IO) {
        if (query.trim().isEmpty()) return@withContext Result.failure(IllegalArgumentException("Enter an address first."))
        val census = runCatching { searchCensus(query.trim()) }.getOrNull().orEmpty()
        if (census.isNotEmpty()) return@withContext Result.success(census)
        runCatching { searchPhoton(query.trim()) }.fold(
            onSuccess = {
                if (it.isEmpty()) Result.failure(IllegalStateException("No address match found. Try a fuller address."))
                else Result.success(it)
            },
            onFailure = { failure ->
                if (failure is CancellationException) throw failure
                Result.failure(IllegalStateException("Address search is unavailable: ${failure.message ?: "network error"}"))
            }
        )
    }

    private fun searchCensus(query: String): List<AddressCandidate> {
        val url = "https://geocoding.geo.census.gov/geocoder/locations/onelineaddress" +
            "?address=${URLEncoder.encode(query, "UTF-8")}&benchmark=Public_AR_Current&format=json"
        val matches = JSONObject(get(url, "EthelRed/MapSearch"))
            .optJSONObject("result")?.optJSONArray("addressMatches") ?: return emptyList()
        return buildList {
            for (index in 0 until matches.length()) {
                val match = matches.optJSONObject(index) ?: continue
                val coordinates = match.optJSONObject("coordinates") ?: continue
                add(
                    AddressCandidate(
                        match.optString("matchedAddress", query),
                        coordinates.optDouble("y"),
                        coordinates.optDouble("x"),
                        "U.S. Census Geocoder"
                    )
                )
            }
        }
    }

    private fun searchPhoton(query: String): List<AddressCandidate> {
        val url = "https://photon.komoot.io/api/?q=${URLEncoder.encode(query, "UTF-8")}&limit=5&lang=en"
        val features = JSONObject(get(url, "EthelRed/PhotonFallback"))
            .optJSONArray("features") ?: return emptyList()
        return buildList {
            for (index in 0 until features.length()) {
                val feature = features.optJSONObject(index) ?: continue
                val coordinates = feature.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                val properties = feature.optJSONObject("properties") ?: continue
                val label = listOfNotNull(
                    listOfNotNull(
                        properties.optString("housenumber").ifBlank { null },
                        properties.optString("street").ifBlank { null }
                    ).joinToString(" ").ifBlank { properties.optString("name").ifBlank { null } },
                    (properties.optString("city").ifBlank { properties.optString("district") })
                        .ifBlank { properties.optString("county").ifBlank { null } },
                    properties.optString("state").ifBlank { null },
                    properties.optString("postcode").ifBlank { null }
                ).joinToString(", ")
                add(
                    AddressCandidate(
                        label.ifBlank { query },
                        coordinates.optDouble(1),
                        coordinates.optDouble(0),
                        "Photon / OpenStreetMap"
                    )
                )
            }
        }
    }

    private fun get(url: String, userAgent: String): String {
        val connection = com.aztlan.antigravity.data.net.NetworkLanes.open(url).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", userAgent)
        }
        return try {
            if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
