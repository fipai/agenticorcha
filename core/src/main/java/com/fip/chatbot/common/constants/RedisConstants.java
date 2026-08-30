package com.nxin.chatbot.common.constants;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * @Classname RedisConstants
 * @Description 缓存常量
 * @Date 2023/6/6 17:43
 * @Author sunlingjun
 */
public class RedisConstants {

    /**
     * 平台前缀
     */
    public static final String PLAT_PREFIX = "chatbot:";


    public static final String CODE_PREFIX = PLAT_PREFIX + "dh_code";

    public static final String HUMAN_CACHE = PLAT_PREFIX + "human:";

    public static final String HUMAN_CODE_CACHE = PLAT_PREFIX + "human_code:";

    public static final String HUMAN_CACHE_ACCOUNT_ID = PLAT_PREFIX + "human:account_id:";
    /**
     * 按公众号 account_id 缓存对外基本信息列表，后缀为 accountId。
     */
    public static final String HUMAN_CACHE_ACCOUNT_ID_BRIEF_LIST = PLAT_PREFIX + "human:account_id:brief_list:";
    public static final String HUMAN_CACHE_CODE = PLAT_PREFIX + "human:code:";
    
    /**
     * 数字人多语言缓存前缀
     * 格式：human:i18n:{humanId}:{languageCode}
     */
    public static final String HUMAN_I18N_CACHE = PLAT_PREFIX + "human:i18n:";

    public static final String BOT_CHANNEL = PLAT_PREFIX + "bot_channel:";

    public static final String BOT_CHANNEL_DEFAULT = PLAT_PREFIX + "bot_channel_default_list";

    /**
     * 数字人绑定通道列表缓存，后缀 humanId
     */
    public static final String DIGITAL_HUMAN_CHANNEL = PLAT_PREFIX + "digital_human_channel:v2:";

    public static String getDigitalHumanChannelKey(Long humanId) {
        return DIGITAL_HUMAN_CHANNEL + humanId;
    }
    /*======================================= 字典  start  =========================*/

    /**
     * 字典管理 cache key
     */
    public static final String SYS_DICT_KEY = PLAT_PREFIX + "sys_dict:";

    /**
     * 根据字典类型缓存字典列表
     */
    public static final String DICT_DATA_LIST_BY_TYPE_CACHE = "dict_data_list_by_type_cache:";


    /**
     * 根据字典类型id缓存字典类型详情
     */
    public static final String DICT_TYPE_INFO_BY_ID_CACHE = "dict_type_info_by_id_cache:";


    /**
     * 根据字典code缓存字典类型详情
     */
    public static final String DICT_DATA_INFO_BY_CODE_CACHE = "dict_data_info_by_code_cache:";

    /*======================================= 字典  end  =========================*/

    /**
     * token cache key
     */
    public static final String OPEN_PLAT_TOKEN = PLAT_PREFIX + "open_auth_token:";


    /**
     * category 分类(一级)缓存 key
     */
    public static final String LABEL_BY_FIRST_CATEGORY_ID = PLAT_PREFIX + "label:category:by:firstCategoryId:";


    /**
     * 所有指令集合
     * 更新使用次数的时候不会更新 需要注意
     */
    public static final String COMMAND_ALL_LIST = PLAT_PREFIX + "command:all_list：";

    /**
     * 根据groupId分类缓存指令
     */
    public static final String COMMAND_LIST_BY_GROUP_ID = PLAT_PREFIX + "command:list_by_group_id：";

    /**
     * 根据groupId分类 多分类 缓存
     */
    public static final String COMMAND_LIST_BY_GROUP_ID_WITH_GROUP = PLAT_PREFIX + "command:list_by_group_id_with_group：";

    /**
     * 数字人指令列表
     */
    public static final String COMMAND_LIST_BY_HUMAN_ID = PLAT_PREFIX + "command:list_by_human_id：";


    /**
     * 通过id查询的label详情
     */
    public static final String LABEL_INFO_BY_ID = PLAT_PREFIX + "label:info_by_id:";


    /**
     * 所有指令分类集合
     */
    public static final String COMMAND_GROUP_ALL_LIST = PLAT_PREFIX + "command_group:all_list：";

    /**
     * 指令按照分类多分类同时缓存前缀标识
     */
    public static final String COMMAND_GROUP_PREFIX = "_";

    /**
     * 指令使用次数累加
     */
    public static final String COMMAND_USE_TOTAL_NUM_INCREMENT = PLAT_PREFIX + "command:use_total_num_increment：";

    public static final String SKILLS_API = PLAT_PREFIX + "skills:api:";
    public static final String FUNCTION_API = PLAT_PREFIX + "function:api:";


