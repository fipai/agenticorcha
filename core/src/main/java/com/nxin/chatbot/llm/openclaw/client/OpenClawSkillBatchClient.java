package com.nxin.chatbot.llm.openclaw.client;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.nxin.common.utils.HttpClientService;
import com.nxin.common.utils.HttpJsonResult;
import java.util.HashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * K8s 网关 {@code POST /skills/batch} 客户端。
 */
@Component
public class OpenClawSkillBatchClient {

    private static final Logger logger = LoggerFactory.getLogger(OpenClawSkillBatchClient.class);

    /** 审计日志中 batch content 字段最大保留长度，超出截断并标注原长度 */
    private static final int AUDIT_CONTENT_MAX_LEN = 128;

    /**
     * 提交 batch 请求；body 为 JSON 数组。
     *
     * @param batchUrl K8s 网关完整 URL
     * @param body     每条含 userId、path、name、operation、content（delete 无 content）
     * @param batchId  审计用批次 id
     * @return 网关 JSON 响应；HTTP 失败或空响应返回 null
     */
    public JSONObject postBatch(String batchUrl, JSONArray body, String batchId) {
        if (StringUtils.isBlank(batchUrl) || body == null || body.isEmpty()) {
            return null;
        }
        String batchTag = StringUtils.defaultIfBlank(batchId, "-");
        logger.info("[openclaw-skill-deploy] batch={} phase=request url={} size={} audit={}",
            batchTag, batchUrl, body.size(), toAuditBody(body));
        Map<String, String> headers = new HashMap<>(4);
        headers.put("Content-Type", "application/json");
        try {
            HttpJsonResult httpResult = HttpClientService.doPostJsonWithResult(batchUrl, headers, body.toJSONString());
            if (!httpResult.isSuccess()) {
                logger.warn(
                    "[openclaw-skill-deploy] batch={} phase=response_fail url={} httpStatus={} error={} body={}",
                    batchTag, batchUrl, httpResult.statusCode(), httpResult.errorMessage(),
                    abbreviate(httpResult.bodyOrEmpty(), 2048));
                return null;
            }
            String response = httpResult.body();
            if (StringUtils.isBlank(response)) {
                logger.warn("[openclaw-skill-deploy] batch={} phase=response_empty url={} httpStatus={}",
                    batchTag, batchUrl, httpResult.statusCode());
                return null;
            }
            JSONObject parsed = JSON.parseObject(response);
            int resultCount = countBatchResults(parsed);
            logger.info("[openclaw-skill-deploy] batch={} phase=response url={} httpStatus={} resultCount={}",
                batchTag, batchUrl, httpResult.statusCode(), resultCount);
            return parsed;
        } catch (RuntimeException e) {
            logger.error("[openclaw-skill-deploy] batch={} phase=parse_error url={} msg={}",
                batchTag, batchUrl, e.getMessage(), e);
            return null;
        }
    }

    /** 审计用 body：截断过长 content，避免日志撑爆 */
    private static String toAuditBody(JSONArray body) {
        JSONArray copy = new JSONArray(body.size());
        for (int i = 0; i < body.size(); i++) {
            Object item = body.get(i);
            if (!(item instanceof JSONObject obj)) {
                copy.add(item);
                continue;
            }
            JSONObject line = new JSONObject(obj);
            String content = line.getString("content");
            if (content != null && content.length() > AUDIT_CONTENT_MAX_LEN) {
                line.put("content", content.substring(0, AUDIT_CONTENT_MAX_LEN)
                    + "...<len=" + content.length() + ">");
            }
            copy.add(line);
        }
        return copy.toJSONString();
    }

    /** 解析 results/data 数组条数，用于响应摘要日志 */
    private static int countBatchResults(JSONObject parsed) {
        if (parsed == null) {
            return 0;
        }
        JSONArray results = parsed.getJSONArray("results");
        if (results == null) {
            results = parsed.getJSONArray("data");
        }
        return results != null ? results.size() : 0;
    }

    /** 截断响应体用于 info 日志 */
    private static String abbreviate(String text, int maxLen) {
        if (text == null || text.length() <= maxLen) {
            return text;
        }
        return text.substring(0, maxLen) + "...";
    }
}
