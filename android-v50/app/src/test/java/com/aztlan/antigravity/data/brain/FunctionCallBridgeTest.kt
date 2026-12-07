package com.aztlan.antigravity.data.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The dispatcher-output parser: the FunctionGemma block format and
 * the plain JSON form, resolved onto the flight tool shelf.
 * Output with no recognizable call is a plain answer, not an error.
 */
class FunctionCallBridgeTest {

    @Test fun gemmaBlockParsesACommandCall() {
        val calls = FunctionCallBridge.parse("<start_function_call>call:takeoff{}<end_function_call>")
        assertEquals(1, calls.size)
        assertEquals("takeoff", calls[0].toolId)
        assertEquals("takeoff", calls[0].rawName)
        assertTrue(calls[0].args.isEmpty())
    }

    @Test fun gemmaBlockParsesAQuotedStringArgument() {
        val calls = FunctionCallBridge.parse(
            "<start_function_call>call:set_speed{value:<|\"|>fast<|\"|>}<end_function_call>"
        )
        assertEquals(1, calls.size)
        assertEquals("set_speed", calls[0].toolId)
        assertEquals("fast", calls[0].arg("value"))
    }

    @Test fun gemmaBlockParsesNumericArguments() {
        val calls = FunctionCallBridge.parse(
            "<start_function_call>call:move_sticks{lr:30,fb:-10,ud:0,yaw:0,ms:900}<end_function_call>"
        )
        assertEquals(1, calls.size)
        assertEquals("30", calls[0].arg("lr"))
        assertEquals("-10", calls[0].arg("fb"))
        assertEquals("900", calls[0].arg("ms"))
    }

    @Test fun jsonFormParses() {
        val calls = FunctionCallBridge.parse("{\"name\":\"land\",\"arguments\":{}}")
        assertEquals(1, calls.size)
        assertEquals("land", calls[0].toolId)
    }

    @Test fun aliasesResolveAndUnknownNamesStayNull() {
        assertEquals(
            "takeoff",
            FunctionCallBridge.parse("<start_function_call>call:take_off{}<end_function_call>")[0].toolId
        )
        val unknown = FunctionCallBridge.parse("<start_function_call>call:dance{}<end_function_call>")
        assertEquals(1, unknown.size)
        assertNull(unknown[0].toolId)
        assertEquals("dance", unknown[0].rawName)
    }

    @Test fun proseOnlyIsAPlainAnswerNotAnError() {
        assertTrue(FunctionCallBridge.parse("I am hovering near the oak tree.").isEmpty())
        assertTrue(FunctionCallBridge.parse("").isEmpty())
        assertTrue(FunctionCallBridge.parse(null).isEmpty())
    }

    @Test fun multipleBlocksParseInOrder() {
        val calls = FunctionCallBridge.parse(
            "<start_function_call>call:arm{}<end_function_call> then " +
                "<start_function_call>call:takeoff{}<end_function_call>"
        )
        assertEquals(listOf("arm", "takeoff"), calls.map { it.toolId })
    }

    @Test fun unterminatedBlockStillParses() {
        val calls = FunctionCallBridge.parse("<start_function_call>call:hover{}")
        assertEquals(1, calls.size)
        assertEquals("hover", calls[0].toolId)
    }

    @Test fun normalizeNameIsTheComparisonForm() {
        assertEquals("take_off", FunctionCallBridge.normalizeName("Take-Off"))
        assertEquals("set_speed", FunctionCallBridge.normalizeName(" set.speed "))
        assertEquals("", FunctionCallBridge.normalizeName(null))
        assertEquals("", FunctionCallBridge.normalizeName("---"))
    }

    @Test fun functionResponseCarriesTheSanitizedResult() {
        val call = FunctionCallBridge.parse("<start_function_call>call:takeoff{}<end_function_call>")[0]
        val response = FunctionCallBridge.buildFunctionResponse(call, "sent {ok}\nnow")
        assertTrue(response.startsWith("<start_function_response>response:takeoff{"))
        assertTrue(response.contains("sent (ok) now"))
        assertTrue(response.endsWith("<end_function_response>"))
    }

    @Test fun sanitizeFlattensAndCaps() {
        val flat = FunctionCallBridge.sanitizeResultText("a\nb\rc")
        assertEquals("a b c", flat)
        val long = FunctionCallBridge.sanitizeResultText("x".repeat(500))
        assertTrue(long.length <= 301)
        assertTrue(long.endsWith("…"))
        assertEquals("", FunctionCallBridge.sanitizeResultText(null))
    }
}
