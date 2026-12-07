package com.aztlan.antigravity.agentvision.providers

import com.aztlan.antigravity.agentvision.core.ActionType
import com.aztlan.antigravity.agentvision.core.AgentAction
import com.aztlan.antigravity.agentvision.core.AgentProvider
import com.aztlan.antigravity.agentvision.core.AgentResponse
import com.aztlan.antigravity.agentvision.core.VisionFrame
import com.aztlan.antigravity.agentvision.core.VisionSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** Lets the capability layer be tested with no AI at all. Say "read screen" to test the policy path. */
class MockProvider : AgentProvider {
    override val name = "Mock"
    private val out = MutableSharedFlow<AgentResponse>(extraBufferCapacity = 16)
    @Volatile private var camera = 0
    @Volatile private var screen = 0

    override suspend fun connect() {}
    override suspend fun disconnect() {}

    override suspend fun sendFrame(frame: VisionFrame) {
        if (frame.source == VisionSource.CAMERA) camera++ else screen++
    }

    override suspend fun sendContext(text: String) {}

    override suspend fun sendText(text: String) {
        if (text.contains("read screen", ignoreCase = true)) {
            out.emit(AgentResponse.ActionRequest(AgentAction(ActionType.READ_SCREEN)))
        }
        out.emit(AgentResponse.Text("Mock heard \"$text\". camera frames=$camera screen frames=$screen"))
    }

    override fun responses(): Flow<AgentResponse> = out
}
