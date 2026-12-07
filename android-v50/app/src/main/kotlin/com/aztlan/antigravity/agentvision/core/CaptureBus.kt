package com.aztlan.antigravity.agentvision.core

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Capture modules publish here; they never touch the session or any provider directly. */
object CaptureBus {
    val frames = MutableSharedFlow<VisionFrame>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val cameraActive = MutableStateFlow(false)
    val screenActive = MutableStateFlow(false)
    val interactionConnected = MutableStateFlow(false)
    val bubbleActive = MutableStateFlow(false)
}
