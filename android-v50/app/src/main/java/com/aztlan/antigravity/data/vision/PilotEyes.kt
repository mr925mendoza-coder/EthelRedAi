package com.aztlan.antigravity.data.vision

import com.aztlan.antigravity.agentvision.core.CaptureBus
import com.aztlan.antigravity.agentvision.core.VisionSource
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Fleet 0.1.14 wiring (owner order, 2026-11-30): the AgentVision eyes — the PHONE camera
 * and the SCREEN share — feed the SAME look path the drone cameras already use.
 *
 * The AgentVision capture modules publish every frame to [CaptureBus]; this bridge keeps
 * the newest phone-camera frame and the newest screen frame so [VisionFrameSource] can
 * answer "what do you see" from whichever eye the pilot means:
 *  - the drone's camera (Wi-Fi UAV lane or DJI Tello lane),
 *  - the phone's own camera ("phone" / "my camera" / "around me / here"),
 *  - the phone's screen ("screen" / "read this" / "on my screen").
 *
 * Started once from the dashboard; collection runs for the life of the process.
 * Frames are transient stills, decoded on demand and downscaled by VisionFrameSource.
 */
object PilotEyes {

    @Volatile private var started = false

    // Newest JPEG per eye, kept as bytes (decoded only when a look is asked for, not per frame).
    val phoneFrame = MutableStateFlow<ByteArray?>(null)
    val screenFrame = MutableStateFlow<ByteArray?>(null)

    /** True while the matching AgentVision capture is live (its own toggles drive this). */
    val phoneActive get() = CaptureBus.cameraActive.value
    val screenActive get() = CaptureBus.screenActive.value

    fun start(scope: kotlinx.coroutines.CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            CaptureBus.frames.collect { frame ->
                when (frame.source) {
                    VisionSource.CAMERA -> phoneFrame.value = frame.jpeg
                    VisionSource.SCREEN -> screenFrame.value = frame.jpeg
                }
            }
        }
        // An eye that is switched off must read as OFF, not keep serving its last stale frame.
        scope.launch { CaptureBus.cameraActive.collect { if (!it) phoneFrame.value = null } }
        scope.launch { CaptureBus.screenActive.collect { if (!it) screenFrame.value = null } }
    }
}
