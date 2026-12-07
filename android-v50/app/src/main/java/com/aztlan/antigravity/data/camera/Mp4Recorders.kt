package com.aztlan.antigravity.data.camera

import android.graphics.Bitmap
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.view.Surface
import java.nio.ByteBuffer

/**
 * v1.4.19 video recorders. Neither one touches flight code; they only watch video that is already arriving.
 *
 *  - [H264Mp4Recorder]  Tello: the drone's own H.264 frames are written into an MP4 as they arrive. No re-encoding,
 *                       so it costs almost no CPU and keeps the stream's quality.
 *  - [BitmapMp4Recorder] LH-X77PRO (WiFi UAV door): its video arrives as decoded JPEG pictures, so each picture is
 *                       encoded to H.264 (MediaCodec, surface input) and written into an MP4.
 *
 * Video only, no sound. UNTESTED ON HARDWARE.
 */
class H264Mp4Recorder(
    private val target: CameraMedia.VideoTarget,
    private val fallbackSps: ByteArray,
    private val fallbackPps: ByteArray,
    private val width: Int,
    private val height: Int
) {
    private var muxer: MediaMuxer? = null
    private var track = -1
    private var startUs = -1L
    private var lastUs = -1L
    private var closed = false

    @Volatile var frames: Int = 0
        private set
    @Volatile var failure: String? = null
        private set

    /** Called once per complete Annex-B frame (a whole access unit) from the Tello video loop. */
    @Synchronized
    fun onFrame(buf: ByteArray, len: Int) {
        if (closed || failure != null || len <= 0) return
        val key = hasNal(buf, len, 5)
        if (muxer == null) {
            // Start on a key frame so the file opens cleanly.
            if (!key) return
            try {
                val sps = findNal(buf, len, 7) ?: fallbackSps
                val pps = findNal(buf, len, 8) ?: fallbackPps
                val fmt = MediaFormat.createVideoFormat("video/avc", width, height)
                fmt.setByteBuffer("csd-0", ByteBuffer.wrap(sps))
                fmt.setByteBuffer("csd-1", ByteBuffer.wrap(pps))
                val m = target.newMuxer()
                track = m.addTrack(fmt)
                m.start()
                muxer = m
                startUs = System.nanoTime() / 1000L
            } catch (e: Exception) {
                failure = e.message ?: e.javaClass.simpleName
                return
            }
        }
        var pts = System.nanoTime() / 1000L - startUs
        if (pts <= lastUs) pts = lastUs + 1
        lastUs = pts
        try {
            val info = MediaCodec.BufferInfo()
            info.set(0, len, pts, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            muxer?.writeSampleData(track, ByteBuffer.wrap(buf, 0, len), info)
            frames++
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
        }
    }

    /** Closes the file. Returns true when a playable video was written (the file is kept), false when it was empty (deleted). */
    @Synchronized
    fun stop(): Boolean {
        if (closed) return frames > 0
        closed = true
        var ok = false
        try {
            muxer?.stop()
            ok = frames > 0
        } catch (_: Exception) {
            ok = false
        }
        try { muxer?.release() } catch (_: Exception) {}
        muxer = null
        target.finish(ok)
        return ok
    }

    companion object {
        /** True when the Annex-B data holds a NAL unit of this type (5 = key frame). */
        private fun hasNal(b: ByteArray, len: Int, type: Int): Boolean {
            var i = 0
            while (i + 3 < len) {
                if (b[i].toInt() == 0 && b[i + 1].toInt() == 0 && b[i + 2].toInt() == 1) {
                    if ((b[i + 3].toInt() and 0x1F) == type) return true
                    i += 3
                } else i++
            }
            return false
        }

        /** The first NAL unit of this type, with a 4-byte start code in front (what the MP4 header wants), or null. */
        private fun findNal(b: ByteArray, len: Int, type: Int): ByteArray? {
            var i = 0
            var start = -1
            while (i + 3 < len) {
                if (b[i].toInt() == 0 && b[i + 1].toInt() == 0 && b[i + 2].toInt() == 1) {
                    if (start >= 0) return wrap(b, start, endBeforeStartCode(b, start, i))
                    if ((b[i + 3].toInt() and 0x1F) == type) start = i + 3
                    i += 3
                } else i++
            }
            return if (start >= 0) wrap(b, start, len) else null
        }

        /** A 4-byte start code (00 00 00 01) shows up as a zero byte before the 3-byte one; do not keep it in the NAL. */
        private fun endBeforeStartCode(b: ByteArray, start: Int, nextCode: Int): Int =
            if (nextCode > start && b[nextCode - 1].toInt() == 0) nextCode - 1 else nextCode

        private fun wrap(b: ByteArray, from: Int, to: Int): ByteArray {
            val out = ByteArray(4 + (to - from))
            out[3] = 1
            System.arraycopy(b, from, out, 4, to - from)
            return out
        }
    }
}

class BitmapMp4Recorder(
    private val target: CameraMedia.VideoTarget,
    firstWidth: Int,
    firstHeight: Int
) {
    private val width = (firstWidth.coerceAtLeast(64)) and 1.inv()
    private val height = (firstHeight.coerceAtLeast(64)) and 1.inv()
    private var encoder: MediaCodec? = null
    private var surface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var track = -1
    private var muxerStarted = false
    private var basePtsUs = -1L
    private var closed = false
    private val dst = Rect(0, 0, width, height)

    @Volatile var frames: Int = 0
        private set
    @Volatile var failure: String? = null
        private set

    /** Returns null when ready, or the reason it could not start. */
    @Synchronized
    fun start(): String? {
        return try {
            val fmt = MediaFormat.createVideoFormat("video/avc", width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 3).coerceIn(1_000_000, 6_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, 20)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = MediaCodec.createEncoderByType("video/avc")
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = enc.createInputSurface()
            enc.start()
            encoder = enc
            muxer = target.newMuxer()
            null
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
            releaseAll()
            failure
        }
    }

    /** One decoded picture from the drone. Safe to call from any one thread at a time. */
    @Synchronized
    fun addFrame(bmp: Bitmap) {
        if (closed || failure != null) return
        val s = surface ?: return
        try {
            val canvas = s.lockHardwareCanvas()
            try {
                canvas.drawBitmap(bmp, null, dst, null)
            } finally {
                s.unlockCanvasAndPost(canvas)
            }
            drain(false)
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
        }
    }

    /** Finishes the file. Returns true when a playable video was written (kept), false when it was empty (deleted). */
    @Synchronized
    fun stop(): Boolean {
        if (closed) return frames > 0
        closed = true
        try {
            encoder?.signalEndOfInputStream()
            drain(true)
        } catch (_: Exception) {}
        var ok = false
        try {
            if (muxerStarted) { muxer?.stop(); ok = frames > 0 }
        } catch (_: Exception) {
            ok = false
        }
        releaseAll()
        target.finish(ok)
        return ok
    }

    private fun drain(end: Boolean) {
        val enc = encoder ?: return
        val m = muxer ?: return
        val info = MediaCodec.BufferInfo()
        var idle = 0
        while (true) {
            val idx = enc.dequeueOutputBuffer(info, if (end) 10_000L else 0L)
            if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!end) return
                idle++
                if (idle > 60) return
            } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (!muxerStarted) {
                    track = m.addTrack(enc.outputFormat)
                    m.start()
                    muxerStarted = true
                }
            } else if (idx >= 0) {
                val out = enc.getOutputBuffer(idx)
                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                if (!isConfig && info.size > 0 && muxerStarted && out != null) {
                    if (basePtsUs < 0) basePtsUs = info.presentationTimeUs
                    info.presentationTimeUs = (info.presentationTimeUs - basePtsUs).coerceAtLeast(0L)
                    out.position(info.offset)
                    out.limit(info.offset + info.size)
                    m.writeSampleData(track, out, info)
                    frames++
                }
                enc.releaseOutputBuffer(idx, false)
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
            }
        }
    }

    private fun releaseAll() {
        try { encoder?.stop() } catch (_: Exception) {}
        try { encoder?.release() } catch (_: Exception) {}
        encoder = null
        try { surface?.release() } catch (_: Exception) {}
        surface = null
        try { muxer?.release() } catch (_: Exception) {}
        muxer = null
    }
}
