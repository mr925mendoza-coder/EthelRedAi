package com.aztlan.antigravity.data.bridge

import com.aztlan.antigravity.data.brain.FlightToolGate

/**
 * The execution half of the propose/gate split (EthelRedAi v40).
 *
 * The ELM dispatcher brain PROPOSES function calls onto the flight
 * tool shelf; FlightToolGate validates a proposal into a decision;
 * this object is the ONLY place a decision becomes motion — and it
 * adds NO new actuation path. A Run decision is translated onto
 * the exact fields the existing brain-action executor already
 * consumes and handed to it:
 *
 *   - commands and stick pulses → GeminiBrain.execute(Parsed) —
 *     the same executor the Gemini brain's own actions have always
 *     used: across the Bluetooth bridge (BridgeClient) when this
 *     phone is linked out to the drone phone, otherwise straight
 *     into BridgeApply, the ONE apply door, which applies through
 *     the drone lanes under every existing protection (the gate
 *     sits at the apply step, only a phone set to A applies, agent
 *     sticks expire in 800 ms, the pilot's fresh sticks refuse
 *     agent writes, the floors hold);
 *   - mode switches → BridgeClient.sendMode when linked out,
 *     BridgeApply.mode when not — the same two doors the bridge
 *     itself carries modes through.
 *
 * A Refuse decision never reaches this object as an action: it is
 * narration for the pilot, returned by the caller.
 *
 * The reply strings are the executor's own ("brain action sent
 * over Bluetooth: takeoff" / "brain pulse: …" / BridgeApply's
 * application, reported in the same words the bridge path uses),
 * so what the pilot hears is what the existing path reports — no
 * second voice inventing outcomes.
 */
object FlightToolExec {

    /**
     * Runs one validated decision through the existing apply path
     * and returns the executor's own reply line. A refusal (or a
     * decision with no executor fields) runs nothing and says so.
     */
    fun execute(decision: FlightToolGate.Decision): String {
        val fields = FlightToolGate.toParsedFields(decision)
            ?: return "Nothing was sent — that proposal was refused at the gate."
        val modeName = fields.modeName
        if (modeName != null) {
            val modeValue = fields.modeValue ?: return "Nothing was sent — the mode had no value."
            return if (BridgeClient.connected) {
                if (BridgeClient.sendMode(modeName, modeValue)) {
                    "Mode $modeName → $modeValue sent over the bridge."
                } else {
                    "Mode $modeName → $modeValue — the bridge lane is down; nothing was sent."
                }
            } else {
                BridgeApply.mode(modeName, modeValue)
                "Mode $modeName → $modeValue applied on this phone."
            }
        }
        val parsed = GeminiBrain.Parsed(
            say = "",
            cmd = fields.cmd,
            lr = fields.lr, fb = fields.fb, ud = fields.ud, yaw = fields.yaw,
            ms = fields.ms
        )
        return GeminiBrain.execute(parsed)
    }
}
