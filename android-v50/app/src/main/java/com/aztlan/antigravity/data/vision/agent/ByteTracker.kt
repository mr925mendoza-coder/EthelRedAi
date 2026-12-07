package com.aztlan.antigravity.data.vision.agent

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Fleet 0.1.24 — the local person tracker behind the Local Vision Agent.
 *
 * A Kotlin implementation of the TECHNIQUES in the Pilot Intelligence
 * research library (~/ETHELREDAI-PILOT-INTELLIGENCE-RESEARCH-PACK.md):
 *
 *  - ByteTrack (MIT, Zhang et al.): two-stage association — high-confidence
 *    detections match first, then LOW-confidence detections get a second
 *    chance against the still-unmatched tracks, so a person who briefly
 *    scores low is not dropped. Per-track Kalman filter on the box.
 *  - OC-SORT (MIT, Cao et al.), simplified: the tracker's anchor is the last
 *    OBSERVATION (real detection), not the Kalman prediction. When a track
 *    is re-matched after a gap, the filter is re-anchored to the observation
 *    (observation-centric re-update), which is what lets it recover after
 *    occlusion instead of drifting away.
 *
 * Honest limits, stated once: association here is GREEDY by IoU (best pair
 * first), not ByteTrack's Hungarian assignment — fine for the handful of
 * people in a drone frame, and it is the known simplification. Appearance
 * (ReID) matching from BoT-SORT is NOT included.
 *
 * 0.1.25: BoT-SORT's camera-motion compensation IS now wired in (see
 * CameraMotion.kt) — a translation warp estimated from the matched pairs
 * themselves and applied to every track between the two association
 * stages, the same slot BoT-SORT's multi_gmc occupies in its pipeline.
 *
 * Temporary track IDs only. No identity, no biometrics, nothing stored.
 */

/** One detector finding, in frame pixels. */
data class PersonBox(
    val cx: Float, val cy: Float, val w: Float, val h: Float, val score: Float
) {
    val left get() = cx - w / 2f
    val top get() = cy - h / 2f
    val right get() = cx + w / 2f
    val bottom get() = cy + h / 2f
}

fun iouBox(a: PersonBox, b: PersonBox): Float {
    val l = max(a.left, b.left); val t = max(a.top, b.top)
    val r = min(a.right, b.right); val bt = min(a.bottom, b.bottom)
    val iw = max(0f, r - l); val ih = max(0f, bt - t)
    val inter = iw * ih
    val union = a.w * a.h + b.w * b.h - inter
    return if (union <= 0f) 0f else inter / union
}

/** Constant-velocity Kalman filter over (cx, cy, w, h) — the standard MOT box filter, compact form. */
class KalmanBox {
    // state: cx, cy, w, h, vx, vy, vw, vh ; covariance kept diagonal-plus-velocity blocks (8x8 as flat arrays)
    private val x = FloatArray(8)
    private val p = FloatArray(64)
    private var initialised = false

    fun init(b: PersonBox) {
        x[0] = b.cx; x[1] = b.cy; x[2] = b.w; x[3] = b.h
        x[4] = 0f; x[5] = 0f; x[6] = 0f; x[7] = 0f
        for (i in 0 until 64) p[i] = 0f
        // position/size uncertainty moderate, velocity uncertainty large (unknown motion)
        p[0] = 10f; p[9] = 10f; p[18] = 10f; p[27] = 10f
        p[36] = 1000f; p[45] = 1000f; p[54] = 1000f; p[63] = 1000f
        initialised = true
    }

    private fun idx(r: Int, c: Int) = r * 8 + c

    /** Advance one step (dt = 1 frame-step). Returns the predicted box. */
    fun predict(): PersonBox {
        if (!initialised) return PersonBox(0f, 0f, 0f, 0f, 0f)
        // x = F x  (F: identity + velocity into position)
        for (i in 0..3) x[i] += x[i + 4]
        // P = F P F^T + Q, computed in place with a scratch copy
        val old = p.copyOf()
        val fp = FloatArray(64)
        for (r in 0..7) for (c in 0..7) {
            var v = old[idx(r, c)]
            if (r < 4) v += old[idx(r + 4, c)]          // left-multiply by F
            fp[idx(r, c)] = v
        }
        for (r in 0..7) for (c in 0..7) {
            var v = fp[idx(r, c)]
            if (c < 4) v += fp[idx(r, c + 4)]           // right-multiply by F^T
            p[idx(r, c)] = v
        }
        // process noise Q: small on position/size, larger on velocity
        p[0] += 1f; p[9] += 1f; p[18] += 1f; p[27] += 1f
        p[36] += 10f; p[45] += 10f; p[54] += 10f; p[63] += 10f
        return box()
    }

