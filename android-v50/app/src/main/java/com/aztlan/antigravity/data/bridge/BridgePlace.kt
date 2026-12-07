package com.aztlan.antigravity.data.bridge

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * This phone's PLACE in the two-phone bridge chain (Mar's third
 * controller layer, 2026-12-04):
 *
 *   PHONE_A — this phone is the one connected to the drone. It is the
 *             APPLIER end: its FlightBridgeServer takes what the other
 *             phone sends and applies it through BridgeApply, the one
 *             door, into the lanes' agent doors.
 *   PHONE_B — this phone is connected to the phone that is connected
 *             to the drone. It is the COMMANDER end: its BridgeClient
 *             drives Phone A's manual controller from here.
 *   UNSET   — no place chosen yet. The AI MANUAL layer asks for a
 *             place before anything flies from it.
 *
 * A place is a POSITION IN A CHAIN, not a device identity: the same
 * phone can be A today and B tomorrow, and the position vocabulary is
 * what full fleet mode will extend (longer chains, more positions)
 * later — nothing here welds a place to a phone, a drone, or a lane.
 *
 * The place is LOCAL state only. It never crosses the wire (the
 * protocol has no place field and needs none): each phone knows its
 * own place, and that is what tells its Ethel which end of the chain
 * she is orchestrating from.
 *
 * Persistence mirrors FleetMode: a remembered choice in its own
 * SharedPreferences file, a StateFlow for the UI, load() idempotent.
 */
enum class PhonePlace { UNSET, PHONE_A, PHONE_B }

object BridgePlace {

    private const val PREFS = "ethelredai_bridge_place"
    private const val KEY = "place"

    private val _place = MutableStateFlow(PhonePlace.UNSET)
    val place: StateFlow<PhonePlace> = _place.asStateFlow()

    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        val saved = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        _place.value = parse(saved)
    }

    fun set(context: Context, p: PhonePlace) {
        loaded = true
        _place.value = p
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, p.name).apply()
    }

    /** Pure: a saved preference string back to a place. Anything unknown is UNSET. */
    fun parse(saved: String?): PhonePlace =
        PhonePlace.values().firstOrNull { it.name == saved } ?: PhonePlace.UNSET

    /** Pure: the commander end is B — it drives the other phone's manual controller. */
    fun isCommander(place: PhonePlace): Boolean = place == PhonePlace.PHONE_B

    /** Pure: the applier end is A — it is on the drone and applies what arrives. */
    fun isApplier(place: PhonePlace): Boolean = place == PhonePlace.PHONE_A

    /**
     * Pure: this phone may drive sticks/commands over the bridge only
     * from the commander seat AND only while actually linked out. From
     * A or UNSET the AI MANUAL layer sends nothing.
     */
    fun canCommand(place: PhonePlace, linkedOut: Boolean): Boolean =
        isCommander(place) && linkedOut

    /**
     * Pure: this phone applies bridge traffic only from the applier
     * seat AND only while a commander is actually linked to its ear.
     */
    fun canApply(place: PhonePlace, commanderLinked: Boolean): Boolean =
        isApplier(place) && commanderLinked

    /**
     * Pure: the one line that says where this phone sits, so Ethel —
     * and the pilot reading her panel — knows the full chain she is
     * orchestrating: this phone → the other phone → the drone.
     */
    fun chainLine(place: PhonePlace): String = when (place) {
        PhonePlace.PHONE_A ->
            "THIS PHONE = PHONE A · on the drone. Chain: command phone → THIS PHONE → drone. I apply what she sends."
        PhonePlace.PHONE_B ->
            "THIS PHONE = PHONE B · the commander. Chain: THIS PHONE → flight phone → drone. I drive her manual controller from here."
        PhonePlace.UNSET ->
            "NO PLACE SET · pick PHONE A (this phone is on the drone) or PHONE B (this phone commands the phone on the drone). Nothing flies from this layer until a place is set."
    }

    /** One line for the AI prompt, so the agent knows which end of the chain she is on. */
    fun promptLine(): String = when (_place.value) {
        PhonePlace.PHONE_A ->
            "BRIDGE PLACE: PHONE A. This phone is on the drone; the command phone drives this phone's manual controller over the bridge. "
        PhonePlace.PHONE_B ->
            "BRIDGE PLACE: PHONE B. This phone commands the flight phone over the bridge: this phone, then the flight phone, then the drone. "
        PhonePlace.UNSET ->
            "BRIDGE PLACE: not set. The AI MANUAL layer cannot fly until the pilot picks PHONE A or PHONE B. "
    }
}
