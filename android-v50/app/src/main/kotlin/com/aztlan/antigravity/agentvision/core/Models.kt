package com.aztlan.antigravity.agentvision.core

enum class VisionSource { CAMERA, SCREEN }

/** Provider-independent frame. The provider never needs to know where it came from. */
class VisionFrame(
    val source: VisionSource,
    val timestamp: Long,
    val width: Int,
    val height: Int,
    val jpeg: ByteArray,
)

sealed interface AgentEvent {
    data class UserMessage(val text: String) : AgentEvent
    data class Frame(val frame: VisionFrame) : AgentEvent
    data class Context(val text: String) : AgentEvent
}

enum class ActionType { TAP, CLICK_TEXT, TYPE_TEXT, BACK, HOME, READ_SCREEN }

data class AgentAction(
    val type: ActionType,
    val text: String? = null,
    val x: Int? = null,
    val y: Int? = null,
) {
    fun describe(): String = when (type) {
        ActionType.TAP -> "tap at ($x, $y)"
        ActionType.CLICK_TEXT -> "click \"$text\""
        ActionType.TYPE_TEXT -> "type \"$text\""
        ActionType.BACK -> "press Back"
        ActionType.HOME -> "press Home"
        ActionType.READ_SCREEN -> "read the text on your screen"
    }
}

sealed interface AgentResponse {
    data class Text(val text: String) : AgentResponse
    data class ActionRequest(val action: AgentAction) : AgentResponse
    data class Error(val message: String) : AgentResponse
}
