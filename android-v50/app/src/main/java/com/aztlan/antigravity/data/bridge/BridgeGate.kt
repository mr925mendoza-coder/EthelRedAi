package com.aztlan.antigravity.data.bridge

/**
 * The bridge chain's gates, at the steps the law puts them on
 * (EthelRedAi v42 wiring fix; the decisions themselves are
 * BridgePlace's, unchanged since v39):
 *
 *   THE EAR LISTENS ON EVERY PHONE ALWAYS — nothing here gates
 *   listening, the state stream back, or the voice ear.
 *
 *   THE GATE SITS AT THE APPLY STEP — a phone applies bridge
 *   sticks/commands/modes ONLY when it is set to PHONE A and a
 *   commander is actually linked to its ear. PHONE B never
 *   applies; UNSET never applies ("nothing flies from this layer
 *   until a place is set" — the layer's own rule since v39).
 *   In v39–v41 this decision existed (BridgePlace.canApply) but
 *   was wired NOWHERE: FlightBridgeServer applied every packet on
 *   every phone. v42 wires it into FlightBridgeServer.apply.
 *
 *   THE COMMAND SIDE IS GATED ON THE WIRE, not on one panel's
 *   buttons — a phone sends bridge sticks/commands/modes ONLY
 *   from the commander seat (PHONE B) while linked out. In
 *   v39–v41 BridgePlace.canCommand enabled the AI MANUAL panel's
 *   buttons and nothing else: BridgeClient streamed whatever was
 *   last set at 10 Hz from any place, and the brain path
 *   (GeminiBrain.execute / FlightToolExec) forwarded through it
 *   place-blind. v42 wires the decision into BridgeClient itself,
 *   so every caller inherits it.
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object BridgeGate {

    /** May this phone apply an arriving bridge packet right now? (FlightBridgeServer's apply step.) */
    fun mayApply(place: PhonePlace, commanderLinked: Boolean): Boolean =
        BridgePlace.canApply(place, commanderLinked)

    /** May this phone put commands on the bridge wire right now? (BridgeClient's senders.) */
    fun mayCommand(place: PhonePlace, linkedOut: Boolean): Boolean =
        BridgePlace.canCommand(place, linkedOut)

    /**
     * The stick axes that may go on the wire this tick: the set
     * axes from the commander seat, NEUTRAL from anywhere else.
     * The stream itself (the heartbeat) never stops while linked —
     * a stream carrying zeros is a pause, not a death — but a
     * phone that is not the commander never commands.
     */
    fun streamAxes(place: PhonePlace, linkedOut: Boolean, lr: Int, fb: Int, ud: Int, yaw: Int): IntArray =
        if (mayCommand(place, linkedOut)) intArrayOf(lr, fb, ud, yaw)
        else intArrayOf(0, 0, 0, 0)

    /** The stated refusal the server surfaces when it will not apply (never silent). */
    fun refusalNote(place: PhonePlace): String =
        "bridge traffic NOT applied — this phone is set to $place, not PHONE A. " +
            "The ear still listens and her state still streams back; only PHONE A applies."
}
