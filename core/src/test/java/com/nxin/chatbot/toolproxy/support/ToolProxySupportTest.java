package com.nxin.chatbot.toolproxy.support;

import com.alibaba.fastjson2.JSONArray;
import com.nxin.chatbot.toolauth.domain.ToolAuthSession;
import com.nxin.chatbot.toolproxy.domain.ToolRegistration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;

class ToolProxySupportTest {

    private final ToolProxySupport support = new ToolProxySupport(
            Clock.fixed(Instant.parse("2026-07-16T10:30:00Z"), ZoneId.of("Asia/Shanghai")));

    @Test
    void putByLocation_shouldRouteBuckets() {
        ToolProxySupport.Buckets buckets = new ToolProxySupport.Buckets();
        support.putByLocation(buckets, "header", "X-Trace", "t1");
        support.putByLocation(buckets, "query", "page", "1");
        support.putByLocation(buckets, "path", "id", "99");
        support.putByLocation(buckets, "formData", "token", "abc");
        support.putByLocation(buckets, "body", "nameLike", "饲料");

        Assertions.assertEquals("t1", buckets.headers.get("X-Trace"));
        Assertions.assertEquals("1", buckets.query.get("page"));
        Assertions.assertEquals("99", buckets.path.get("id"));
        Assertions.assertEquals("abc", buckets.formData.get("token"));
        Assertions.assertEquals("饲料", buckets.body.getString("nameLike"));
    }

    @Test
    void applyPathAndQuery_shouldRewriteUrl() {
        String url = support.applyPath("https://api.example/items/{id}/detail", Map.of("id", "12"));
        url = support.appendQuery(url, Map.of("page", "2"));
        Assertions.assertEquals("https://api.example/items/12/detail?page=2", url);
    }

    @Test
    void stripAndInject_shouldDiscardForgedIdentityAndUseSessionUser() {
        ToolProxySupport.Buckets raw = new ToolProxySupport.Buckets();
        raw.body.put("userId", "forged-user");
        raw.body.put("enterpriseId", "forged-enterprise");
        raw.body.put("boId", "999");
        raw.body.put("keyword", "饲料");

        ToolAuthSession session = new ToolAuthSession();
        session.setUserId("1001");
        session.setEnterpriseId("2001");
        ToolRegistration registration = ToolRegistration.builder().build();

        ToolProxySupport.Buckets safe =
                support.injectFromSession(registration, support.stripIdentity(raw, registration), session);

        Assertions.assertEquals("饲料", safe.body.getString("keyword"));
        Assertions.assertEquals("1001", safe.body.get("userId"));
        Assertions.assertEquals("2001", safe.body.get("enterpriseId"));
        Assertions.assertNull(safe.body.getString("boId"));
    }

    @Test
    void resolveRelativeDefault_shouldReturnLastMonthBoundariesInShanghai() {
        Assertions.assertEquals("2026-06-01", support.resolveRelativeDefault("last_month_start", "yyyy-MM-dd"));
        Assertions.assertEquals("2026-06-30 23:59:59",
                support.resolveRelativeDefault("last_month_end", "yyyy-MM-dd HH:mm:ss"));
    }

    @Test
    void applyDefaults_shouldSkipBlankDefaultButKeepNonBlank() {
        JSONArray definitions = JSONArray.parseArray("""
                [
                  {"name":"deviceId","location":"body","default":""},
                  {"name":"pageSize","location":"body","default":"20"}
                ]
                """);
        ToolProxySupport.Buckets buckets = new ToolProxySupport.Buckets();
        support.applyDefaults(buckets, definitions);

        Assertions.assertFalse(buckets.body.containsKey("deviceId"));
        Assertions.assertEquals("20", buckets.body.getString("pageSize"));
    }

    @Test
    void applyDefinitions_requiredFromToken_shouldEnterRequiredContext() {
        JSONArray definitions = JSONArray.parseArray("""
                [
                  {"name":"rs_user_id","fromToken":true,"tokenField":"userId","required":true},
                  {"name":"rs_enterprise_id","fromToken":true,"tokenField":"enterpriseId","required":false,
                   "default":"0"}
                ]
                """);
        ToolRegistration registration = ToolRegistration.builder().build();
        support.applyDefinitions(registration, definitions);

        Assertions.assertTrue(registration.getRequiredContext().contains("userId"));
        Assertions.assertFalse(registration.getRequiredContext().contains("enterpriseId"));
        Assertions.assertEquals(2, registration.getIdentityInject().size());
    }

    @Test
    void applyDefinitions_fromTokenMissingRequired_shouldDefaultRequiredTrue() {
        JSONArray definitions = JSONArray.parseArray("""
                [
                  {"name":"rs_user_id","fromToken":true,"tokenField":"userId"}
                ]
                """);
        ToolRegistration registration = ToolRegistration.builder().build();
        support.applyDefinitions(registration, definitions);

        Assertions.assertTrue(registration.getRequiredContext().contains("userId"));
        Assertions.assertTrue(registration.getIdentityInject().get(0).required());
    }