    public static final String EXPORT_MINDSET_LIST = PLAT_PREFIX + "export_mindset_list:";

    public static final String SKILLS_API_META = PLAT_PREFIX + "skills:api_meta:";
    public static final String SKILLS_API_META_V2 = PLAT_PREFIX + "skills:api_meta_v2:";
    /**
     * 功能绑定的技能明细（猪小慧 2.0 function skill meta 基础块）。
     * 结构变更时须升版本后缀，完整 key 见 {@link #getFunctionSkillMetaCacheKey(Long)}。
     */
    public static final String FUNCTION_Skill_META = PLAT_PREFIX + "function:skill_meta:v5:";

    /**
     * 猪小慧 2.0 function skill meta 在 Redis 中的完整 key。
     */
    public static String getFunctionSkillMetaCacheKey(Long functionId) {
        return FUNCTION_Skill_META + functionId;
    }

    /** 标准版技能描述轻量行；{@code process_desc} 变更时主动失效 */
    public static final String FUNCTION_STANDARD_SKILL_DESC = PLAT_PREFIX + "function:standard_skill_desc:";

    public static String getFunctionStandardSkillDescCacheKey(Long functionId) {
        return FUNCTION_STANDARD_SKILL_DESC + functionId;
    }

    /**
     * 某功能下「活跃的数据集类外部绑定」列表缓存；完整 key = 本前缀 + functionId。
     * 语义与 {@code function_external_binding} 按 functionId + DATASET 类型 + 正常状态查询一致；TTL 与技能 meta 短缓存同级，以绑定写路径主动删除为主。
     * 值类型为 Fastjson2 {@link com.alibaba.fastjson2.JSONArray}（元素为绑定记录 JSON），由 {@code FunctionExternalBindingServiceImpl} 读写。
     */
    public static final String FUNCTION_DATASET_BINDING_LIST = PLAT_PREFIX + "function:dataset_binding_list:";

    /**
     * 按「外部主键 + 绑定类型」缓存单条有效绑定（如 UniSphere 反查）；完整 key 见 {@link #getFunctionExternalActiveBindingByExtCacheKey(byte, String)}。
     * 值由 {@link com.nxin.chatbot.digital.service.impl.function.FunctionExternalBindingServiceImpl} 写入 Fastjson2 JSON 字符串。
     */
    public static final String FUNCTION_EXTERNAL_ACTIVE_BINDING_BY_EXT = PLAT_PREFIX + "function:ext_bind_active:";

