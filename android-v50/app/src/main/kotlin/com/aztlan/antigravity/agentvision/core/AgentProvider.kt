package com.aztlan.antigravity.agentvision.core

import kotlinx.coroutines.flow.Flow

/**
 * The only thing the core knows about an AI. Gemini, Claude, a local model: all just implement this.
 * Rule: nothing in core/camera/screen/interaction may import com.aztlan.antigravity.agentvision.providers.
 */
interface AgentProvider {
    val name: String
    suspend fun connect()
    suspend fun disconnect()
    suspend fun sendText(text: String)
    suspend fun sendFrame(frame: VisionFrame)
    suspend fun sendContext(text: String)
    fun responses(): Flow<AgentResponse>
}