    @Test
    void optionalFromToken_shouldPreferSessionThenClientThenDefault() {
        JSONArray definitions = JSONArray.parseArray("""
                [
                  {"name":"rs_enterprise_id","location":"body","fromToken":true,"tokenField":"enterpriseId",
                   "required":false,"default":"0"},
                  {"name":"rs_farm_id","location":"body","fromToken":true,"tokenField":"factoryId",
                   "required":false,"default":"farm-default"}
                ]
                """);
        ToolRegistration registration = ToolRegistration.builder().build();
        support.applyDefinitions(registration, definitions);

        // 1) Token 有值：写入配置 name（厂级非必填不改成 pigFarmId）
        ToolAuthSession sessionWithCtx = new ToolAuthSession();
        sessionWithCtx.setEnterpriseId("ent-from-token");
        sessionWithCtx.setFactoryId("100");
        sessionWithCtx.setFactoryKey("pigFarmId");
        ToolProxySupport.Buckets raw1 = new ToolProxySupport.Buckets();
        raw1.body.put("rs_enterprise_id", "client-ent");
        raw1.body.put("rs_farm_id", "client-farm");
        ToolProxySupport.Buckets safe1 = support.injectFromSession(
                registration, support.stripIdentity(raw1, registration), sessionWithCtx);
        support.applyDefaults(safe1, definitions);
        Assertions.assertEquals("ent-from-token", safe1.body.getString("rs_enterprise_id"));
        Assertions.assertEquals("100", safe1.body.getString("rs_farm_id"));
        Assertions.assertNull(safe1.body.getString("pigFarmId"));

        // 2) Token 无值：保留客户端非空；空串走默认值
        ToolAuthSession emptySession = new ToolAuthSession();
        ToolProxySupport.Buckets raw2 = new ToolProxySupport.Buckets();
        raw2.body.put("rs_enterprise_id", "client-ent");
        raw2.body.put("rs_farm_id", "");
        ToolProxySupport.Buckets safe2 = support.injectFromSession(
                registration, support.stripIdentity(raw2, registration), emptySession);
        support.applyDefaults(safe2, definitions);
        Assertions.assertEquals("client-ent", safe2.body.getString("rs_enterprise_id"));
        Assertions.assertEquals("farm-default", safe2.body.getString("rs_farm_id"));
    }

    @Test
    void requiredFromToken_factoryId_shouldUseFactoryKey() {
        JSONArray definitions = JSONArray.parseArray("""
                [
                  {"name":"farmId","location":"body","fromToken":true,"tokenField":"factoryId","required":true}
                ]
                """);
        ToolRegistration registration = ToolRegistration.builder().build();
        support.applyDefinitions(registration, definitions);

        ToolAuthSession session = new ToolAuthSession();
        session.setFactoryId("88");
        session.setFactoryKey("pigFarmId");
        ToolProxySupport.Buckets safe = support.injectFromSession(
                registration, new ToolProxySupport.Buckets(), session);

        Assertions.assertEquals("88", safe.body.getString("pigFarmId"));
        Assertions.assertNull(safe.body.getString("farmId"));
    }

    @Test
    void optionalFromToken_shouldPreserveIdentityNamedClientFallback() {
        JSONArray definitions = JSONArray.parseArray("""
                [
                  {"name":"enterpriseId","location":"body","fromToken":true,"tokenField":"enterpriseId",
                   "required":false,"default":"0"}
                ]
                """);
        ToolRegistration registration = ToolRegistration.builder().build();
        support.applyDefinitions(registration, definitions);

        ToolAuthSession emptySession = new ToolAuthSession();
        ToolProxySupport.Buckets raw = new ToolProxySupport.Buckets();
        raw.body.put("enterpriseId", "from-client");
        ToolProxySupport.Buckets safe = support.injectFromSession(
                registration, support.stripIdentity(raw, registration), emptySession);
        support.applyDefaults(safe, definitions);

        Assertions.assertEquals("from-client", safe.body.getString("enterpriseId"));
    }

    @Test
    void formatBucketsForAudit_shouldRedactSensitiveHeadersAndKeepBody() {
        ToolProxySupport.Buckets buckets = new ToolProxySupport.Buckets();
        buckets.body.put("spuName", "饲料");
        buckets.query.put("page", "1");
        buckets.headers.put("Authorization", "Bearer secret-token");
        buckets.headers.put("X-Trace", "ok");

        String preview = support.formatBucketsForAudit(buckets);

        Assertions.assertTrue(preview.contains("饲料"));
        Assertions.assertTrue(preview.contains("\"page\":\"1\"") || preview.contains("page"));
        Assertions.assertTrue(preview.contains("***"));
        Assertions.assertFalse(preview.contains("secret-token"));
        Assertions.assertTrue(preview.contains("ok"));
    }

    @Test
    void formatResponseForAudit_shouldTruncateLongText() {
        String longText = "x".repeat(3000);
        String preview = support.formatResponseForAudit(longText);
        Assertions.assertTrue(preview.length() < longText.length());
        Assertions.assertTrue(preview.contains("truncated"));
    }

    @Test
    void capture_shouldSkipAcceptEncodingAndGatewayTokenHeaders() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Encoding", "gzip, deflate, br");
        request.addHeader("X-Tool-Token", "Bearer secret");
        request.addHeader("X-Trace", "t1");
        request.addHeader("Authorization", "Bearer biz-token");

        ToolProxySupport.Buckets buckets = support.capture(request, "tool_1617", null);

        Assertions.assertTrue(buckets.headers.keySet().stream()
                .noneMatch(k -> "accept-encoding".equalsIgnoreCase(k)));
        Assertions.assertTrue(buckets.headers.keySet().stream()
                .noneMatch(k -> "x-tool-token".equalsIgnoreCase(k)));
        Assertions.assertEquals("t1", buckets.headers.get("X-Trace"));
        Assertions.assertEquals("Bearer biz-token", buckets.headers.get("Authorization"));
    }
}
