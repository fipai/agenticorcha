package com.nxin.chatbot.rasa.support;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.rasa.vo.WebhookVo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class WebhookMsgInputSupportTest {

    private static final String APP_CODE = "e5a97899c3ffe4ea";

    @Test
    void deduplicateSkillIds_shouldRemoveDuplicatesAndKeepOrder() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("{\"sourceKey\":\"ai_brain\",\"skillIds\":\"10,20,10,30,20\"}");

        WebhookMsgInputSupport.deduplicateSkillIds(webhookVo);

        Assertions.assertTrue(webhookVo.getMsgInput().contains("\"skillIds\":\"10,20,30\""));
    }

    @Test
    void deduplicateSkillIds_shouldSkipWhenNoDuplicate() {
        WebhookVo webhookVo = new WebhookVo();
        String original = "{\"sourceKey\":\"ai_brain\",\"skillIds\":\"10,20,30\"}";
        webhookVo.setMsgInput(original);

        WebhookMsgInputSupport.deduplicateSkillIds(webhookVo);

        Assertions.assertEquals(original, webhookVo.getMsgInput());
    }

    @Test
    void mergeExRequestParams_shouldWriteMallIdentityHeadersIntoRequestParams() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("{\"deepThinking\":0}");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-App-Code", APP_CODE);
        request.addHeader("X-App-Sign", "sign-value");
        request.addHeader("X-App-Timestamp", "1772091278636");
        request.addHeader("X-System-Host", "apinewx.t.nxin.com");
        request.addHeader("X-App-Ticket-" + APP_CODE, "ticket-value-123");

        WebhookMsgInputSupport.mergeExRequestParams(webhookVo, request);

        JSONObject msgInput = JSONObject.parseObject(webhookVo.getMsgInput());
        Assertions.assertEquals(0, msgInput.getInteger("deepThinking"));
        JSONObject requestParams = msgInput.getJSONObject("requestParams");
        Assertions.assertNotNull(requestParams);
        Assertions.assertTrue(requestParams.getJSONObject("query").isEmpty());
        Assertions.assertTrue(requestParams.getJSONObject("body").isEmpty());
        Assertions.assertTrue(requestParams.getJSONObject("form").isEmpty());
        JSONObject header = requestParams.getJSONObject("header");
        Assertions.assertEquals(APP_CODE, header.getString("X-App-Code"));
        Assertions.assertNull(header.getString("X-App-Sign"));
        Assertions.assertNull(header.getString("X-App-Timestamp"));
        Assertions.assertNull(header.getString("X-System-Host"));
        Assertions.assertEquals("ticket-value-123", header.getString("X-App-Ticket-" + APP_CODE));
    }

    @Test
    void mergeExRequestParams_shouldPreserveExistingRequestParamsSections() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("""
            {"requestParams":{"query":{"page":"1"},"body":{"id":"99"},"form":{},"header":{"custom":"keep"}}}
            """);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-App-Code", APP_CODE);
        request.addHeader("X-App-Ticket-" + APP_CODE, "ticket-abc");

        WebhookMsgInputSupport.mergeExRequestParams(webhookVo, request);

        JSONObject requestParams = JSONObject.parseObject(webhookVo.getMsgInput()).getJSONObject("requestParams");
        Assertions.assertEquals("1", requestParams.getJSONObject("query").getString("page"));
        Assertions.assertEquals("99", requestParams.getJSONObject("body").getString("id"));
        JSONObject header = requestParams.getJSONObject("header");
        Assertions.assertEquals("keep", header.getString("custom"));
        Assertions.assertEquals(APP_CODE, header.getString("X-App-Code"));
        Assertions.assertEquals("ticket-abc", header.getString("X-App-Ticket-" + APP_CODE));
    }

    @Test
    void mergeExRequestParams_shouldSkipWhenNoMallHeaders() {
        WebhookVo webhookVo = new WebhookVo();
        String original = "{\"deepThinking\":0}";
        webhookVo.setMsgInput(original);

        WebhookMsgInputSupport.mergeExRequestParams(webhookVo, new MockHttpServletRequest());

        Assertions.assertEquals(original, webhookVo.getMsgInput());
    }

    @Test
    void injectToolToken_shouldOverrideXToolTokenAndPreserveExistingHeaders() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("""
            {"requestParams":{"header":{"X-Tool-Token":"Bearer forged","Authorization":"Bearer down","custom":"keep"}}}
            """);

        WebhookMsgInputSupport.injectToolToken(webhookVo, "trusted-token");

        JSONObject requestParams = JSONObject.parseObject(webhookVo.getMsgInput()).getJSONObject("requestParams");
        Assertions.assertTrue(requestParams.getJSONObject("query").isEmpty());
        Assertions.assertTrue(requestParams.getJSONObject("body").isEmpty());
        Assertions.assertTrue(requestParams.getJSONObject("form").isEmpty());
        JSONObject header = requestParams.getJSONObject("header");
        Assertions.assertEquals("Bearer trusted-token", header.getString("X-Tool-Token"));
        Assertions.assertEquals("Bearer down", header.getString("Authorization"));
        Assertions.assertEquals("keep", header.getString("custom"));
    }

    @Test
    void shouldInjectSessionContext_whenAppendSessionContentTypeIsOne() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("{\"appendSessionContentType\":1}");

        Assertions.assertTrue(WebhookMsgInputSupport.shouldInjectSessionContext(webhookVo));
        Assertions.assertEquals(1, WebhookMsgInputSupport.resolveAppendSessionContentType(webhookVo));
    }

    @Test
    void shouldNotInjectSessionContext_whenFlagMissing() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("{\"functionCode\":\"demo\"}");

        Assertions.assertFalse(WebhookMsgInputSupport.shouldInjectSessionContext(webhookVo));
        Assertions.assertNull(WebhookMsgInputSupport.resolveAppendSessionContentType(webhookVo));
    }

    @Test
    void shouldInjectSessionContext_whenAppendSessionContentTypeIsStringOne() {
        WebhookVo webhookVo = new WebhookVo();
        webhookVo.setMsgInput("{\"appendSessionContentType\":\"1\"}");

        Assertions.assertTrue(WebhookMsgInputSupport.shouldInjectSessionContext(webhookVo));
        Assertions.assertEquals(1, WebhookMsgInputSupport.resolveAppendSessionContentType(webhookVo));
    }

    @Test
    void shouldNotInjectSessionContext_whenMsgInputEmpty() {
        WebhookVo webhookVo = new WebhookVo();

        Assertions.assertFalse(WebhookMsgInputSupport.shouldInjectSessionContext(webhookVo));
        Assertions.assertFalse(WebhookMsgInputSupport.shouldInjectSessionContext(null));
    }
}
