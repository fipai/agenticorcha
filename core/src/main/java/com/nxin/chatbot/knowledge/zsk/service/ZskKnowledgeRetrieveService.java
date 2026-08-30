package com.nxin.chatbot.knowledge.zsk.service;

import com.alibaba.fastjson2.JSONObject;
import com.ctrip.framework.apollo.ConfigService;
import com.nxin.chatbot.knowledge.zsk.ZskKnowledgeConstants;
import com.nxin.chatbot.knowledge.zsk.client.ZskKnowledgeApiClient;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveChunk;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveParams;
import com.nxin.chatbot.knowledge.zsk.model.ZskRetrieveResult;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeChunkDeduplicator;
import com.nxin.chatbot.knowledge.zsk.support.ZskKnowledgeContextFormatter;
import com.nxin.chatbot.knowledge.zsk.support.ZskMsgInputSupport;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * ZSK 知识召回编排：开放检索 → 去冗余 → 格式化为 LLM 上下文。
 */
@Slf4j
@Service
public class ZskKnowledgeRetrieveService {

    @Resource
    private ZskKnowledgeApiClient zskKnowledgeApiClient;

    /**
     * 根据用户问题与 msgInput 执行召回并返回可注入 instructions 的文本；无范围或失败时返回空字符串。
     */
    public String buildInjectContext(String userQuery, String msgInput) {
        ZskRetrieveResult result = retrieve(userQuery, msgInput);
        if (!result.isSuccess()) {
            log.warn("[zsk] retrieve failed: {}", result.getErrorMessage());
            return "";
        }
        if (!result.hasChunks()) {
            return "";
        }
        int maxChars = ConfigService.getAppConfig().getIntProperty(
                ZskKnowledgeConstants.APOLLO_OPEN_RETRIEVE_INJECT_MAX_CHARS,
                ZskKnowledgeConstants.DEFAULT_INJECT_MAX_CHARS);
        return ZskKnowledgeContextFormatter.format(result.getDeduplicatedChunks(), maxChars);
    }

    public ZskRetrieveResult retrieve(String userQuery, String msgInput) {
        if (!isOpenRetrieveEnabled()) {
            return ZskRetrieveResult.skipped();
        }
        JSONObject parsed = ZskMsgInputSupport.parseMsgInput(msgInput);
        int defaultMatchCount = ConfigService.getAppConfig().getIntProperty(
                ZskKnowledgeConstants.APOLLO_OPEN_RETRIEVE_DEFAULT_MATCH_COUNT,
                ZskKnowledgeConstants.DEFAULT_MATCH_COUNT);
        ZskRetrieveParams params = ZskMsgInputSupport.parseRetrieveParams(userQuery, parsed, defaultMatchCount);
        if (!params.hasRetrieveScope()) {
            return ZskRetrieveResult.skipped();
        }
        if (StringUtils.isBlank(params.getQuery())) {
            return ZskRetrieveResult.failure("用户问题为空，跳过知识库召回", 0);
        }

        long start = System.currentTimeMillis();
        List<ZskRetrieveChunk> raw = zskKnowledgeApiClient.openRetrieve(params);
        long latency = System.currentTimeMillis() - start;
        List<ZskRetrieveChunk> deduplicated = ZskKnowledgeChunkDeduplicator.deduplicate(raw);

        log.info("[zsk] retrieve done queryLen={}, kbIds={}, knowledgeIds={}, raw={}, dedup={}, latencyMs={}",
                params.getQuery().length(),
                params.getKnowledgeBaseIds().size(),
                params.getKnowledgeIds().size(),
                raw.size(),
                deduplicated.size(),
                latency);

        return ZskRetrieveResult.builder()
                .success(true)
                .rawChunks(raw)
                .deduplicatedChunks(deduplicated)
                .latencyMs(latency)
                .build();
    }

    private boolean isOpenRetrieveEnabled() {
        return ConfigService.getAppConfig().getBooleanProperty(
                ZskKnowledgeConstants.APOLLO_OPEN_RETRIEVE_ENABLED, true);
    }
}
