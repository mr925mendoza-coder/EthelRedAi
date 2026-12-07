package com.aztlan.antigravity.command.core;

import com.aztlan.antigravity.command.protocol.RedEyeMessage;

/**
 * Transport boundary (V1.1). The RED EYE protocol is transport-independent:
 * Command/Pilot logic depends only on this interface.
 *
 * Implementations: SimulatedTransport (this build). LocalNetworkTransport is
 * the Phase 2 step — same interface, real phones, no protocol changes.
 *
 * Returns the Pilot's own result, or null when the unit never acknowledges
 * (offline, lost message). Transmission is never treated as delivery.
 */
public interface Transport {
    PilotAgent.Result deliver(PilotAgent pilot, RedEyeMessage msg, long nowMillis, EventLog log);
}