    /**
     * @param bindingType {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE} 等
     * @param externalId  表 {@code function_external_binding.external_id}，允许含特殊字符，key 内用 Base64URL 编码
     */
    public static String getFunctionExternalActiveBindingByExtCacheKey(byte bindingType, String externalId) {
        if (externalId == null || externalId.isEmpty()) {
            return FUNCTION_EXTERNAL_ACTIVE_BINDING_BY_EXT + bindingType + ":_";
        }
        return FUNCTION_EXTERNAL_ACTIVE_BINDING_BY_EXT + bindingType + ":"
            + Base64.getUrlEncoder().withoutPadding().encodeToString(externalId.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 架构权限：用户有权限的数据集列表（平铺）短缓存前缀。
     * 完整 key = 本前缀 + userId + ':' + groupId + ':' + {@code conversationIdKeySegment}；
     * 其中 {@code conversationIdKeySegment} 由调用方对会话 id 做与 Redis key 安全相关的归一化（如冒号转义）。
     * 新鲜度由业务侧 Redis TTL 控制，不在 key 中编码时间片。
     */
    public static final String ARCHITECTURE_USER_DATASET_LIST = PLAT_PREFIX + "architecture:user_dataset:list:";

    /**
     * @param conversationIdKeySegment 已归一化的会话 id 片段，勿含未转义的 {@code ':'}
     */
    public static String getArchitectureUserDatasetListCacheKey(Long userId, Long groupId,
        String conversationIdKeySegment) {
        return ARCHITECTURE_USER_DATASET_LIST + userId + ":" + groupId + ":" + conversationIdKeySegment;
    }

    /**
     * 架构权限：用户在某集团下「数字人挂载树」{@code privilege} 节点列表（与
     * {@link com.nxin.chatbot.digital.service.architecture.ArchitecturePrivilegesService#listUserArchitectureHumanPrivilegesWithCache}
     * 对应）。完整 key = 本前缀 + userId + ':' + groupId；TTL 由业务写入（默认 5 分钟）。
     */
    public static final String ARCHITECTURE_USER_HUMAN_PRIVILEGES =
        PLAT_PREFIX + "architecture:user_human_privileges:";

    public static String getArchitectureUserHumanPrivilegesCacheKey(Long userId, Long groupId) {
        return ARCHITECTURE_USER_HUMAN_PRIVILEGES + userId + ":" + groupId;
    }

    /**
     * ApiSet 单条数据集 metabase 形态缓存 key 前缀；完整 key = 本前缀 + datasetId（trim），不含 token。
     * 鉴权在门户/页面侧保证，远端片段按 id 复用；绑定变更时由业务主动 DEL 对应 key。
     */
    public static final String APISET_DATASET_META_SKILL_METABASE_ITEM = PLAT_PREFIX + "apiset:dataset_meta_skill_metabase:id:";

    /**
     * 门户 AI 大脑：按「技能分类编码」全量列表（无分页、无 name/keywords 时缓存；对应 {@code function_category.category_code}）。
     * 完整 key = 本前缀 + categoryCode（trim 后 ':' 转 '_'）；短 TTL 兜底。
     * 技能分类、function_detail、function_property 推荐位等影响列表的变更时由 {@code CacheManageService#deletePortalAIBrainSkillBriefByFunctionCategoryCache()} 按前缀批量删除，并删除 {@link #PORTAL_AI_BRAIN_SKILL_BRIEF_RECOMMENDED_ALL}。
     */
    public static final String PORTAL_AI_BRAIN_SKILL_BRIEF_BY_FUNCTION_CATEGORY =
        PLAT_PREFIX + "portal:ai_brain:skill_brief:";

    /**
     * 门户 AI 大脑：全量「推荐技能」列表（不按分类；与 {@link #PORTAL_AI_BRAIN_SKILL_BRIEF_BY_FUNCTION_CATEGORY} 分 key）。
     * 技能属性写操作后与分类列表缓存一并删除。
     */
    public static final String PORTAL_AI_BRAIN_SKILL_BRIEF_RECOMMENDED_ALL =
        PLAT_PREFIX + "portal:ai_brain:skill_brief:recommended_all:sys_perm";

    /**
     * 按技能分类编码缓存 function 精简列表（id/code/name）；完整 key 见
     * {@link #getFunctionByCategoryCodeIdCodeNameCacheKey(String, Boolean)}。
     * 与门户 AI 大脑简报列表分 key；失效随 {@code CacheManageService#deletePortalAIBrainSkillBriefByFunctionCategoryCache()}。
     */
    public static final String FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME =
        PLAT_PREFIX + "function:by_category:id_code_name:";

    /**
     * 按技能分类编码缓存「分组树 + function 分组字段」；树分组维度为 {@code homepage_function}（code/name），
     * 响应 JSON 仍沿用 {@code businessTypeCode}/{@code businessTypeName} 字段名。完整 key 见
     * {@link #getFunctionByCategoryCodeBusinessTypeTreeCacheKey(String, Boolean)}。
     * 失效与 {@link #FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME} 一并由
     * {@code CacheManageService#deletePortalAIBrainSkillBriefByFunctionCategoryCache()} 清理。
     */
    public static final String FUNCTION_BY_CATEGORY_CODE_BUSINESS_TYPE_TREE =
        PLAT_PREFIX + "function:by_category:homepage_group_tree:";

    /**
     * 门户：用户自建「我的」段（options-tree / home/category/list-all 共用）按 ownerType 分桶缓存。
     * 完整 key 见 {@link #getPortalMyCreatedForOptionsTreeCacheKey(Long, int, Boolean, Integer)}。
     */
    public static final String PORTAL_MY_CREATED_OPTIONS_TREE =
        PLAT_PREFIX + "portal:my_created:options_tree:";

    /**
     * 门户：用户在企业/集团下是否已有任意技能订阅（options-tree 首订种子短路缓存）。
     */
    public static final String PORTAL_SKILL_SUBSCRIBE_HAS_ANY =
        PLAT_PREFIX + "portal:skill_subscribe:has_any:";

    /**
     * 门户：options-tree 首订种子分布式锁（防并发重复写订阅）。
     */
    public static final String PORTAL_SKILL_SUBSCRIBE_SEED_LOCK =
        PLAT_PREFIX + "portal:skill_subscribe:seed_lock:";

    /**
     * 门户：options-tree 首订种子已完成标记（无权限技能或已尝试种子后短路，避免高频重复拉权限树）。
     */
    public static final String PORTAL_SKILL_SUBSCRIBE_SEED_DONE =
        PLAT_PREFIX + "portal:skill_subscribe:seed_done:";

    /**
     * 门户：用户有效订阅 skill_id 全量集合（企业∩订阅高频 intersect 用）。
     */
    public static final String PORTAL_SKILL_SUBSCRIBE_ACTIVE_IDS =
        PLAT_PREFIX + "portal:skill_subscribe:active_ids:";

    /**
     * 门户：企业功能树候选 function_id 集合（按集团/企业/场级分桶）。
     */
    public static final String PORTAL_ENTERPRISE_TREE_CANDIDATE_IDS =
        PLAT_PREFIX + "portal:enterprise_tree:candidate_ids:";

    /**
     * 门户：dataset options-tree mock 检查用 PDPI {@code Authorization}（Cookie 换票），按 user/企业/集团/menu 分桶。
     */
    public static final String PORTAL_DATASET_PDPI_AUTHORIZATION =
        PLAT_PREFIX + "portal:dataset:pdpi_authorization:";

    /**
     * @param categoryCode           已 trim 的非空分类编码
     * @param farmAudienceShowsAll   {@code true} 与门户 {@code isFarm=true} 一致（场级全量）；{@code false} 非场（剔除场级），用于分桶缓存
     */
    public static String getFunctionByCategoryCodeIdCodeNameCacheKey(String categoryCode,
        Boolean farmAudienceShowsAll) {
        String base = FUNCTION_BY_CATEGORY_CODE_ID_CODE_NAME + categoryCode.replace(':', '_');
        if (Boolean.TRUE.equals(farmAudienceShowsAll)) {
            return base + ":audience:farm";
        }
        return base + ":audience:nonfarm";
    }

    /**
     * @param categoryCode           已 trim 的非空分类编码
     * @param farmAudienceShowsAll   {@code true} 与门户 {@code isFarm=true} 一致（场级全量）；{@code false} 非场（剔除场级），用于分桶缓存
     */
    public static String getFunctionByCategoryCodeBusinessTypeTreeCacheKey(String categoryCode,
        Boolean farmAudienceShowsAll) {
        String base = FUNCTION_BY_CATEGORY_CODE_BUSINESS_TYPE_TREE + categoryCode.replace(':', '_');
        if (Boolean.TRUE.equals(farmAudienceShowsAll)) {
            return base + ":audience:farm";
        }
        return base + ":audience:nonfarm";
    }

    /**
     * 门户：用户自建技能 options-tree「我的」段缓存（按 userId + ownerType + 场/非场分桶）。
     *
     * @param ownerType {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_OWNER_TYPE_USER} 或
     *                  {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_OWNER_TYPE_SYSTEM}
     */
    public static String getPortalMyCreatedForOptionsTreeCacheKey(Long userId, int ownerType,
        Boolean farmAudienceShowsAll, Integer versionType) {
        String base = PORTAL_MY_CREATED_OPTIONS_TREE + userId + ":owner:" + ownerType + ":";
        if (Boolean.TRUE.equals(farmAudienceShowsAll)) {
            base = base + "farm";
        } else {
            base = base + "nonfarm";
        }
        if (versionType != null) {
            base = base + ":vt:" + versionType;
        }
        return base;
    }

    /**
     * 门户：用户是否已有任意有效技能订阅（企业功能树首订种子短路）。
     */
    public static String getPortalSkillSubscribeHasAnyCacheKey(Long userId, Long enterpriseId, Long groupId) {
        return PORTAL_SKILL_SUBSCRIBE_HAS_ANY + userId + ":e:" + nullToZero(enterpriseId) + ":g:" + nullToZero(groupId);
    }

    /**
     * 门户：options-tree 首订种子锁。
     */
    public static String getPortalSkillSubscribeSeedLockKey(Long userId, Long enterpriseId, Long groupId) {
        return PORTAL_SKILL_SUBSCRIBE_SEED_LOCK + userId + ":e:" + nullToZero(enterpriseId) + ":g:" + nullToZero(groupId);
    }

    /**
     * 门户：options-tree 首订种子已完成标记。
     */
    public static String getPortalSkillSubscribeSeedDoneCacheKey(Long userId, Long enterpriseId, Long groupId) {
        return PORTAL_SKILL_SUBSCRIBE_SEED_DONE + userId + ":e:" + nullToZero(enterpriseId) + ":g:" + nullToZero(groupId);
    }

    /**
     * 门户：用户有效订阅 skill_id 全量集合（含 matchMode 分桶）。
     */
    public static String getPortalSkillSubscribeActiveIdsCacheKey(Long userId, Long enterpriseId, Long groupId,
        String matchModeCode) {
        return PORTAL_SKILL_SUBSCRIBE_ACTIVE_IDS + userId + ":e:" + nullToZero(enterpriseId) + ":g:"
            + nullToZero(groupId) + ":m:" + matchModeCode;
    }

    /**
     * 门户：企业功能树候选 function_id（场/非场分桶）。
     */
    public static String getPortalEnterpriseTreeCandidateIdsCacheKey(Long groupId, Long enterpriseId,
        Boolean farmAudienceShowsAll) {
        String base = PORTAL_ENTERPRISE_TREE_CANDIDATE_IDS + "g:" + nullToZero(groupId) + ":e:"
            + nullToZero(enterpriseId) + ":";
        if (Boolean.TRUE.equals(farmAudienceShowsAll)) {
            return base + "farm";
        }
        return base + "nonfarm";
    }

    /**
     * 门户 dataset mock 检查：PDPI Authorization 缓存 key（不含 Cookie，按登录 userId 与租户维度隔离）。
     */
    public static String getPortalDatasetPdpiAuthorizationCacheKey(Long userId, Long enterpriseId, Long groupId,
        String menuId) {
        return PORTAL_DATASET_PDPI_AUTHORIZATION + userId + ":e:" + nullToZero(enterpriseId) + ":g:"
            + nullToZero(groupId) + ":m:" + menuId;
    }

    private static long nullToZero(Long value) {
        return value == null ? 0L : value;
    }

    public static final String ExPORT_MINDSET_META = PLAT_PREFIX + "export_mindset:meta:";

    public static final String WORKFLOW_DETAIL = PLAT_PREFIX + "workflow:detail:";

    public static final String QA_MODEL_20231020 = PLAT_PREFIX + "qa_model:20231020";
    public static final String QA_MODEL_20250516 = PLAT_PREFIX + "qa_model:20250516";
    public static final String QA_MODEL_20250516_KEY = PLAT_PREFIX + "qa_model:20250516_key";

    /**
     * 数字人知识库
     */
    public static final String KNOWLEDGE_API = PLAT_PREFIX + "knowledge:api:v2:";
    public static final String KNOWLEDGE_API_V3 = PLAT_PREFIX + "knowledge:api:v3:";
    /**
     * 返回给大模型的param
     */
    public static final String GPT_HANDLEPARAMS = PLAT_PREFIX + "gpt:handleParams:";


    /**
     * feedback_id:authorization
     */
    public static final String FEEDBACK_ID_AUTHORIZATION = PLAT_PREFIX + "feedback_id_:authorization:";

    /**
     * feedback_id:boId
     */
    public static final String FEEDBACK_ID_BO_ID = PLAT_PREFIX + "feedback_id_:bo_id:";

    /**
     * bo_id:digital human
     */
    public static final String BO_ID_DIGITAL_HUMAN = PLAT_PREFIX + "bo_Id:digital_human:";

    /**
     * 预警消息次数限制
     */
    public static final String ALARM_DAY_TIMES_LIMIT = PLAT_PREFIX + "alarm_day_times_limit:";

    /**
     * 最大排序
     */
    public static final String MAX_ORDER_BY_TYPE = PLAT_PREFIX + "max_order_by_type:";

    /**
     * 推送 暂存 队列
     */
    public static final String CALLBACK_DETAIL_TEMPORARY_QUEUE = PLAT_PREFIX + "callback_detail_temporary_queue:";


    /**
     * dify conversation_id feedback_id:authorization
     */
    public static final String DIFY_CONVERSATION_ID_KEY = PLAT_PREFIX + "dify:message_round:";


    /**
     * human code all list
     */
    public static final String HUMAN_ALL_CODE_LIST = PLAT_PREFIX + "human_all_code_list";


    /**
     * publicAccountId:humanCode
     */
    public static final String PUBLIC_ACCOUNT_HUMAN_CODE_HASH = PLAT_PREFIX + "public_account_human_code_hash:";

    /**
     * 分析通道 通道key
     */
    public static final String ANALYSIS_ROUND_PREFIX = PLAT_PREFIX + "analysis_round_key:";
    /**
     * kimi 通道key
     */
    public static final String KIMI_ROUND_PREFIX = PLAT_PREFIX + "kimi_round_key:";
    /**
     * kimi 通道key
     */
    public static final String KIMI_CONVERSATION_PREFIX = PLAT_PREFIX + "kimi_conversation_key:";
    /**
     * kimi 文件内容key
     */
    public static final String KIMI_FILE_CONTENT_PREFIX = PLAT_PREFIX + "kimi_file_content:";

    /**
     * report 报告feedback_id key
     */
    public static final String REPORT_FEEDBACK_ID_PREFIX = PLAT_PREFIX + "report_feedback_id:";

    /**
     * report 报告conversation_id key
     */
    public static final String REPORT_CONVERSATION_ID_PREFIX = PLAT_PREFIX + "report_conversation_id:";

    /**
     * 技能 key prefix
     */
    public static final String FUNCTION_PREFIX = PLAT_PREFIX + "function_code:";

    /**
     * 技能主键缓存 key prefix（与 {@link #FUNCTION_PREFIX} 对应，更新/删除时需一并失效）
     */
    public static final String FUNCTION_ID_PREFIX = PLAT_PREFIX + "function_id:";

    /**
     * report 报告conversation_id key
     */
    public static final String FUNCTION_ROUND_KEY_PREFIX = PLAT_PREFIX + "function_round:";


    /**
     * 分析通道： 轮次key
     * @param roundId roundId
     * @return string
     */
    public static String getAnalysisRoundKey(String roundId) {
        return ANALYSIS_ROUND_PREFIX + roundId;
    }
    /**
     * kimi通道： 轮次key
     * @param roundId roundId
     * @return string
     */
    public static String getKimiRoundKey(String roundId, String userId) {
        return KIMI_ROUND_PREFIX + roundId + "_" + userId;
    }

    public static String getKimiConversationKey(String conversation) {
        return KIMI_CONVERSATION_PREFIX + conversation;
    }

    /**
     * kimi通道： 文件内容key
     * @param fileId fileId
     * @return String
     */
    public static String getKimiFileContentKey(String fileId) {
        return KIMI_FILE_CONTENT_PREFIX + fileId;
    }
    /**
     * report通道： feedbackId key
     * @param conversationId conversationId
     * @return String
     */
    public static String getReportFeedbackIdByConversationIdKey(String conversationId) {
        return REPORT_FEEDBACK_ID_PREFIX + conversationId;
    }
    /**
     * report通道： conversation_id key
     * @param roundId 轮次id
     * @return String
     */
    public static String getReportConversationIdByRoundIdKey(String roundId) {
        return REPORT_CONVERSATION_ID_PREFIX + roundId;
    }

    /**
     * 获取技能缓存key
     * @param code 技能code
     * @return 技能key
     */
    public static String getFunctionByCodeKey(String code) {
        return FUNCTION_PREFIX + code;
    }

    /**
     * 按主键缓存技能详情的 key
     *
     * @param id 技能主键
     * @return Redis key
     */
    public static String getFunctionByIdKey(Long id) {
        return FUNCTION_ID_PREFIX + id;
    }

    /**
     * 技能 process_desc 生成 SSE 跨实例 Pub/Sub topic 前缀
     */
    public static final String PROCESS_DESC_SSE_TOPIC_PREFIX = PLAT_PREFIX + "process_desc_sse:";

    /**
     * 按技能 id 获取 process_desc SSE Redis topic
     */
    public static String getProcessDescSseTopicKey(Long functionId) {
        return PROCESS_DESC_SSE_TOPIC_PREFIX + functionId;
    }

    public static String getRoundFunctionKey(String roundId) {
        return FUNCTION_ROUND_KEY_PREFIX + roundId;
    }
    public static String getHumanCacheAccountIdKey(Long accountId) {
        return HUMAN_CACHE_ACCOUNT_ID + accountId;
    }

    public static String getHumanCacheAccountIdBriefListKey(Long accountId) {
        return HUMAN_CACHE_ACCOUNT_ID_BRIEF_LIST + accountId;
    }

    /**
     * report 报告conversation_id key
     */
    public static final String AFFILIATE_KEY = PLAT_PREFIX + "affiliate_key:";
    public static String getAffiliateKey(String code) {
        return AFFILIATE_KEY + code;
    }

    /**
     * 轮次+问题id
     */
    public static String getFeedbackIdKey(String feedbackId) {
        return PLAT_PREFIX + "human_code:" + feedbackId;
    }

    /**
     * 数字人头像集合
     * @return key
     */
    public static String getHumanFigureMapKey() {
        return ANALYSIS_ROUND_PREFIX + "figure_map";
    }

    /**
     * 猪小慧2.0 conversation_id key
     */
    public static final String ZXH2_CONVERSATION_ID_PREFIX = PLAT_PREFIX + "zxh2_conversation_id:";
    /**
     * 获取：猪小慧2.0 轮次-回话id key
     * @param roundId roundId
     * @return key
     */
    public static String getZxh2ConversationIdByRoundIdKey(String roundId) {
        return ZXH2_CONVERSATION_ID_PREFIX + roundId;
    }
    /**
     * zxh2 报告feedback_id key
     */
    public static final String ZXH2_FEEDBACK_ID_PREFIX = PLAT_PREFIX + "zxh2_feedback_id:";
    /**
     * zxh2通道： feedbackId key
     * @param conversationId conversationId
     * @return String
     */
    public static String getZxh2FeedbackIdByConversationIdKey(String conversationId) {
        return ZXH2_FEEDBACK_ID_PREFIX + conversationId;
    }

    /**
     * 获取会话问题数量key
     * @param conversationId 会话id
     * @return key
     */
    public static String getChatChannelConversationCountKey(String conversationId) {
        return PLAT_PREFIX + "chat_channel_conversation_count:" + conversationId;
    }

    public static String getChatChannelQuestionKey(String questionId) {
        return PLAT_PREFIX + "chat_channel_question:" + questionId;
    }

    /**
     * question_id 入库幂等短锁，防止并发重复 insert。
     */
    public static String getChatChannelQuestionSaveLockKey(String questionId) {
        return PLAT_PREFIX + "chat_channel_question_save_lock:" + questionId;
    }

    /**
     * 获取 会话参数key
     * @param feedbackId feedbackId
     * @return webhookVo key
     */
    public static String getWebhookVoByFeedbackIdKey(String feedbackId) {
        return PLAT_PREFIX + "webhook_feedback_id:" + feedbackId;
    }


    /**
     *feedbackId:question_webhook_vo
     */
    public static final  String FEEDBACKID_QUESTION_WEBHOOK_VO = PLAT_PREFIX + "question_webhook_vo:";


    /**
     * 用户card列表
     */
    public static final String USER_CARD_LIST = PLAT_PREFIX + "user_card_list:";


    /**
     *数字人默认card列表
     */
    public static final String HUMAN_DEFAULT_CARD_LIST = PLAT_PREFIX + "human_default_card_list:";

    public static String getCaptionListKey(String questionId) {
        return PLAT_PREFIX + "caption_list:" + questionId;
    }
    public static String getCaptionSearchListKey(String questionId) {
        return PLAT_PREFIX + "caption_search_list:" + questionId;
    }

    /**
     * 用户异步任务缓存数据池 key prefix
     */
    public static final String ASYNC_TASK_USER_PREFIX = PLAT_PREFIX + "async_task:";

    /**
     * 获取用户异步任务缓存key
     * @param boId 用户boId
     * @return key
     */
    public static String getAsyncTaskUserKey(String boId) {
        return ASYNC_TASK_USER_PREFIX + boId;
    }

    /**
     * 问答耗时进行中上下文（value=ReplyTimingContextSnapshot，TTL=timeout+buffer）
     */
    public static final String REPLY_TIMING_CTX = PLAT_PREFIX + "reply_timing:ctx:";

    /**
     * 问答耗时待完成 ZSet（member=questionId，score=controller_entry_ms）
     */
    public static final String REPLY_TIMING_PENDING = PLAT_PREFIX + "reply_timing:pending";

    /**
     * FINISH/超时落库互斥锁
     */
    public static final String REPLY_TIMING_FINISH_LOCK = PLAT_PREFIX + "reply_timing:finish_lock:";

    /**
     * 问答耗时已终态标记（FINISH/超时/中断后写入，防止重复 GRPC 回调再次落库）
     */
    public static final String REPLY_TIMING_TERMINAL = PLAT_PREFIX + "reply_timing:terminal:";

    public static String getReplyTimingContextKey(String questionId) {
        return REPLY_TIMING_CTX + questionId;
    }

    public static String getReplyTimingFinishLockKey(String questionId) {
        return REPLY_TIMING_FINISH_LOCK + questionId;
    }

    public static String getReplyTimingTerminalKey(String questionId) {
        return REPLY_TIMING_TERMINAL + questionId;
    }

    /**
     * 会话分组元数据（不含组内会话）缓存版本号 key；自增后由业务删除上一版 data key
     */
    public static String getConversationGroupMetaVerKey(Long userId, Integer systemId) {
        return PLAT_PREFIX + "conversation:group:meta:ver:" + userId + ":" + systemId;
    }

    /**
     * 未分组会话列表缓存版本号 key
     */
    public static String getConversationUngroupedVerKey(Long userId, Integer systemId) {
        return PLAT_PREFIX + "conversation:ungrouped:ver:" + userId + ":" + systemId;
    }

    /**
     * 指定分组内「全量」会话列表缓存版本号 key
     */
    public static String getConversationGroupSessionsVerKey(Long userId, Integer systemId, Long groupId) {
        return PLAT_PREFIX + "conversation:group:sessions:ver:" + userId + ":" + systemId + ":" + groupId;
    }

    public static String getConversationGroupMetaDataKey(Long userId, Integer systemId, long version) {
        return PLAT_PREFIX + "conversation:group:meta:data:" + userId + ":" + systemId + ":v" + version;
    }

    public static String getConversationGroupSessionsDataKey(Long userId, Integer systemId, Long groupId, long version) {
        return PLAT_PREFIX + "conversation:group:sessions:data:" + userId + ":" + systemId + ":" + groupId + ":v" + version;
    }

    /**
     * 未分组会话分页列表缓存（按版本 + 查询维度 hash）
     */
    public static String getUngroupedSessionPageCacheKey(Long userId, Integer systemId, long version, int queryHash) {
        return PLAT_PREFIX + "conversation:ungrouped:page:" + userId + ":" + systemId + ":v" + version + ":q" + queryHash;
    }

    /**
     * 某分组内会话分页列表缓存
     */
    public static String getGroupSessionPageCacheKey(Long userId, Integer systemId, Long groupId, long version, int queryHash) {
        return PLAT_PREFIX + "conversation:group:page:" + userId + ":" + systemId + ":" + groupId + ":v" + version + ":q" + queryHash;
    }

    /** 匹配某版本下全部分页缓存，用于版本失效时批量删除 */
    public static String getUngroupedSessionPageCachePattern(Long userId, Integer systemId, long version) {
        return PLAT_PREFIX + "conversation:ungrouped:page:" + userId + ":" + systemId + ":v" + version + ":*";
    }

    public static String getGroupSessionPageCachePattern(Long userId, Integer systemId, Long groupId, long version) {
        return PLAT_PREFIX + "conversation:group:page:" + userId + ":" + systemId + ":" + groupId + ":v" + version + ":*";
    }

    public static final String OPENCLAW_USER_BINDING_PREFIX = PLAT_PREFIX + "openclaw:user:binding:";
    public static final String OPENCLAW_PENDING_PREFIX = PLAT_PREFIX + "openclaw:user:pending:";
    public static final String OPENCLAW_READY_PREFIX = PLAT_PREFIX + "openclaw:user:ready:";

    public static String getOpenClawUserBindingKey(Integer systemId, Long userId) {
        return OPENCLAW_USER_BINDING_PREFIX + systemId + ":" + userId;
    }

    public static String getOpenClawPendingKey(Integer systemId, Long userId) {
        return OPENCLAW_PENDING_PREFIX + systemId + ":" + userId;
    }

    public static String getOpenClawPendingKey(String userDomainKey) {
        return OPENCLAW_PENDING_PREFIX + userDomainKey;
    }

    public static String getOpenClawUserHeartbeatKey(Long userId) {
        return "claw:heartbeat:" + userId;
    }

    public static String getOpenClawUserHeartbeatKey(String userDomainKey) {
        return "claw:heartbeat:" + userDomainKey;
    }

    public static String getOpenClawUserReadyKey(Integer systemId, Long userId) {
        return OPENCLAW_READY_PREFIX + systemId + ":" + userId;
    }

    public static String getOpenClawUserReadyKey(String userDomainKey) {
        return OPENCLAW_READY_PREFIX + userDomainKey;
    }

    /*======================================= Engram Soul/Memory  =========================*/

    public static String getEngramSoulKey(String boId) {
        return PLAT_PREFIX + "engram:soul:" + boId;
    }

    public static String getEngramMemoryKey(String boId) {
        return PLAT_PREFIX + "engram:memory:" + boId;
    }

    public static String getEngramTurnKey(String feedbackId) {
        return PLAT_PREFIX + "engram:turn:" + feedbackId;
    }

    /** AI Brain 外部会话 ID → 本地 conversation.id 映射（TTL 与 turn 上下文一致即可） */
    public static String getEngramBrainConversationKey(String boId, String externalConversationId) {
        return PLAT_PREFIX + "engram:brain-conv:" + boId + ":" + externalConversationId;
    }

    public static final String TOOL_AUTH_SESSION = "chatbot:tool-auth:session:";
    public static final String TOOL_AUTH_IDX_USER = "chatbot:tool-auth:idx:user:";
    public static final String TOOL_AUTH_IDX_USER_HUMAN = "chatbot:tool-auth:idx:user:human:";

    /** 业务环境参数 Token（企业端菜单等）：Session / 用户索引 */
    public static final String BIZ_ENV_SESSION = "chatbot:biz-env:session:";
    public static final String BIZ_ENV_IDX_USER = "chatbot:biz-env:idx:user:";

    /*======================================= 会话标题生成 =========================*/

    /**
     * 用户手工修改过会话标题；异步回填前若存在则跳过（TTL 建议 1 天）
     */
    public static String getConversationTitleManualKey(String conversationId) {
        return PLAT_PREFIX + "conversation:title:manual:" + conversationId;
    }

}
