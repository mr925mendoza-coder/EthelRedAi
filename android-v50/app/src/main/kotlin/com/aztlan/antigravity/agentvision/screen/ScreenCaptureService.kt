package com.aztlan.antigravity.agentvision.screen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.aztlan.antigravity.agentvision.core.BitmapJpeg
import com.aztlan.antigravity.agentvision.core.CaptureBus
import com.aztlan.antigravity.agentvision.core.FrameThrottler
import com.aztlan.antigravity.agentvision.core.VisionFrame
import com.aztlan.antigravity.agentvision.core.VisionSource
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/** Consent-based MediaProjection capture. Android 14+ requires this service to be foreground
 * before obtaining the projection, and the projection callback to be registered before creating
 * its virtual display. Every frame is transient, throttled, and published to the shared capture bus.
 */
class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_STOP = "com.aztlan.antigravity.agentvision.STOP_SCREEN"
        private const val EXTRA_CODE = "code"
        private const val EXTRA_DATA = "data"
        private const val CHANNEL = "agentvision_capture"
        private const val NOTIF_ID = 4021
        private const val MAX_SIDE = 1600  // was 720: too small to read a page of text

        fun start(ctx: Context, resultCode: Int, data: Intent) {
            val intent = Intent(ctx, ScreenCaptureService::class.java)
                .putExtra(EXTRA_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
            ContextCompat.startForegroundService(ctx, intent)
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, ScreenCaptureService::class.java).setAction(ACTION_STOP))
        }
    }

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private val throttler = FrameThrottler(1000L)
    private val shuttingDown = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY

        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        if (code != android.app.Activity.RESULT_OK || data == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        return try {
            // Required order on Android 14+: enter mediaProjection foreground state before getMediaProjection.
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
            beginCapture(code, data)
            START_NOT_STICKY
        } catch (error: Exception) {
            CaptureBus.screenActive.value = false
            shutdown()
            stopSelf(startId)
            START_NOT_STICKY
        }
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Screen sharing", NotificationManager.IMPORTANCE_LOW),
        )
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("AgentVision: screen sharing is ON")
            .setContentText("Your agent can see your screen. Tap Stop to end it.")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
            .build()
    }

    private fun beginCapture(resultCode: Int, consentData: Intent) {
        val captureThread = HandlerThread("agentvision-screen").also { it.start(); thread = it }
        val captureHandler = Handler(captureThread.looper)
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val activeProjection = manager.getMediaProjection(resultCode, consentData)
        projection = activeProjection

        // Register before createVirtualDisplay, as required by current MediaProjection lifecycle rules.
        activeProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post { shutdown(stopProjection = false) }
            }
        }, captureHandler)

        val metrics = resources.displayMetrics
        require(metrics.widthPixels > 0 && metrics.heightPixels > 0) { "Display dimensions unavailable" }
        val scale = min(1f, MAX_SIDE.toFloat() / max(metrics.widthPixels, metrics.heightPixels))
        val width = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
        val height = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)
        val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).also { reader = it }

        imageReader.setOnImageAvailableListener({ source ->
            val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
            var fullBitmap: Bitmap? = null
            var outputBitmap: Bitmap? = null
            try {
                if (throttler.shouldPass()) {
                    val plane = image.planes[0]
                    val rowPixels = plane.rowStride / plane.pixelStride
                    fullBitmap = Bitmap.createBitmap(rowPixels, height, Bitmap.Config.ARGB_8888)
                    fullBitmap.copyPixelsFromBuffer(plane.buffer)
                    outputBitmap = Bitmap.createBitmap(fullBitmap, 0, 0, width, height)
                    CaptureBus.frames.tryEmit(
                        VisionFrame(
                            VisionSource.SCREEN,
                            System.currentTimeMillis(),
                            width,
                            height,
                            BitmapJpeg.encode(outputBitmap, 85),
                        ),
                    )
                }
            } catch (_: RuntimeException) {
                // Frames may be invalidated while Android revokes projection; teardown follows onStop.
            } finally {
                if (outputBitmap !== fullBitmap) outputBitmap?.recycle()
                fullBitmap?.recycle()
                image.close()
            }
        }, captureHandler)

        display = checkNotNull(
            activeProjection.createVirtualDisplay(
                "AgentVision",
                width,
                height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader.surface,
                null,
                captureHandler,
            ),
        ) { "Android did not create the screen-capture display" }
        CaptureBus.screenActive.value = true
    }

    private fun shutdown(stopProjection: Boolean = true) {
        if (!shuttingDown.compareAndSet(false, true)) return
        CaptureBus.screenActive.value = false
        display?.release()
        display = null
        reader?.close()
        reader = null
        val activeProjection = projection
        projection = null
        if (stopProjection) runCatching { activeProjection?.stop() }
        thread?.quitSafely()
        thread = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }
}
