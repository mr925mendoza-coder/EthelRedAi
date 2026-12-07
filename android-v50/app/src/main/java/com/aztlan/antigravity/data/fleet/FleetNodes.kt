package com.aztlan.antigravity.data.fleet

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Link state of one fleet slot. NO_RADIO = no phone radio is assigned to this slot (nothing is faked for it). */
enum class NodeLink { NO_RADIO, DISCONNECTED, LIVE, LOST }

/** Who flies the node: the master AI, or the pilot by hand. */
enum class NodeControl { AI, MANUAL }

data class FleetNode(val slot: Int, val link: NodeLink, val control: NodeControl)

sealed class HandoffResult {
    /** [released] = the node that was flown by hand before and has been made safe. */
    data class Granted(val slot: Int, val released: Int?) : HandoffResult()
    data class Refused(val reason: String) : HandoffResult()
}

/**
 * Four fleet slots, one manual-override target at a time (the bottom tabs).
 *
 * Rules (from the Fleet brief):
 *  - Manual control moves to a node only if that node's link is LIVE.
 *  - The node that was flown by hand is made safe (sticks zeroed, NOT landed) before the new one is granted.
 *  - A node whose link drops while flown by hand falls back to AI/safe. When the link comes back it stays with the AI:
 *    manual control is never resumed by itself; the pilot has to select the node again.
 *  - Slots without a radio stay NO_RADIO. This class never invents a link.
 *
 * [radios] is how many slots really have a radio behind them (today: 1, the phone's own Wi-Fi).
 * [makeSafe] is called with the slot number whenever a node must stop being flown by hand.
 */
class FleetNodes(radios: Int = 1, private val makeSafe: (Int) -> Unit) {
    companion object { const val SLOTS = 4 }

    private val _nodes = MutableStateFlow(
        List(SLOTS) { FleetNode(it, if (it < radios) NodeLink.DISCONNECTED else NodeLink.NO_RADIO, NodeControl.AI) }
    )
    val nodes: StateFlow<List<FleetNode>> = _nodes.asStateFlow()

    val manualSlot: Int? get() = _nodes.value.firstOrNull { it.control == NodeControl.MANUAL }?.slot

    private fun replace(slot: Int, f: (FleetNode) -> FleetNode) {
        _nodes.value = _nodes.value.map { if (it.slot == slot) f(it) else it }
    }

    @Synchronized
    fun setLink(slot: Int, link: NodeLink) {
        if (slot !in 0 until SLOTS) return
        val cur = _nodes.value[slot]
        if (cur.link == NodeLink.NO_RADIO || cur.link == link) return
        if (link != NodeLink.LIVE && cur.control == NodeControl.MANUAL) makeSafe(slot)
        replace(slot) { it.copy(link = link, control = if (link != NodeLink.LIVE) NodeControl.AI else it.control) }
    }

    @Synchronized
    fun requestManual(slot: Int): HandoffResult {
        if (slot !in 0 until SLOTS) return HandoffResult.Refused("No such node.")
        val target = _nodes.value[slot]
        if (target.link != NodeLink.LIVE) {
            val why = when (target.link) {
                NodeLink.NO_RADIO -> "has no radio assigned"
                NodeLink.LOST -> "lost its link"
                else -> "is not connected"
            }
            return HandoffResult.Refused("Node ${slot + 1} $why. Manual control stays where it was.")
        }
        if (target.control == NodeControl.MANUAL) return HandoffResult.Granted(slot, null)
        val previous = manualSlot
        if (previous != null) {
            makeSafe(previous)
            replace(previous) { it.copy(control = NodeControl.AI) }
        }
        replace(slot) { it.copy(control = NodeControl.MANUAL) }
        return HandoffResult.Granted(slot, previous)
    }

    @Synchronized
    fun releaseManual(slot: Int) {
        if (slot !in 0 until SLOTS) return
        if (_nodes.value[slot].control != NodeControl.MANUAL) return
        makeSafe(slot)
        replace(slot) { it.copy(control = NodeControl.AI) }
    }
}
