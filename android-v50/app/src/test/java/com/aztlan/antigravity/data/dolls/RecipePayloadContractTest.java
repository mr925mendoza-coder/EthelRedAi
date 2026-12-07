package com.aztlan.antigravity.data.dolls;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

/**
 * JVM tests for v44's cross-process contracts at the payload
 * level (DollPayloads): the recipe JSON survives the
 * ShadowRequest round trip byte-for-byte in its field; the
 * ShadowReply's bookChanged flag (the gate-commit trigger)
 * survives its round trip; and the ElmRequest's v44 vision
 * payload (imageBase64 + visionDetailed + the eye in talkPrompt)
 * survives its round trip. These are the exact bytes the dolls
 * exchange — if the contract drifts, the van and the backup
 * triggers break silently, so the bench pins them.
 */
public class RecipePayloadContractTest {

    @Test
    public void recipeJsonRidesTheShadowRequest() throws Exception {
        String recipe = "{\"intent\":\"teach_lookup\",\"inputs\":\"kelpie\","
                + "\"outcome\":\"answered\",\"hash\":\"abc123\"}";
        DollPayloads.ShadowRequest request = new DollPayloads.ShadowRequest();
        request.kind = DollPayloads.MSG_RECIPE_RECORD;
        request.recipeJson = recipe;
        DollPayloads.ShadowRequest back =
                DollPayloads.ShadowRequest.fromJson(request.toJson());
        assertEquals(DollPayloads.MSG_RECIPE_RECORD, back.kind);
        assertEquals(recipe, back.recipeJson);
    }

    @Test
    public void bookChangedRidesTheShadowReply() throws Exception {
        DollPayloads.ShadowReply reply = new DollPayloads.ShadowReply();
        reply.ok = true;
        reply.bookChanged = true;
        reply.lines.add("learned");
        DollPayloads.ShadowReply back =
                DollPayloads.ShadowReply.fromJson(reply.toJson());
        assertTrue(back.ok);
        assertTrue("the gate-commit flag must survive", back.bookChanged);
        assertEquals("learned", back.lines.get(0));

        // And a pre-v44 shaped reply (no flag) reads as no change.
        DollPayloads.ShadowReply legacy = DollPayloads.ShadowReply.fromJson(
                new JSONObject("{\"ok\":true,\"lines\":[]}"));
        assertFalse(legacy.bookChanged);
    }

    @Test
    public void visionPayloadRidesTheElmRequest() throws Exception {
        DollPayloads.ElmRequest request = new DollPayloads.ElmRequest();
        request.phase = "egm_vision";
        request.command = "what do you see";
        request.talkPrompt = "the phone's screen";
        request.imageBase64 = "aGVsbG8=";
        request.visionDetailed = true;
        DollPayloads.ElmRequest back =
                DollPayloads.ElmRequest.fromJson(request.toJson());
        assertEquals("egm_vision", back.phase);
        assertEquals("what do you see", back.command);
        assertEquals("the phone's screen", back.talkPrompt);
        assertEquals("aGVsbG8=", back.imageBase64);
        assertTrue(back.visionDetailed);
    }

    @Test
    public void v44MessageCodesAreDistinct() {
        int[] codes = {
                DollPayloads.MSG_RECIPE_RECORD, DollPayloads.MSG_RECIPES,
                DollPayloads.MSG_BUILD_BUNDLE, DollPayloads.MSG_RESTORE_BOOK,
                DollPayloads.MSG_ESCORT_RECORD,
                DollPayloads.MSG_ELM_GENERATE, DollPayloads.MSG_ELM_RESULT,
                DollPayloads.MSG_TWIN_SNAPSHOT, DollPayloads.MSG_ENV_REPORT,
                DollPayloads.MSG_SHADOW_TOOL, DollPayloads.MSG_DEFINE,
                DollPayloads.MSG_SAVE_LIBRARY, DollPayloads.MSG_SHADOW_STATUS,
                DollPayloads.MSG_SELF_CHECK, DollPayloads.MSG_SHADOW_RESULT
        };
        for (int i = 0; i < codes.length; i++) {
            for (int j = i + 1; j < codes.length; j++) {
                assertTrue("message codes collide: " + codes[i], codes[i] != codes[j]);
            }
        }
    }
}
