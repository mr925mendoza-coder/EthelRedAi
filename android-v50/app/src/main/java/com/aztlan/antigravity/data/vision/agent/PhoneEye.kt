package com.aztlan.antigravity.data.vision.agent

import android.graphics.Bitmap
import android.graphics.Color
import com.aztlan.antigravity.data.vision.PilotEyes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fleet 0.1.26 — the PHONE END of the string (see VisualTether).
 *
 * Reads the phone's own camera through the door that already exists:
 * PilotEyes keeps the newest phone-camera frame (AgentVision capture,
 * started from the dashboard with its own toggles). This watcher NEVER
 * displays that feed — per the owner's rule, the pilot's screen shows
 * what the DRONE sees; the phone feed exists for the computer only.
 * Frames are decoded in memory, measured, and dropped.
 *
 * The drone-spotter is the Spotter's method turned around: the blob
 * logic FollowMe uses to find a PERSON in the drone's frame, pointed
 * the other way to find the DRONE in the phone's frame. A drone against
 * sky or ceiling is a compact, high-contrast speck — the spotter hunts
 * the strongest small blob whose grey level stands off its surround,
 * then tracks it by template correlation between watcher ticks, the
 * same grey-template method as the built-in person Tracker. Two hits
 * in a row before the end is called held (the auto-lock discipline).
 *
 * Runs only while a follow session runs (LocalVisionAgent starts and
 * stops it), at ~5 Hz on a 160-px-wide working copy — the A14 budget
 * the rest of the agent already lives by.
 */
object PhoneEye {

    private const val LOOP_MS = 200L
    private const val WORK_W = 160
    private const val MIN_BLOB_PX = 6
    private const val MAX_BLOB_FRAC = 0.06f     // a drone is a speck, not a wall
    private const val CONTRAST_MIN = 38          // grey levels off the surround

    private var job: Job? = null
    @Volatile private var held: Boolean = false
    @Volatile private var hits: Int = 0
    @Volatile private var tmpl: FloatArray? = null   // grey template of the locked speck
    private var tmplCx = 0f; private var tmplCy = 0f
    private var tmplW = 0; private var tmplH = 0

