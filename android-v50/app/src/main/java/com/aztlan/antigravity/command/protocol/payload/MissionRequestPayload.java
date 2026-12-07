package com.aztlan.antigravity.command.protocol.payload;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Typed mission payload (V1.1) — replaces free-form string maps at the API
 * layer. The wire envelope still carries a key/value payload in this build;
 * the typed model is what application code constructs and validates.
 *
 * executionMode is SIMULATION_ONLY in Version 1. Anything else is rejected
 * by the Pilot's capability gate and by the PolicyEngine before sending.
 */
public final class MissionRequestPayload {
    public final String missionId;
    public final String task;
    public final String executionMode;
    public final boolean requiresOperatorApproval;

    public MissionRequestPayload(String missionId, String task, String executionMode,
                                 boolean requiresOperatorApproval) {
        this.missionId = missionId;
        this.task = task;
        this.executionMode = executionMode;
        this.requiresOperatorApproval = requiresOperatorApproval;
    }

    public static MissionRequestPayload simulation(String missionId, String task) {
        return new MissionRequestPayload(missionId, task, "SIMULATION_ONLY", true);
    }

    public boolean isSimulationOnly() { return "SIMULATION_ONLY".equals(executionMode); }

    public Map<String, String> toMap() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("mission_id", missionId);
        m.put("task", task);
        m.put("execution_mode", executionMode);
        m.put("requires_operator_approval", String.valueOf(requiresOperatorApproval));
        return m;
    }
}
