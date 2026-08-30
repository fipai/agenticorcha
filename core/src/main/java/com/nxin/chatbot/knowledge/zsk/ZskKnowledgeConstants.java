package com.nxin.chatbot.knowledge.zsk;

import java.util.Set;

/**
 * ZSK 知识库常量：类型、msgInput 字段、Apollo 配置键。
 */
public final class ZskKnowledgeConstants {

    /** {@link com.nxin.chatbot.digital.domain.KnowledgeBase#baseType} ZSK / WeKnora */
    public static final int BASE_TYPE_ZSK = 3;

    public static final String FIELD_KNOWLEDGE_BASE_IDS = "knowledge_base_ids";
    public static final String FIELD_KNOWLEDGE_IDS = "knowledge_ids";
    public static final String FIELD_MATCH_COUNT = "match_count";

    /** 仅用于召回控制，不应出现在对用户可见的业务环境说明中 */
    public static final Set<String> RETRIEVE_CONTROL_FIELDS = Set.of(
            FIELD_KNOWLEDGE_BASE_IDS,
            FIELD_KNOWLEDGE_IDS,
            FIELD_MATCH_COUNT
    );

    public static final String APOLLO_ZSK_DOMAIN = "zsk.domain";
    public static final String APOLLO_ZSK_API_KEY = "zsk.api.key";
    public static final String APOLLO_OPEN_RETRIEVE_API_KEY = "zsk.open.retrieve.api.key";
    public static final String APOLLO_OPEN_RETRIEVE_ENABLED = "zsk.open.retrieve.enabled";
    public static final String APOLLO_OPEN_RETRIEVE_DEFAULT_MATCH_COUNT = "zsk.open.retrieve.default-match-count";
    public static final String APOLLO_OPEN_RETRIEVE_INJECT_MAX_CHARS = "zsk.open.retrieve.inject-max-chars";
    public static final String APOLLO_OPEN_RETRIEVE_TIMEOUT_SECONDS = "zsk.open.retrieve.timeout-seconds";

    public static final String DEFAULT_ZSK_DOMAIN = "https://zsk.t.nxin.com";
    public static final int DEFAULT_MATCH_COUNT = 10;
    public static final int DEFAULT_INJECT_MAX_CHARS = 8000;
    /** 开放召回 HTTP 超时（秒）；测试环境建议 60 */
    public static final int DEFAULT_OPEN_RETRIEVE_TIMEOUT_SECONDS = 60;

    public static final String OPEN_RETRIEVE_PATH = "/api/v1/open/knowledge/retrieve";
    public static final String USER_KB_LIST_PATH = "/api/v1/knowledge-bases/user";

    private ZskKnowledgeConstants() {
    }
}