    /** Correct with a measurement (the observed box). R is scaled by 1/score: a sure detection pulls harder. */
    fun update(b: PersonBox) {
        if (!initialised) { init(b); return }
        val z = floatArrayOf(b.cx, b.cy, b.w, b.h)
        val rBase = 10f / max(0.2f, b.score)
        // y = z - Hx ; S = H P H^T + R (4x4, the position block + R) ; K = P H^T S^-1
        val s = Array(4) { FloatArray(4) }
        for (r in 0..3) for (c in 0..3) s[r][c] = p[idx(r, c)] + if (r == c) rBase else 0f
        val sInv = invert4(s) ?: return
        val y = FloatArray(4) { z[it] - x[it] }
        // K is 8x4: K[r][c] = sum_k P[r][k] * sInv[k][c], k over position dims
        val k = Array(8) { FloatArray(4) }
        for (r in 0..7) for (c in 0..3) {
            var v = 0f; for (kk in 0..3) v += p[idx(r, kk)] * sInv[kk][c]
            k[r][c] = v
        }
        for (r in 0..7) { var v = 0f; for (c in 0..3) v += k[r][c] * y[c]; x[r] += v }
        // P = (I - K H) P
        val old = p.copyOf()
        for (r in 0..7) for (c in 0..7) {
            var v = old[idx(r, c)]
            for (kk in 0..3) v -= k[r][kk] * old[idx(kk, c)]
            p[idx(r, c)] = v
        }
        // keep sizes sane
        x[2] = x[2].coerceAtLeast(4f); x[3] = x[3].coerceAtLeast(4f)
    }

    fun box(score: Float = 0f): PersonBox = PersonBox(x[0], x[1], x[2], x[3], score)

    /**
     * BoT-SORT's multi_gmc door (0.1.25): shift the filter's position
     * state by the frame's camera warp. Only the position block moves —
     * size is scale, velocity is the subject's own motion estimate and
     * BoT-SORT's warp leaves the same structure standing after its
     * R * P * R^T covariance rotation; with a pure-translation warp the
     * covariance is unchanged, so only the mean translates.
     */
    fun applyWarp(dx: Float, dy: Float) {
        if (!initialised || (dx == 0f && dy == 0f)) return
        x[0] += dx; x[1] += dy
    }

    private fun invert4(m: Array<FloatArray>): Array<FloatArray>? {
        // Gauss-Jordan on a 4x4
        val a = Array(4) { r -> FloatArray(8) { c -> if (c < 4) m[r][c] else if (c - 4 == r) 1f else 0f } }
        for (col in 0..3) {
            var piv = col
            for (r in col + 1..3) if (abs(a[r][col]) > abs(a[piv][col])) piv = r
            if (abs(a[piv][col]) < 1e-6f) return null
            if (piv != col) { val t = a[piv]; a[piv] = a[col]; a[col] = t }
            val d = a[col][col]
            for (c in 0..7) a[col][c] /= d
            for (r in 0..3) if (r != col) {
                val f = a[r][col]
                if (f != 0f) for (c in 0..7) a[r][c] -= f * a[col][c]
            }
        }
        return Array(4) { r -> FloatArray(4) { c -> a[r][c + 4] } }
    }
}

/** A live track: Kalman state + the last real OBSERVATION (the OC-SORT anchor). */
class PersonTrack(val id: Int, first: PersonBox) {
    val kalman = KalmanBox().apply { init(first) }
    var lastObservation: PersonBox = first
        private set
    var hits = 1
        private set
    var missed = 0
        private set
    var score = first.score
        private set

    fun predict(): PersonBox = kalman.predict()

    fun observe(b: PersonBox) {
        // OC-SORT-style: if we were lost, re-anchor to the observation first so
        // the correction starts from what the camera actually saw.
        if (missed > 0) kalman.init(lastObservation)
        kalman.update(b)
        lastObservation = b
        score = b.score
        hits++; missed = 0
    }

    fun markMissed() { missed++ }
    fun currentBox(): PersonBox = kalman.box(score)

    /** 0.1.25: carry this track through the camera's own motion (BoT-SORT multi_gmc). */
    fun applyWarp(w: CameraMotion.Warp) {
        if (w.dx == 0f && w.dy == 0f) return
        kalman.applyWarp(w.dx, w.dy)
        lastObservation = PersonBox(
            lastObservation.cx + w.dx, lastObservation.cy + w.dy,
            lastObservation.w, lastObservation.h, lastObservation.score
        )
    }
}

