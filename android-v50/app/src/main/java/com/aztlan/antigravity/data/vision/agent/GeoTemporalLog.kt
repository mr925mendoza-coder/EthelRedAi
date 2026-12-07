package com.aztlan.antigravity.data.vision.agent

/**
 * Fleet 0.1.25 — the GEOTEMPORAL pattern from ChatGPT's Pilot Intelligence
 * brief, built locally the way she specified: Palantir's platform is
 * proprietary, so what Fleet takes is the PATTERN, not the product —
 * every tracked entity is a time-stamped series of positions, and the
 * history is queryable as a trail.
 *
 * A Fix is one sighting: when, which temporary track, where in the frame
 * (normalised 0..1, so the trail survives resolution changes), how big
 * (height ratio — the follow distance signal), how sure. The log is a
 * bounded ring (oldest fixes fall off), lives in memory for the session,
 * and can render itself as JSONL — one line per fix — for the mission
 * record. Nothing here identifies a person: temporary track IDs only,
 * positions relative to the camera frame, no images, no biometrics.
 * When a GPS source is wired to the call site, lat/lon ride along on
 * the Fix; until then they stay null and the trail is frame-relative —
 * stated plainly so nobody mistakes it for a ground track.
 */
object GeoTemporalLog {

    data class Fix(
        val atMs: Long,
        val trackId: Int,
        val nx: Float,          // centre x, 0..1 of frame width
        val ny: Float,          // centre y, 0..1 of frame height
        val hRatio: Float,      // box height / frame height
        val score: Float,
        val lat: Double? = null,
        val lon: Double? = null
    )

    private const val MAX_FIXES = 3600        // ~12 min at 5 Hz across all tracks — a session, not an archive
    private val fixes = ArrayDeque<Fix>()

    @Synchronized
    fun reset() { fixes.clear() }

    @Synchronized
    fun record(f: Fix) {
        fixes.addLast(f)
        while (fixes.size > MAX_FIXES) fixes.removeFirst()
    }

    /** Record a whole tracker round in one call (the LocalVisionAgent publish path). */
    @Synchronized
    fun recordTracks(tracks: List<PersonTrack>, frameW: Int, frameH: Int, atMs: Long) {
        if (frameW <= 0 || frameH <= 0) return
        for (t in tracks) {
            val b = t.currentBox()
            record(
                Fix(
                    atMs = atMs, trackId = t.id,
                    nx = (b.cx / frameW).coerceIn(0f, 1f),
                    ny = (b.cy / frameH).coerceIn(0f, 1f),
                    hRatio = (b.h / frameH).coerceIn(0f, 1f),
                    score = t.score
                )
            )
        }
    }

    /** The trail of one track, oldest first — the geotemporal series for that entity. */
    @Synchronized
    fun trail(trackId: Int): List<Fix> = fixes.filter { it.trackId == trackId }

    /** All fixes inside a time window, oldest first. */
    @Synchronized
    fun window(fromMs: Long, toMs: Long): List<Fix> =
        fixes.filter { it.atMs in fromMs..toMs }

    @Synchronized
    fun size(): Int = fixes.size

    /** JSONL rendering for the mission record — one Fix per line. */
    @Synchronized
    fun toJsonLines(trackId: Int? = null): String {
        val src = if (trackId == null) fixes.toList() else trail(trackId)
        return src.joinToString("\n") { f ->
            val lat = f.lat?.toString() ?: "null"
            val lon = f.lon?.toString() ?: "null"
            "{\"t\":${f.atMs},\"track\":${f.trackId},\"nx\":${f.nx},\"ny\":${f.ny},\"h\":${f.hRatio},\"score\":${f.score},\"lat\":$lat,\"lon\":$lon}"
        }
    }
}
