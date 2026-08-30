package com.nxin.chatbot.common.constants;

/**
 * Redis 缓存过期时间集中配置（调用方按 {@link java.util.concurrent.TimeUnit} 传入秒或分钟等），便于与业务 key 解耦、统一调参。
 */
public final class RedisExpireConstants {

    private RedisExpireConstants() {
    }

    /**
     * 按 {@code function_category.category_code} 缓存的 function 精简列表（id/code/name）TTL，12 小时。
     * 对应 key 前缀 {@link RedisConstants#FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME}。
     */
    public static final long FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME_CACHE_TTL_SECONDS = 12L * 60 * 60;

    /**
     * 架构权限：用户数据集列表缓存 TTL（秒），仅依赖 Redis 过期。
     */
    public static final long ARCHITECTURE_USER_DATASET_LIST_CACHE_TTL_SECONDS = 600L;

    /**
     * 架构权限：用户「数字人挂载树」privilege 列表缓存 TTL（分钟）。
     */
    public static final long ARCHITECTURE_USER_HUMAN_PRIVILEGES_CACHE_TTL_MINUTES = 5L;

    /**
     * 门户 AI 大脑：按分类技能简报、全量推荐技能列表等共用 TTL（秒）；配置变更以时效兜底。
     */
    public static final long PORTAL_AI_BRAIN_SKILL_BRIEF_CACHE_TTL_SECONDS = 300L;

    /**
     * 标准版技能描述轻量行（{@code function:standard_skill_desc:{functionId}}）TTL（秒）；{@code process_desc} 写路径主动失效。
     */
    public static final long FUNCTION_STANDARD_SKILL_DESC_CACHE_TTL_SECONDS = 300L;

    /**
     * ApiSet 单条数据集转技能 metabase 形态后的 Redis 片段缓存 TTL（分钟）；与 function skill meta 等短期缓存量级一致。
     * 对应 key 前缀 {@link RedisConstants#APISET_DATASET_META_SKILL_METABASE_ITEM}。
     */
    public static final long APISET_DATASET_META_SKILL_METABASE_ITEM_CACHE_TTL_MINUTES = 10L;

    /**
     * 按公众号 account_id 缓存数字人基本信息列表 TTL（分钟）。
     */
    public static final long DIGITAL_HUMAN_BRIEF_BY_ACCOUNT_ID_CACHE_TTL_MINUTES = 24 * 60L;

    /**
     * 门户：用户是否已有任意有效技能订阅（options-tree 首订种子短路正缓存）TTL（秒）。
     */
    public static final long PORTAL_SKILL_SUBSCRIBE_HAS_ANY_CACHE_TTL_SECONDS = 30L * 60;

    /**
     * 门户：首订种子已完成标记 TTL（秒）；权限列表为空或已尝试种子后避免重复拉权限中心。
     */
    public static final long PORTAL_SKILL_SUBSCRIBE_SEED_DONE_CACHE_TTL_SECONDS = 30L * 60;

    /**
     * 门户：用户有效订阅 skill_id 全量集合缓存 TTL（秒）；订阅写路径主动失效。
     */
    public static final long PORTAL_SKILL_SUBSCRIBE_ACTIVE_IDS_CACHE_TTL_SECONDS = 300L;

    /**
     * 门户：企业功能树候选 function_id 集合缓存 TTL（秒）。
     */
    public static final long PORTAL_ENTERPRISE_TREE_CANDIDATE_IDS_CACHE_TTL_SECONDS = 300L;

    /**
     * 门户：dataset options-tree mock 检查 PDPI {@code Authorization} 缓存 TTL（分钟）。
     */
    public static final long PORTAL_DATASET_PDPI_AUTHORIZATION_CACHE_TTL_MINUTES = 30L;

    /**
     * 数字人 function-api 绑定列表（{@code function:api:{humanId}}）TTL（秒）；绑定增删写路径主动失效。
     */
    public static final long DIGITAL_FUNCTION_API_CACHE_TTL_SECONDS = 3600L;
}