object ByteTracker {
    private const val HIGH = 0.45f
    private const val LOW = 0.15f
    private const val IOU_STAGE = 0.30f
    private const val IOU_SECOND = 0.20f
    private const val MAX_MISSED = 12          // ~2.4 s at 5 Hz — the occlusion window

    private var nextId = 1
    private val tracks = mutableListOf<PersonTrack>()

    /** The camera warp estimated for the most recent update (0.1.25, BoT-SORT GMC) — exposed for diagnostics. */
    @Volatile var lastWarp: CameraMotion.Warp = CameraMotion.Warp.IDENTITY
        private set

    fun reset() { tracks.clear(); nextId = 1; lastWarp = CameraMotion.Warp.IDENTITY }

    /**
     * Feed one detection round (all person boxes this frame, any score).
     * Returns the live tracks (predicted boxes, smoothed).
     */
    @Synchronized
    fun update(detections: List<PersonBox>): List<PersonTrack> {
        var preds = tracks.associateWith { it.predict() }
        // 0.1.25: snapshot observations BEFORE any matching — observe()
        // overwrites lastObservation during stage 1, and the GMC pair
        // estimate needs the pre-update observation.
        val stage1Before = tracks.associateWith { it.lastObservation }
        val high = detections.filter { it.score >= HIGH }
        val low = detections.filter { it.score in LOW..<HIGH }

        val matchedTracks = mutableSetOf<PersonTrack>()
        val matchedDets = mutableSetOf<PersonBox>()

        // Stage 1: high-confidence detections vs all tracks (greedy by IoU)
        greedyMatch(high, tracks, preds, IOU_STAGE, matchedTracks, matchedDets)

        // 0.1.25 — BoT-SORT GMC, wired in: estimate the camera's own
        // motion from the stage-1 pairs (each track's previous
        // OBSERVATION -> the detection it just matched) and warp every
        // track by it BEFORE stage 2, exactly where BoT-SORT applies
        // multi_gmc (after predict, before the remaining association).
        // Rotate-first following sweeps the scene every frame; without
        // this, that sweep reads as subject motion and breaks IoU gates.
        // NOTE the order in greedyMatch: observe() runs DURING stage 1,
        // so a matched track's lastObservation is ALREADY the new
        // detection here — the pair is (observation before this update,
        // that same detection), which is stage1Before[t] -> the track's
        // current lastObservation.
        val obsBefore = stage1Before
        val pairs = matchedTracks.mapNotNull { t ->
            val before = obsBefore[t] ?: return@mapNotNull null
            before to t.lastObservation
        }
        val warp = CameraMotion.estimate(pairs)
        lastWarp = warp
        if (warp.dx != 0f || warp.dy != 0f) {
            for (t in tracks) {
                t.applyWarp(warp)
                preds[t]?.let { p ->
                    preds = preds.toMutableMap().apply {
                        this[t] = PersonBox(p.cx + warp.dx, p.cy + warp.dy, p.w, p.h, p.score)
                    }
                }
            }
        }

        // Stage 2 (ByteTrack's second chance): low-confidence detections vs the rest
        val rest = tracks.filter { it !in matchedTracks }
        greedyMatch(low, rest, preds, IOU_SECOND, matchedTracks, matchedDets)

        for (t in tracks) if (t !in matchedTracks) t.markMissed()
        // New tracks only from unmatched HIGH detections (never from a low flicker)
        for (d in high) if (d !in matchedDets) tracks.add(PersonTrack(nextId++, d))
        tracks.removeAll { it.missed > MAX_MISSED }
        return tracks.toList()
    }

    private fun greedyMatch(
        dets: List<PersonBox>,
        pool: List<PersonTrack>,
        preds: Map<PersonTrack, PersonBox>,
        iouMin: Float,
        matchedTracks: MutableSet<PersonTrack>,
        matchedDets: MutableSet<PersonBox>
    ) {
        val pairs = mutableListOf<Triple<Float, PersonTrack, PersonBox>>()
        for (d in dets) for (t in pool) {
            val v = iouBox(preds[t] ?: t.currentBox(), d)
            if (v >= iouMin) pairs.add(Triple(v, t, d))
        }
        pairs.sortByDescending { it.first }
        for ((_, t, d) in pairs) {
            if (t in matchedTracks || d in matchedDets) continue
            t.observe(d)
            matchedTracks.add(t); matchedDets.add(d)
        }
    }
}
