package com.aztlan.antigravity.agentvision.core

sealed interface PolicyDecision {
    data object Allow : PolicyDecision
    data class Deny(val reason: String) : PolicyDecision
}

/** The AI is never the authority: every requested action goes through a policy first. */
interface ActionPolicy {
    suspend fun evaluate(action: AgentAction): PolicyDecision
}

class UserConsentPolicy(
    private val isEnabled: () -> Boolean,
    private val approve: suspend (AgentAction) -> Boolean,
) : ActionPolicy {
    override suspend fun evaluate(action: AgentAction): PolicyDecision {
        if (!isEnabled()) return PolicyDecision.Deny("Interaction is switched off")
        return if (approve(action)) PolicyDecision.Allow else PolicyDecision.Deny("You declined")
    }
}
