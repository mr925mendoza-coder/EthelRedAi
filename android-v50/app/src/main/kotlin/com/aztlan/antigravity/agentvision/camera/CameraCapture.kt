package com.aztlan.antigravity.agentvision.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.aztlan.antigravity.agentvision.core.BitmapJpeg
import com.aztlan.antigravity.agentvision.core.CaptureBus
import com.aztlan.antigravity.agentvision.core.FrameThrottler
import com.aztlan.antigravity.agentvision.core.VisionFrame
import com.aztlan.antigravity.agentvision.core.VisionSource
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** CameraX preview + throttled JPEG VisionFrames on the shared capture bus. */
class CameraCapture(private val context: Context, private val intervalMs: Long = 1000L) {
    private var executor: ExecutorService? = null
    private var provider: ProcessCameraProvider? = null
    private val throttler = FrameThrottler(intervalMs)

    fun start(
        owner: LifecycleOwner,
        previewView: PreviewView?,
        onError: (Throwable) -> Unit = {},
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val analysisExecutor = Executors.newSingleThreadExecutor().also { executor = it }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setTargetResolution(Size(640, 480))
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy ->
                    try {
                        if (throttler.shouldPass()) {
                            val raw = proxy.toBitmap()
                            val rotation = proxy.imageInfo.rotationDegrees
                            val bitmap = if (rotation == 0) raw else Bitmap.createBitmap(
                                raw,
                                0,
                                0,
                                raw.width,
                                raw.height,
                                Matrix().apply { postRotate(rotation.toFloat()) },
                                true,
                            )
                            CaptureBus.frames.tryEmit(
                                VisionFrame(
                                    VisionSource.CAMERA,
                                    System.currentTimeMillis(),
                                    bitmap.width,
                                    bitmap.height,
                                    BitmapJpeg.encode(bitmap),
                                ),
                            )
                            if (bitmap !== raw) bitmap.recycle()
                            raw.recycle()
                        }
                    } finally {
                        proxy.close()
                    }
                }

                val useCases = buildList<UseCase> {
                    previewView?.let { view ->
                        add(Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) })
                    }
                    add(analysis)
                }
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    owner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    *useCases.toTypedArray(),
                )
                CaptureBus.cameraActive.value = true
            } catch (error: Throwable) {
                CaptureBus.cameraActive.value = false
                onError(error)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        provider?.unbindAll()
        provider = null
        executor?.shutdown()
        executor = null
        CaptureBus.cameraActive.value = false
    }
}
