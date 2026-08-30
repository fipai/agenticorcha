package com.nxin.chatbot.digital.service;

public interface CacheManageService {
    /**
     * 删除数字人缓存
     * @param id 数字人id
     */
    void deleteHumanCache(Long id);

    /**
     * 删除数字人缓存通过功能 code：失效各绑定数字人的 human 缓存、skills-api 与 function-api 列表缓存
     *
     * @param functionCode 函数 code
     */
    void deleteHumanFunctionCache(String functionCode);

    /**
     * 删除数字人 skills-api / function-api 列表缓存
     *
     * @param humanId 数字人id
     */
    void deleteSkillsApiCache(Long humanId);

    /**
     * 删除数字人 function-api 绑定列表缓存（{@code function:api:{humanId}}）
     *
     * @param humanId 数字人id
     */
    void deleteFunctionApiCache(Long humanId);

    /**
     * 删除门户 AI 大脑「按技能分类编码全量技能列表」Redis 缓存（前缀
     * {@link com.nxin.chatbot.common.constants.RedisConstants#PORTAL_AI_BRAIN_SKILL_BRIEF_BY_FUNCTION_CATEGORY}），
     * 并删除按分类编码缓存的 function 精简列表（前缀
     * {@link com.nxin.chatbot.common.constants.RedisConstants#FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME}）、
     * 业务类型树（前缀 {@link com.nxin.chatbot.common.constants.RedisConstants#FUNCTION_BY_CATEGORY_CODE_BUSINESS_TYPE_TREE}）、
     * 用户自建「我的」段（前缀 {@link com.nxin.chatbot.common.constants.RedisConstants#PORTAL_MY_CREATED_OPTIONS_TREE}）。
     * 在技能分类、首页分类、function_detail、权限绑定、数字人绑技能等影响列表的写操作成功后调用。
     */
    void deletePortalAIBrainSkillBriefByFunctionCategoryCache();

    /**
     * function_detail / function_property 主档写库后统一失效：单技能 Redis、猪小慧 meta、按 externalId 反查绑定、
     * 关联数字人 skills-api、门户按分类列表前缀缓存。
     *
     * @param functionCode 技能 code，可 null
     * @param functionId   技能 id，可 null
     */
    void evictFunctionDetailWriteCaches(String functionCode, Long functionId);
}
