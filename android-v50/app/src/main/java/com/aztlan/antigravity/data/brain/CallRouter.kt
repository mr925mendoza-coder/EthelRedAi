package com.aztlan.antigravity.data.brain

import com.aztlan.antigravity.data.shadow.ShadowToolShelf
import org.json.JSONObject

/**
 * The call router (EthelRedAi v41): after the dispatcher's raw
 * output crosses back from the :brain doll and is parsed in the
 * main process, every call is routed to exactly one disposer —
 *   FLIGHT  → FlightToolGate → FlightToolExec → the one apply
 *             door (v40's discipline, untouched);
 *   SHADOW  → forwarded to the :shadow doll, where ShadowToolGate
 *             disposes it (thinking/building tools only);
 *   UNKNOWN → refused in words, never guessed.
 * A name that resolves on BOTH shelves is a flight name first in
 * the parser (Call.toolId) — but the Shadow's shelf carries only
 * shadow_-prefixed ids plus clearly non-flight aliases, so the
 * shelves cannot collide in practice; the router checks the
 * Shadow shelf first because a shadow_ name can never be a flight
 * name, and a flight name can never be a shadow tool (the Shadow
 * gate forwards those back — defense in depth at both ends).
 *
 * Pure Kotlin: JVM-unit-testable.
 */
object CallRouter {

    enum class Route { FLIGHT, SHADOW, UNKNOWN }

    fun route(call: FunctionCallBridge.Call?): Route {
        if (call == null) return Route.UNKNOWN
        if (ShadowToolShelf.resolve(call.rawName) != null) return Route.SHADOW
        if (call.toolId != null) return Route.FLIGHT
        return Route.UNKNOWN
    }

    /** A parsed call's arguments as a JSON object string — the Shadow channel's arg surface. */
    fun argsJson(call: FunctionCallBridge.Call?): String {
        if (call == null) return "{}"
        val json = JSONObject()
        for ((key, value) in call.args) {
            // Numbers ride as numbers when they parse cleanly, so
            // the Shadow's numeric args (height_mm) arrive typed.
            val number = value.toDoubleOrNull()
            if (number != null && number.isFinite()) json.put(key, number)
            else json.put(key, value)
        }
        return json.toString()
    }
}
