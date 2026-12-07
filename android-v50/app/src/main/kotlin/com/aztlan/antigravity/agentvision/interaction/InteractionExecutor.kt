package com.aztlan.antigravity.agentvision.interaction

import com.aztlan.antigravity.agentvision.core.ActionType
import com.aztlan.antigravity.agentvision.core.AgentAction

/** Executes an action that the policy layer has ALREADY approved. Never call this directly from a provider. */
object InteractionExecutor {
    fun execute(a: AgentAction): String {
        val s = AgentAccessibilityService.instance
            ?: return "Accessibility service is not enabled (Settings > Accessibility > AgentVision)."
        val ok = when (a.type) {
            ActionType.READ_SCREEN -> return s.readScreen()
            ActionType.TAP -> if (a.x != null && a.y != null) s.tap(a.x, a.y) else return "TAP needs x and y"
            ActionType.CLICK_TEXT -> if (!a.text.isNullOrBlank()) s.clickText(a.text) else return "CLICK_TEXT needs text"
            ActionType.TYPE_TEXT -> if (a.text != null) s.typeText(a.text) else return "TYPE_TEXT needs text"
            ActionType.BACK -> s.back()
            ActionType.HOME -> s.home()
        }
        return if (ok) "Done: ${a.describe()}" else "Failed: ${a.describe()}"
    }
}
