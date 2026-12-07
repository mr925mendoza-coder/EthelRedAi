package com.aztlan.antigravity.data.nav

import java.io.File
import kotlin.math.hypot
import kotlin.math.min

/** One point on a drawn line: where the twin believed the drone was, and when, and which way her nose pointed. */
data class TrackPoint(
    val atMs: Long,
    val lat: Double,
    val lon: Double,
    val headingDeg: Double
)

/**
 * The drawn track: the twin's line, WRITTEN DOWN.
 *
 * The twin dead reckons in its head, and a head forgets: the estimate lives
 * in RAM, drifts a little every tick, and dies with the process. This store
 * lays every estimate onto a line on disk instead — one line per drone,
 * keyed by drone id, each key with its own stable colour (the coloured
 * string layer: one string per bird in the fleet, one for the solo pilot).
 *
 * Why a line and not just a log: the line is a BASE the reckoning can be
 * checked against. The distance from the current estimate to the drawn
 * polyline ([deviationM]) says how far she has wandered off her own
 * history, and the line's newest end ([lastPoint], [lineHeadingDeg]) is
 * where she was and which way the line was travelling when it was drawn.
 * All of it is local: no network, no API, ever.
 *
 * Persistence is the blackboard pattern: the whole line is rewritten to a
 * temp file and renamed over the old one, so a process death mid-write can
 * never leave a torn line behind. A file that will not parse is treated as
 * NO line — the store starts empty and never crashes the twin over it.
 *
 * Pure Kotlin + java.io, no Android: unit-testable offline, same as
 * DeadReckoner and TwinControl.
 */
class DrawnTrackStore(private val dir: File) {

    private val tracks = HashMap<String, MutableList<TrackPoint>>()
    private val loaded = HashSet<String>()

    /** The drone's line, loaded from disk on first touch (the wake: she opens her eyes and the line is already drawn). */
    @Synchronized
    fun track(droneId: String): List<TrackPoint> {
        ensureLoaded(droneId)
        return tracks[droneId]?.toList() ?: emptyList()
    }

    /**
     * Start a NEW line for this drone (a new pin, a new flight): the old
     * line has done its work and is cleared, in memory and on disk.
     */
    @Synchronized
    fun beginTrack(droneId: String) {
        loaded.add(droneId)
        tracks[droneId] = ArrayList()
        persist(droneId)
    }

    /**
     * Lay one estimate onto the line and write the line down. Points closer
     * than [MIN_STEP_M] to the last drawn point are not new line — standing
     * still does not draw — and are skipped (returns false). Persistence
     * failures are swallowed: the written line must never break flight.
     */
    @Synchronized
    fun append(droneId: String, point: TrackPoint): Boolean {
        ensureLoaded(droneId)
        val line = tracks.getOrPut(droneId) { ArrayList() }
        val last = line.lastOrNull()
        if (last != null && DeadReckoner.distanceM(last.lat, last.lon, point.lat, point.lon) < MIN_STEP_M) return false
        line.add(point)
        if (line.size > MAX_POINTS) line.subList(0, line.size - MAX_POINTS).clear()
        persist(droneId)
        return true
    }

    /** The newest point on the line, or null when nothing has been drawn. */
    @Synchronized
    fun lastPoint(droneId: String): TrackPoint? {
        ensureLoaded(droneId)
        return tracks[droneId]?.lastOrNull()
    }

    /**
     * Heading ALONG the line at its newest end — the direction the line
     * itself is travelling — or null when the line is empty.
     */
    @Synchronized
    fun lineHeadingDeg(droneId: String): Double? = lineHeadingDeg(track(droneId))

    /**
     * Cross-track deviation: how far (lat, lon) sits off this drone's drawn
     * line, in metres. Null when there is no line to measure against.
     */
    @Synchronized
    fun deviationM(droneId: String, lat: Double, lon: Double): Double? =
        deviationM(track(droneId), lat, lon)

    /** This drone's colour: a hex string, stable for a given drone id across restarts. */
    fun colorFor(droneId: String): String =
        PALETTE[(droneId.hashCode() and Int.MAX_VALUE) % PALETTE.size]

    // ------------------------------------------------------------------ disk

    private fun ensureLoaded(droneId: String) {
        if (!loaded.add(droneId)) return
        tracks[droneId] = read(fileFor(droneId))
    }

