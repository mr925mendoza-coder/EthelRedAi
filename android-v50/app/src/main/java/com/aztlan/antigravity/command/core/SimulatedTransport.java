package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.RedEyeMessage;

/**
 * Testable transport seam for the ported command core. It deliberately models
 * loss, duplication, and delay without adding simulator UI or fake fleet nodes.
 */
public final class SimulatedTransport implements Transport {

    private int loseNextCount = 0;
    private boolean duplicateNext = false;
    private long lastSimulatedDelayMillis = 0;

    /** The next n deliveries vanish (unit never acknowledges). */
    public void loseNextMessages(int n) { this.loseNextCount = n; }

    /** The next delivery is delivered twice; the Pilot must reject the copy. */
    public void duplicateNextMessage() { this.duplicateNext = true; }

    /** Records a simulated delay for the next delivery (no real sleeping in tests). */
    public void delayNextMessage(long millis) { this.lastSimulatedDelayMillis = millis; }

    public long lastSimulatedDelayMillis() { return lastSimulatedDelayMillis; }

    /** Returns the Pilot's result, or null when the unit never acknowledges. */
    @Override
    public PilotAgent.Result deliver(PilotAgent pilot, RedEyeMessage msg, long nowMillis, EventLog log) {
        if (!pilot.isConnected()) {
            return null;
        }
        if (loseNextCount > 0) {
            loseNextCount--;
            if (log != null) log.add(nowMillis, "MESSAGE_LOST_SIMULATED", pilot.unitId(), msg.messageId);
            return null;
        }
        PilotAgent.Result result = pilot.receive(msg, nowMillis, log);
        if (duplicateNext) {
            duplicateNext = false;
            pilot.receive(msg, nowMillis, log);
        }
        lastSimulatedDelayMillis = 0;
        return result;
    }
}