    val isHeld: Boolean get() = held

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        held = false; hits = 0; tmpl = null
        job = scope.launch(Dispatchers.Default) {
            while (isActive) {
                val t0 = System.currentTimeMillis()
                try { tick() } catch (e: Exception) { /* an eye that throws is an eye that blinked */ }
                val dt = LOOP_MS - (System.currentTimeMillis() - t0)
                if (dt > 0) delay(dt)
            }
        }
    }

    fun stop() {
        job?.cancel(); job = null
        held = false; hits = 0; tmpl = null
        VisualTether.notePhoneEnd(null)
    }

    private suspend fun tick() {
        val jpeg = PilotEyes.phoneFrame.value ?: run {
            // Eye closed (capture off / no frame): the phone end is not holding.
            if (held || hits > 0) { held = false; hits = 0; tmpl = null }
            VisualTether.notePhoneEnd(null)
            return
        }
        val bmp = withContext(Dispatchers.Default) {
            android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        } ?: return
        try {
            val sighting = withContext(Dispatchers.Default) { measure(bmp) }
            if (sighting != null) {
                hits++
                if (hits >= 2) {
                    held = true
                    VisualTether.notePhoneEnd(sighting)
                    return
                }
            } else {
                hits = 0; held = false; tmpl = null
            }
            if (!held) VisualTether.notePhoneEnd(null)
        } finally {
            bmp.recycle()
        }
    }

    /** Find (or keep) the drone speck in this phone frame; returns the tether sighting or null. */
    private fun measure(src: Bitmap): VisualTether.Sighting? {
        val h = (WORK_W * src.height.toFloat() / src.width).toInt().coerceIn(8, 400)
        val s = Bitmap.createScaledBitmap(src, WORK_W, h, true)
        val px = IntArray(WORK_W * h)
        s.getPixels(px, 0, WORK_W, 0, 0, WORK_W, h)
        if (s !== src) s.recycle()
        val gray = IntArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            gray[i] = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }
        // If we hold a template, track it first (cheapest, steadiest).
        val tracked = tmpl?.let { trackTemplate(gray, WORK_W, h, it) }
        val box = tracked ?: spotDrone(gray, WORK_W, h)?.also { b ->
            // adopt a fresh template from the spotted speck
            tmplW = maxOf(4, b.w.toInt()); tmplH = maxOf(4, b.h.toInt())
            tmpl = extract(gray, WORK_W, b.cx - tmplW / 2f, b.cy - tmplH / 2f, tmplW, tmplH)
            tmplCx = b.cx; tmplCy = b.cy
        } ?: return null
        if (tracked != null) { tmplCx = box.cx; tmplCy = box.cy }
        val errX = ((box.cx - WORK_W / 2f) / (WORK_W / 2f)).coerceIn(-1f, 1f)
        val size = (box.h / h).coerceIn(0f, 1f)
        return VisualTether.Sighting(errX, size, System.currentTimeMillis())
    }

    /** Grey-template correlation in a window around the last position (the built-in Tracker's method, shrunk). */
    private fun trackTemplate(gray: IntArray, w: Int, h: Int, t: FloatArray): PersonBox? {
        val tw = tmplW; val th = tmplH
        if (tw < 2 || th < 2 || t.size != tw * th) return null
        val searchR = 18
        var bestScore = -1f; var bestX = -1; var bestY = -1
        val x0 = (tmplCx - tw / 2f).toInt(); val y0 = (tmplCy - th / 2f).toInt()
        for (dy in -searchR..searchR step 2) for (dx in -searchR..searchR step 2) {
            val ox = x0 + dx; val oy = y0 + dy
            if (ox < 0 || oy < 0 || ox + tw > w || oy + th > h) continue
            var diff = 0f
            var i = 0
            for (yy in 0 until th) {
                var gi = (oy + yy) * w + ox
                for (xx in 0 until tw) { diff += kotlin.math.abs(gray[gi++] - t[i++]) }
            }
            val score = 1f - (diff / (tw * th)) / 255f
            if (score > bestScore) { bestScore = score; bestX = ox; bestY = oy }
        }
        if (bestX < 0 || bestScore < 0.82f) return null
        return PersonBox(bestX + tw / 2f, bestY + th / 2f, tw.toFloat(), th.toFloat(), bestScore)
    }

    private fun extract(gray: IntArray, w: Int, fx: Float, fy: Float, tw: Int, th: Int): FloatArray {
        val out = FloatArray(tw * th)
        val x0 = fx.toInt().coerceIn(0, maxOf(0, w - tw))
        val h = gray.size / w
        val y0 = fy.toInt().coerceIn(0, maxOf(0, h - th))
        var i = 0
        for (yy in 0 until th) for (xx in 0 until tw) out[i++] = gray[(y0 + yy) * w + (x0 + xx)].toFloat()
        return out
    }

    /**
     * The drone speck: connected runs of pixels that stand off the local
     * background. Sky/ceiling behind a drone is smooth; the drone is the
     * compact thing that differs. Threshold = per-frame median grey;
     * pixels >= CONTRAST_MIN away from it are "different"; the best
     * compact blob in the drone's size band wins.
     */
    private fun spotDrone(gray: IntArray, w: Int, h: Int): PersonBox? {
        val sorted = gray.sortedArray()
        val median = sorted[sorted.size / 2]
        val seen = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var best: IntArray? = null // minX, minY, maxX, maxY, count
        var bestContrast = 0
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (seen[i] || kotlin.math.abs(gray[i] - median) < CONTRAST_MIN) continue
            var sp = 0; stack[sp++] = i; seen[i] = true
            var minX = x; var maxX = x; var minY = y; var maxY = y; var count = 0; var sum = 0
            while (sp > 0) {
                val c = stack[--sp]; count++; sum += gray[c]
                val cx = c % w; val cy = c / w
                if (cx < minX) minX = cx; if (cx > maxX) maxX = cx
                if (cy < minY) minY = cy; if (cy > maxY) maxY = cy
                if (cx > 0 && !seen[c - 1] && kotlin.math.abs(gray[c - 1] - median) >= CONTRAST_MIN) { seen[c - 1] = true; stack[sp++] = c - 1 }
                if (cx < w - 1 && !seen[c + 1] && kotlin.math.abs(gray[c + 1] - median) >= CONTRAST_MIN) { seen[c + 1] = true; stack[sp++] = c + 1 }
                if (cy > 0 && !seen[c - w] && kotlin.math.abs(gray[c - w] - median) >= CONTRAST_MIN) { seen[c - w] = true; stack[sp++] = c - w }
                if (cy < h - 1 && !seen[c + w] && kotlin.math.abs(gray[c + w] - median) >= CONTRAST_MIN) { seen[c + w] = true; stack[sp++] = c + w }
            }
            val bw = maxX - minX + 1; val bh = maxY - minY + 1
            val area = bw.toFloat() * bh
            val fill = if (area > 0f) count / area else 0f
            val frac = count.toFloat() / (w * h)
            val contrast = if (count > 0) kotlin.math.abs(sum / count - median) else 0
            val ok = count >= MIN_BLOB_PX && frac <= MAX_BLOB_FRAC &&
                bw in 2..40 && bh in 2..40 && fill >= 0.30f
            if (ok && (best == null || contrast > bestContrast)) {
                best = intArrayOf(minX, minY, maxX, maxY, count); bestContrast = contrast
            }
        }
        val b = best ?: return null
        return PersonBox(
            (b[0] + b[2] + 1) / 2f, (b[1] + b[3] + 1) / 2f,
            (b[2] - b[0] + 1).toFloat(), (b[3] - b[1] + 1).toFloat(),
            (bestContrast / 255f).coerceIn(0f, 1f)
        )
    }
}