    private fun fileFor(droneId: String): File {
        val safe = droneId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir, "drawn_track_$safe.csv")
    }

    private fun read(f: File): MutableList<TrackPoint> {
        val out = ArrayList<TrackPoint>()
        try {
            if (!f.exists()) return out
            for (row in f.readLines()) {
                val p = parse(row) ?: continue // a torn or foreign row is skipped, never fatal
                out.add(p)
            }
        } catch (_: Exception) {
            // A corrupt track is no track: start empty, never crash the twin.
            return ArrayList()
        }
        return out
    }

    private fun parse(row: String): TrackPoint? {
        val c = row.split(",")
        if (c.size != 4) return null
        val atMs = c[0].trim().toLongOrNull() ?: return null
        val lat = c[1].trim().toDoubleOrNull() ?: return null
        val lon = c[2].trim().toDoubleOrNull() ?: return null
        val heading = c[3].trim().toDoubleOrNull() ?: return null
        return TrackPoint(atMs, lat, lon, heading)
    }

    /** Atomic write: temp file, then rename over the old line (the Wake BlackboardStore pattern). */
    private fun persist(droneId: String) {
        val line = tracks[droneId] ?: return
        try {
            if (!dir.exists()) dir.mkdirs()
            val target = fileFor(droneId)
            val tmp = File(dir, target.name + ".tmp")
            val sb = StringBuilder(HEADER)
            for (p in line) sb.append("${p.atMs},${p.lat},${p.lon},${p.headingDeg}\n")
            tmp.writeText(sb.toString())
            if (!tmp.renameTo(target)) {
                // Some filesystems refuse to rename over an existing file: clear the way, retry once.
                target.delete()
                if (!tmp.renameTo(target)) tmp.delete()
            }
        } catch (_: Exception) { /* the written line must never break flight */ }
    }

    companion object {
        /** Points closer together than this are the same spot on the line (matches the twin's publish() move threshold). */
        const val MIN_STEP_M = 0.3
        /** The line keeps at most this many points — at [MIN_STEP_M] spacing, kilometres of drawn history. The reckoning base only ever reads the recent end. */
        const val MAX_POINTS = 10_000

        /** Android's placeholder BSSID when the real one cannot be read (location off or not granted): it names no aircraft. */
        private const val UNKNOWN_BSSID = "02:00:00:00:00:00"

        /**
         * The store key for ONE aircraft: the family plus the aircraft's own
         * id — "TELLO:aa:bb:cc:dd:ee:ff" — when an id is known, the family
         * alone when it is not. Two aircraft of one family get two keys, so
         * they draw two lines in two colours: the id, never the family, is
         * what tells birds apart. A missing id, or Android's placeholder
         * BSSID, is no identity at all and falls back to the family key.
         */
        fun keyFor(family: String, aircraftId: String?): String {
            val id = aircraftId?.trim()?.lowercase().orEmpty()
            return if (id.isEmpty() || id == UNKNOWN_BSSID) family else "$family:$id"
        }

        private const val HEADER = "at_ms,lat,lon,heading_deg\n"

        /** One colour per bird: the coloured strings of the fleet layer. */
        private val PALETTE = listOf(
            "#FF5252", "#69F0AE", "#448AFF", "#FFD740",
            "#E040FB", "#40C4FF", "#FF6E40", "#B2FF59"
        )

        /** Heading along the line at its newest end: the bearing of the last segment, or the last point's own heading when the line has a single point. */
        fun lineHeadingDeg(points: List<TrackPoint>): Double? {
            val last = points.lastOrNull() ?: return null
            if (points.size < 2) return last.headingDeg
            val prev = points[points.size - 2]
            return DeadReckoner.bearingDeg(prev.lat, prev.lon, last.lat, last.lon)
        }

        /**
         * Distance from (lat, lon) to the polyline, in metres — the minimum
         * over every segment of the point-to-segment distance, worked in the
         * local flat-earth frame (metres north/east of the query point, the
         * same frame TwinControl steers in). Null when the line is empty.
         */
        fun deviationM(points: List<TrackPoint>, lat: Double, lon: Double): Double? {
            if (points.isEmpty()) return null
            val pts = points.map { DeadReckoner.vectorM(lat, lon, it.lat, it.lon) }
            if (pts.size == 1) return hypot(pts[0].first, pts[0].second)
            var best = Double.MAX_VALUE
            for (i in 0 until pts.size - 1) {
                best = min(best, segmentDistanceM(pts[i], pts[i + 1]))
            }
            return best
        }

        /** Distance from the origin to segment a-b, all in (north, east) metres. */
        private fun segmentDistanceM(a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
            val abN = b.first - a.first
            val abE = b.second - a.second
            val len2 = abN * abN + abE * abE
            if (len2 <= 0.0) return hypot(a.first, a.second)
            val t = (-(a.first * abN + a.second * abE) / len2).coerceIn(0.0, 1.0)
            return hypot(a.first + t * abN, a.second + t * abE)
        }
    }
}
