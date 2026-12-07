package com.aztlan.antigravity.data.vision

import android.graphics.Bitmap
import com.aztlan.antigravity.data.DroneHub
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern

/**
 * SuperViz-style "eyes" for the AI agent, built to cost as little as possible.
 *
 *  - Nothing is ever sent continuously. One downscaled still goes out ONLY when the pilot's own
 *    words ask the agent to look (see [wantsVision]), and only to Gemini 3.5 Flash Lite.
 *  - Stills are shrunk to [MAX_SIDE] px on the long edge and JPEG-compressed, which is what
 *    keeps the per-call token cost small.
 *  - A per-session call cap ([MAX_CALLS_PER_SESSION]) stops a runaway bill. Reset with [resetBudget].
 *
 * Frame sources: the LH-X / WiFi UAV decoded JPEG frames, and the Tello camera tile when it is
 * on screen (it is a TextureView, which can only be read on the main thread).
 */
object VisionFrameSource {
    const val MAX_SIDE = 512
    const val JPEG_QUALITY = 60
    // Reading a page needs real pixels: the screen eye gets a bigger, cleaner still than the camera eyes.
    const val SCREEN_MAX_SIDE = 1600
    const val SCREEN_JPEG_QUALITY = 85
    // A plain "what is on my screen" does not need page-reading pixels: a small glance costs a fraction of the tokens.
    const val SCREEN_GLANCE_SIDE = 960
    const val SCREEN_GLANCE_QUALITY = 70
    const val MAX_CALLS_PER_SESSION = 60

    /** Registered by the dashboard's Tello camera tile; returns the current picture or null. */
    @Volatile var telloGrab: (() -> Bitmap?)? = null

    /** Registered by the KY UFO video view (Fleet 0.1.16); returns the current picture or null. MAIN thread. */
    @Volatile var kyGrab: (() -> Bitmap?)? = null

    /**
     * The current picture from WHICHEVER drone lane is linked (Wi-Fi UAV, KY, or Tello), or null.
     * One door for photo, recording, Follow Me and the AI look. Call on the MAIN thread.
     */
    fun liveFrame(): Bitmap? = when {
        DroneHub.wifiUav.state.value.connected -> DroneHub.wifiUav.frame.value
        DroneHub.ky.state.value.connected -> kyGrab?.invoke()
        DroneHub.tello.state.value.connected -> telloGrab?.invoke()
        else -> null
    }

    @Volatile var callsUsed: Int = 0
        private set

    fun resetBudget() { callsUsed = 0 }
    fun budgetLeft(): Int = (MAX_CALLS_PER_SESSION - callsUsed).coerceAtLeast(0)
    fun noteCall() { callsUsed++ }

    private val intent: Pattern = Pattern.compile(
        "\\b(what do you see|what can you see|what('s| is| are) (that|those|this|in front|ahead|below|around|there)|" +
            "look (at|around|ahead|down|forward)|describe (the )?(view|scene|camera|picture|surroundings|what)|" +
            "see anything|anything (ahead|in front)|what am i looking at|(check|how (is|does|do)) (the |this |that |my )?(framing|shot|composition|frame)( look)?|is (it|this|that|everything) in frame)\\b",
        Pattern.CASE_INSENSITIVE
    )

    /** True when the pilot is asking the agent to look at the camera. */
    fun wantsVision(text: String): Boolean = intent.matcher(text).find()

    // Fleet 0.1.14: the other two eyes. "my phone / around me / here" = the phone's own
    // camera; "screen / read this / on my screen" = the screen share. Anything else that
    // asks to look stays with the active pilot's drone camera, as before.
    private val phoneIntent: Pattern = Pattern.compile(
        "\\b(phone camera|my camera|around me|around here|in front of me|behind me|over here|through the phone|phone's camera)\\b",
        Pattern.CASE_INSENSITIVE
    )
    private val screenIntent: Pattern = Pattern.compile(
        "\\b(my screen|the screen|on (my|the) screen|read (me |out |aloud |back )?(this|that|it|the|my|page|book|text|article)|read aloud|read to me|" +
            "this page|the page|what does (it|this|that) say|what('s| is) on (my|the) screen|look at (my|the) screen)\\b",
        Pattern.CASE_INSENSITIVE
    )

    private val readIntent: Pattern = Pattern.compile(
        "\\b(read (me |out |aloud |back )?(this|that|it|the|my|page|book|text|article)|read aloud|read to me|what does (it|this|that) say)\\b",
        Pattern.CASE_INSENSITIVE
    )
    /** The pilot wants the text read out in full, not a one-line description. */
    fun wantsRead(text: String): Boolean = readIntent.matcher(text).find()

    fun wantsPhone(text: String): Boolean = phoneIntent.matcher(text).find()
    fun wantsScreen(text: String): Boolean = screenIntent.matcher(text).find()

    /** Newest phone-camera still as a small JPEG, or null when that eye is off / has no frame yet. */
    fun latestPhoneJpeg(): ByteArray? = PilotEyes.phoneFrame.value?.let { fromJpeg(it) }

    /** Newest screen-share still as a small JPEG, or null when that eye is off / has no frame yet. */
    /** [detailed] = the pilot asked to READ it: full pixels. Otherwise a small glance. */
    fun latestScreenJpeg(detailed: Boolean = false): ByteArray? = PilotEyes.screenFrame.value?.let {
        if (detailed) fromJpeg(it, SCREEN_MAX_SIDE, SCREEN_JPEG_QUALITY) else fromJpeg(it, SCREEN_GLANCE_SIDE, SCREEN_GLANCE_QUALITY)
    }

    private fun fromJpeg(raw: ByteArray, maxSide: Int = MAX_SIDE, quality: Int = JPEG_QUALITY): ByteArray? {
        val bmp = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return null
        return try { toSmallJpeg(bmp, maxSide, quality) } finally { bmp.recycle() }
    }

    /** Call on the main thread. Returns a small JPEG of the live drone camera, or null if none. */
    fun latestJpeg(): ByteArray? {
        return liveFrame()?.let { toSmallJpeg(it) }
    }

    private fun toSmallJpeg(src: Bitmap, maxSide: Int = MAX_SIDE, quality: Int = JPEG_QUALITY): ByteArray {
        val longSide = maxOf(src.width, src.height)
        val scaled = if (longSide > maxSide) {
            val f = maxSide.toFloat() / longSide
            Bitmap.createScaledBitmap(src, (src.width * f).toInt().coerceAtLeast(1), (src.height * f).toInt().coerceAtLeast(1), true)
        } else src
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (scaled !== src) scaled.recycle()
        return out.toByteArray()
    }
}
