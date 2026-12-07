package com.aztlan.antigravity.data.vision.agent

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Fleet 0.1.25 — Camera Motion Compensation, wired in from the Pilot
 * Intelligence library: BoT-SORT (MIT, (c) 2022 Nir Aharon et al.,
 * tracker/gmc.py in the library copy Mar curated into Drive 'Aclaude').
 *
 * WHAT BoT-SORT DOES (read from its source, not its README): every frame,
 * GMC.apply() estimates a 2x3 warp of the whole frame — sparse optical
 * flow by default — and STrack.multi_gmc() then warps every track's
 * Kalman mean by that same matrix BEFORE association (mc_bot_sort.py:
 * predict -> warp = gmc.apply(...) -> multi_gmc(pool, warp) -> match).
 * That is what keeps its tracks glued while the camera itself moves.
 *
 * WHY FLEET NEEDS IT: FollowMe is ROTATE-FIRST by Mar's order — the drone
 * yaws to keep the person centred, which sweeps the whole scene sideways
 * every frame. 0.1.24's tracker had no compensation for that sweep (its
 * header said so: "approximated by the observation re-anchoring"), so a
 * fast rotation could throw a track outside its IoU gate and drop the lock.
 *
 * THIS IMPLEMENTATION is a clean-room Kotlin version of the same
 * mechanism, sized for a phone: no OpenCV, no pixels. The warp is
 * estimated from the DETECTIONS THEMSELVES — the median centre
 * displacement of confidently matched track/detection pairs is the
 * frame's global motion (a robust translation estimate; the median
 * rejects the person's own movement unless people fill half the frame).
 * The resulting translation warp is applied to every track's Kalman
 * state and last observation before the next association round, exactly
 * where BoT-SORT applies its warp. Rotation/scale terms of the full
 * affine are NOT estimated here — at 5 Hz and drone yaw rates, the
 * per-frame rotational displacement at frame centre is small next to
 * the translation it produces at the person's position; stated plainly
 * so the next builder knows the limit.
 */
object CameraMotion {

    /**
     * A frame warp as pure translation, in pixels. (BoT-SORT's warp is a
     * full 2x3 affine; this is its translation column, which is what a
     * yaw/pan sweep mostly is at the tracked subject.)
     */
    data class Warp(val dx: Float, val dy: Float) {
        fun applyX(cx: Float): Float = cx + dx
        fun applyY(cy: Float): Float = cy + dy
        companion object { val IDENTITY = Warp(0f, 0f) }
    }

    /**
     * Estimate this frame's global motion from matched pairs:
     * (track's previous observation -> the detection it matched).
     * Median displacement per axis; needs >= 2 pairs, else identity.
     * Pairs whose displacement is wildly off the median are discarded
     * and the median recomputed once (one robust pass).
     */
    fun estimate(pairs: List<Pair<PersonBox, PersonBox>>): Warp {
        if (pairs.size < 2) return Warp.IDENTITY
        var dxs = pairs.map { it.second.cx - it.first.cx }
        var dys = pairs.map { it.second.cy - it.first.cy }
        var mx = median(dxs); var my = median(dys)
        val keep = pairs.indices.filter { i ->
            abs(dxs[i] - mx) <= 24f && abs(dys[i] - my) <= 24f
        }
        if (keep.size >= 2 && keep.size < pairs.size) {
            dxs = keep.map { dxs[it] }; dys = keep.map { dys[it] }
            mx = median(dxs); my = median(dys)
        }
        // A "warp" bigger than a third of a typical frame in one 200 ms
        // step is not camera motion, it's a scene cut — refuse it.
        val mag = sqrt(mx * mx + my * my)
        return if (mag > 160f) Warp.IDENTITY else Warp(mx, my)
    }

    private fun median(v: List<Float>): Float {
        if (v.isEmpty()) return 0f
        val s = v.sorted()
        val m = s.size / 2
        return if (s.size % 2 == 1) s[m] else (s[m - 1] + s[m]) / 2f
    }
}
