package com.aztlan.antigravity.data.brain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The call router (v41): every dispatcher call lands with exactly
 * one disposer — flight calls with the flight gate, shadow calls
 * with the Shadow, unknown calls refused. The boundary must never
 * blur: a shadow name is never a flight name, and vice versa.
 */
class CallRouterTest {

    private fun parseOne(raw: String): FunctionCallBridge.Call =
        FunctionCallBridge.parse(raw).single()

    @Test
    fun flightCallsRouteToTheFlightGate() {
        val call = parseOne("<start_function_call>call:takeoff{}<end_function_call>")
        assertEquals(CallRouter.Route.FLIGHT, CallRouter.route(call))
        val alias = parseOne("<start_function_call>call:come_home{}<end_function_call>")
        assertEquals(CallRouter.Route.FLIGHT, CallRouter.route(alias))
    }

    @Test
    fun shadowCallsRouteToTheShadow() {
        val call = parseOne(
            "<start_function_call>call:shadow_define_word{word:<|\"|>sphere<|\"|>}<end_function_call>"
        )
        assertEquals(CallRouter.Route.SHADOW, CallRouter.route(call))
        val alias = parseOne("<start_function_call>call:save_to_library{}<end_function_call>")
        assertEquals(CallRouter.Route.SHADOW, CallRouter.route(alias))
    }

    @Test
    fun unknownCallsRouteToRefusal() {
        val call = parseOne("<start_function_call>call:launch_missiles{}<end_function_call>")
        assertEquals(CallRouter.Route.UNKNOWN, CallRouter.route(call))
        assertEquals(CallRouter.Route.UNKNOWN, CallRouter.route(null))
    }

    @Test
    fun shadowArgsRideAsTypedJson() {
        val call = parseOne(
            "<start_function_call>call:shadow_build_shape{name:<|\"|>sphere<|\"|>,height_mm:60}<end_function_call>"
        )
        val json = JSONObject(CallRouter.argsJson(call))
        assertEquals("sphere", json.getString("name"))
        assertEquals(60.0, json.getDouble("height_mm"), 0.0)
        assertTrue(CallRouter.argsJson(null) == "{}")
    }
}
