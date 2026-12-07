package com.aztlan.antigravity.data.nav

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Fleet 0.1.29 (wind layer) — the FORECAST leg.
 *
 * There is no wind sensor in the phone and no Android API into the stock
 * weather app (that app fetches from the internet itself). So the forecast
 * comes from the same kind of place it does: Open-Meteo, a free weather
 * service that needs NO API key and NO account — the only kind of cloud
 * this project uses. One small GET at the phone's GPS, throttled to once
 * per 10 minutes, cached between flights.
 *
 * Advisory only, by design: a failed fetch (no signal, service down) means
 * "no forecast", never a blocked flight and never an invented number. The
 * in-flight truth is the learned wind in WindEstimator; this is the
 * briefing before takeoff.
 */
object WindService {

    @Volatile var latest: WindForecast.Reading? = null; private set

    private var lastFetchMs = 0L
    @Volatile private var fetching = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val FETCH_EVERY_MS = 10 * 60_000L

    /** Called with every GPS fix (DroneTwin.noteGps); throttles itself. */
    fun maybeFetch(lat: Double, lon: Double) {
        val now = System.currentTimeMillis()
        if (fetching || now - lastFetchMs < FETCH_EVERY_MS) return
        fetching = true
        lastFetchMs = now
        scope.launch {
            try { latest = fetch(lat, lon) ?: latest } catch (_: Exception) { /* advisory only */ }
            finally { fetching = false }
        }
    }

    private fun fetch(lat: Double, lon: Double): WindForecast.Reading? {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=wind_speed_10m,wind_direction_10m,wind_gusts_10m"
        )
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
        }
        try {
            if (conn.responseCode != 200) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val cur = JSONObject(text).optJSONObject("current") ?: return null
            if (!cur.has("wind_speed_10m") || !cur.has("wind_direction_10m")) return null
            return WindForecast.Reading(
                speedKmh = cur.optDouble("wind_speed_10m", 0.0),
                gustKmh = cur.optDouble("wind_gusts_10m", cur.optDouble("wind_speed_10m", 0.0)),
                fromDeg = cur.optDouble("wind_direction_10m", 0.0),
                atMs = System.currentTimeMillis()
            )
        } finally {
            conn.disconnect()
        }
    }

    /** The spoken briefing line, or "" when there is no fresh forecast. */
    fun brief(): String {
        val r = latest ?: return ""
        if (System.currentTimeMillis() - r.atMs > WindForecast.FRESH_MS) return ""
        return WindForecast.line(r)
    }

    /** The fresh no-go reading, if any (TwinPilot speaks it at arm time). */
    fun noGo(): WindForecast.Reading? {
        val r = latest ?: return null
        if (System.currentTimeMillis() - r.atMs > WindForecast.FRESH_MS) return null
        return if (WindForecast.isNoGo(r)) r else null
    }
}
