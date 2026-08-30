package com.nxin.chatbot.common.constants;

import com.nxin.common.constants.RuntimeIdentity;

/**
 * 通用常量信息
 *
 * @author sunlingjun
 */
public class ConstantsSystem {

    public static final String HUMAN_CODE_PREFIX = "dh";


    /**
     * 定时任务白名单配置（仅允许访问的包名，如其他需要可以自行添加）
     */
    public static final String[] JOB_WHITELIST_STR = {"com.sunlingjun"};

    /**
     * 定时任务违规的字符
     */
    public static final String[] JOB_ERROR_STR = {"java.net.URL", "javax.naming.InitialContext", "org.yaml.snakeyaml",
            "org.springframework", "org.apache", "com.sunlingjun.common.utils.file"};

    /**
     * UTF-8 字符集
     */
    public static final String UTF8 = "UTF-8";

    /**
     * GBK 字符集
     */
    public static final String GBK = "GBK";

    /*======== function_external_binding（功能外部资源绑定）========*/

    /**
     * binding_type：第三方数据集（表字段 TINYINT 业务码）
     */
    public static final byte FUNCTION_EXTERNAL_BINDING_TYPE_DATASET = 1;

    /**
     * binding_type：UniSphere 功能注册（外部功能主键存于 external_id）
     */
    public static final byte FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE = 2;

    /**
     * 技能元信息 external_binding_by_type 中，数据集类型对应的 JSON 分组键（与历史字符串约定一致）
     */
    public static final String FUNCTION_EXTERNAL_BINDING_TYPE_DATASET_KEY = "DATASET";

    /**
     * 技能元信息中 UniSphere 绑定分组键
     */
    public static final String FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE_KEY = "UNISPHERE";

    /**
     * 下发技能元信息时，binding_type 为 null 时在分组 JSON 中使用的键
     */
    public static final String FUNCTION_EXTERNAL_BINDING_TYPE_GROUP_FALLBACK = "_";

    /** status：已删除（逻辑删） */
    public static final byte FUNCTION_EXTERNAL_BINDING_STATUS_DELETED = 0;

    /** status：正常 */
    public static final byte FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL = 1;

    /*======== human_external_binding（数字人外部资源绑定；binding_type/status 与上表同语义）========*/

    public static boolean isFunctionExternalBindingNormal(Byte status) {
        return status != null && status == FUNCTION_EXTERNAL_BINDING_STATUS_NORMAL;
    }

    /**
     * 将库表 binding_type（TINYINT）映射为下发 JSON 的分组键；未知编码使用数字字符串。
     */
    public static String toExternalBindingJsonGroupKey(Byte bindingType) {
        if (bindingType == null) {
            return FUNCTION_EXTERNAL_BINDING_TYPE_GROUP_FALLBACK;
        }
        if (bindingType == FUNCTION_EXTERNAL_BINDING_TYPE_DATASET) {
            return FUNCTION_EXTERNAL_BINDING_TYPE_DATASET_KEY;
        }
        if (bindingType == FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE) {
            return FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE_KEY;
        }
        return String.valueOf(bindingType);
    }

    /*======== 开放平台架构权限树节点（list/tree 接口 JSON，与 ArchitecturePrivilegesClient 约定一致）========*/

    /** 树节点类型字段（snake_case） */
    public static final String ARCHITECTURE_TREE_JSON_NODE_TYPE = "node_type";
    /** 树节点类型字段（camelCase，兼容） */
    public static final String ARCHITECTURE_TREE_JSON_NODE_TYPE_CAMEL = "nodeType";
    /** 子节点数组 */
    public static final String ARCHITECTURE_TREE_JSON_CHILDREN = "children";
    /** 节点主键；{@code node_type=privilege} 时与本地 {@code function_external_binding.external_id} 对应 */
    public static final String ARCHITECTURE_TREE_JSON_ID = "id";
    /** 剪枝后挂到 privilege 叶子上的本地功能主键 */
    public static final String ARCHITECTURE_TREE_JSON_SKILL_ID = "skill_id";
    /** 工具权限树 privilege 叶子上的本地工具主键（skill_detail.id） */
    public static final String ARCHITECTURE_TREE_JSON_TOOL_ID = "toolId";
    /** 剪枝后 privilege 叶子上的 {@code function_detail.icon} */
    public static final String ARCHITECTURE_TREE_JSON_ICON = "icon";
    /** 剪枝后 privilege 叶子 JSON {@code code}：值为 {@code function_detail.english_name}（无回退） */
    public static final String ARCHITECTURE_TREE_JSON_CODE = "code";

    /** {@code node_type}：权限叶子 */
    public static final String ARCHITECTURE_TREE_NODE_TYPE_PRIVILEGE = "privilege";
    /** {@code node_type}：分类（中间节点） */
    public static final String ARCHITECTURE_TREE_NODE_TYPE_CATEGORY = "category";

    /** 数据集权限树 privilege 叶子上的 ApiSet 数据集 id（ObjectId 字符串） */
    public static final String ARCHITECTURE_TREE_JSON_PRIVILEGE_CODE = "privilege_code";

    /** 数据集权限树 privilege 叶子：是否配置了 mock 数据（由 {@code /apiset/mock/check} 回填） */
    public static final String ARCHITECTURE_TREE_JSON_HAS_MOCK_DATA = "has_mock_data";

    /*======== function 按技能分类编码精简列表（id/code/name，非分页单次上限）========*/

    /**
     * 单 {@code category_code} 下最多返回条数（SQL LIMIT）；与产品约定一致。
     */
    public static final int FUNCTION_LIST_BY_CATEGORY_CODE_MAX_ROWS = 2000;

    /**
     * 门户「按技能分类 + 业务类型树」中，无业务类型编码或字典无匹配时的分组节点 {@code businessTypeCode} 占位。
     */
    public static final String PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_CODE =
        "__uncategorized_business_type__";

    /**
     * 上述占位节点展示名称。
     */
    public static final String PORTAL_FUNCTION_BUSINESS_TYPE_UNCATEGORIZED_NODE_NAME = "未分类";

    /**
     * 门户 list-all 形态分组树中「我的」分类节点 {@code businessTypeCode}，与 options-tree {@code id=my_created} 对齐。
     */
    public static final String PORTAL_FUNCTION_MY_CREATED_NODE_CODE = "my_created";

    /**
     * 「我的」分类节点展示名称。
     */
    public static final String PORTAL_FUNCTION_MY_CREATED_NODE_NAME = "我的";

    /*======== 外发 HttpClient（HttpClientService）默认超时（秒）========*/

    /**
     * 开放平台架构权限、ApiSet 批量等外发 GET/POST JSON 的默认超时，与 {@link com.nxin.common.utils.HttpClientService} 入参一致。
     */
    public static final int HTTP_CLIENT_OUTBOUND_DEFAULT_TIMEOUT_SECONDS = 15;

    /** basicservice 文本/图像内容审核（textCensor / imgCensor）外发超时（秒） */
    public static final int CONTENT_CENSOR_HTTP_TIMEOUT_SECONDS = 10;

    /*======== moderation.config（内容审核 Apollo JSON）========*/
    /*
     * 示例：
     * {
     *   "severe.user.list": ["1", "2", "3"],
     *   "severe.agent.code": ["agent_a", "agent_b"],
     *   "severe.localAIRule.open": "1",
     *   "default.localAIRule.open": "0",
     *   "default.question.text.moderation.open": "1",
     *   "default.question.image.moderation.open": "1",
     *   "default.answer.text.moderation.open": "1",
     *   "answer.text.moderation.agent.code": ["agent_x"],
     *   "imageCensorStrategyId": 2015893
     * }
     */

    /** Apollo 配置项名（值为 JSON，见上方示例） */
    public static final String MODERATION_CONFIG_APOLLO_KEY = "moderation.config";

    /*--- severe：名单命中或无法解析 boId/agentCode 时使用的加严档位 ---*/

    /** severe 名单：用户 boId（字符串列表，与 WebhookVo.boId 比较） */
    public static final String MODERATION_CFG_SEVERE_USER_LIST = "severe.user.list";

    /** severe 名单：数字人 code */
    public static final String MODERATION_CFG_SEVERE_AGENT_CODE = "severe.agent.code";

    /** severe 档位：本地 AI 规则审核 */
    public static final String MODERATION_CFG_SEVERE_LOCAL_AI_RULE_OPEN = "severe.localAIRule.open";

    /*--- default：未命中 severe 名单且能解析上下文时的默认档位 ---*/

    /** default 档位：本地 AI 规则审核 */
    public static final String MODERATION_CFG_DEFAULT_LOCAL_AI_RULE_OPEN = "default.localAIRule.open";

    /** default 档位：问题远程文本审核 */
    public static final String MODERATION_CFG_DEFAULT_QUESTION_TEXT_OPEN = "default.question.text.moderation.open";

    /** default 档位：问题远程图片审核 */
    public static final String MODERATION_CFG_DEFAULT_QUESTION_IMAGE_OPEN = "default.question.image.moderation.open";

    /** default 档位：回复远程文本审核 */
    public static final String MODERATION_CFG_DEFAULT_ANSWER_TEXT_OPEN = "default.answer.text.moderation.open";

    /** default 档位：名单内数字人回复强制走远程文本审核（与 default.answer.text.moderation.open 叠加） */
    public static final String MODERATION_CFG_ANSWER_TEXT_MODERATION_AGENT_CODE = "answer.text.moderation.agent.code";

    /** 图片内容审核策略 Id（basicservice imgCensor strategyId） */
    public static final String MODERATION_CFG_IMAGE_CENSOR_STRATEGY_ID = "imageCensorStrategyId";

    /*======== sensitive_word_check_result 审核落库维度 ========*/

    /** 校验对象：用户问题 */
    public static final int SENSITIVE_CONTENT_CHECK_TYPE_QUESTION = 1;
    /** 校验对象：模型回复 */
    public static final int SENSITIVE_CONTENT_CHECK_TYPE_ANSWER = 2;
    /** 校验对象：用户提问中的图片 */
    public static final int SENSITIVE_CONTENT_CHECK_TYPE_IMAGE = 3;

    /** 命中来源：未命中（通过） */
    public static final int SENSITIVE_HIT_SOURCE_NONE = 0;
    /** 命中来源：本地规则（BasedPastProblems） */
    public static final int SENSITIVE_HIT_SOURCE_LOCAL = 1;
    /** 命中来源：第三方敏感词服务 */
    public static final int SENSITIVE_HIT_SOURCE_REMOTE = 2;
    /** 命中来源：图片审核（预留） */
    public static final int SENSITIVE_HIT_SOURCE_IMAGE = 3;

    /** matched_words JSON 中命中来源字段：本地规则 */
    public static final String SENSITIVE_MATCHED_SOURCE_RULE = "rule";
    /** matched_words JSON 中命中来源字段：第三方 */
    public static final String SENSITIVE_MATCHED_SOURCE_REMOTE = "remote";
    /** matched_words JSON 中命中来源字段：图片审核（预留） */
    public static final String SENSITIVE_MATCHED_SOURCE_IMAGE = "image";

    /*======== function_detail 数据归属 / function_property.process_desc ========*/

    /** function_detail 数据归属：系统级 */
    public static final int FUNCTION_OWNER_TYPE_SYSTEM = 1;
    /** function_detail 数据归属：用户级 */
    public static final int FUNCTION_OWNER_TYPE_USER = 2;
    /** function_detail 数据归属：企业级（租户资产，owner_id=enterpriseId） */
    public static final int FUNCTION_OWNER_TYPE_ENTERPRISE = 3;

    /*======== skill_subscribe（技能订阅，与权限中心无关）========*/

    /** {@code skill_subscribe.status}：0 已取消（逻辑退订，保留历史行） */
    public static final byte FUNCTION_SUBSCRIBE_STATUS_CANCELLED = 0;
    /** {@code skill_subscribe.status}：1 有效订阅 */
    public static final byte FUNCTION_SUBSCRIBE_STATUS_ACTIVE = 1;
    /** 门户批量查询订阅状态/计数时，{@code functionIds} 单次上限 */
    public static final int FUNCTION_SUBSCRIBE_BATCH_MAX_SIZE = 100;
    /**
     * Apollo 配置项：订阅「是否已订」匹配策略，取值见 {@link com.nxin.chatbot.digital.enums.SkillSubscribeMatchModeEnum}；
     * 未配置时默认 {@code ALL_CONTEXT}（四元组全匹配）。
     */
    public static final String FUNCTION_SUBSCRIBE_MATCH_MODE_APOLLO_KEY = "function.subscribe.match.mode";

    /** Apollo：全员默认下发的系统级技能 function_id 列表（JSON 数组，如 {@code []}） */
    public static final String DEFAULT_PERMISSION_SKILL_ID_LIST_APOLLO_KEY = "default.permission.skill.id.list";

    /** Apollo：需合并默认系统技能的 bot_id 列表（JSON 数组，如 {@code []}） */
    public static final String ADD_DEFAULT_SKILLS_BOT_LIST_APOLLO_KEY = "add.default.skills.bot.list";

    /** function_detail.english_name 最大长度（与库表 VARCHAR(100) 一致） */
    public static final int FUNCTION_ENGLISH_NAME_MAX_LEN = 100;

    public static boolean isFunctionOwnerSystem(Integer ownerType) {
        return ownerType == null || ownerType == FUNCTION_OWNER_TYPE_SYSTEM;
    }

    public static boolean isFunctionOwnerEnterprise(Integer ownerType) {
        return ownerType != null && ownerType == FUNCTION_OWNER_TYPE_ENTERPRISE;
    }

    /** 管理端 / 门户创建允许的归属：仅系统、个人 */
    public static boolean isManageOrPortalOwnerType(Integer ownerType) {
        return ownerType != null
            && (ownerType == FUNCTION_OWNER_TYPE_SYSTEM || ownerType == FUNCTION_OWNER_TYPE_USER);
    }

    public static String resolveEnterpriseOwnerId(Long enterpriseId) {
        return enterpriseId == null ? null : String.valueOf(enterpriseId);
    }

    /*======== filling.config（盐城备案对话 Apollo JSON）========*/

    /** Apollo 配置项名 */
    public static final String FILLING_CONFIG_APOLLO_KEY = "filling.config";

    /** JSON 字段：上游完整请求地址 */
    public static final String FILLING_CFG_REQ_URL = "reqUrl";

    /** JSON 字段：合法 Bearer Token，多个英文逗号分隔 */
    public static final String FILLING_CFG_VALID_KEYS = "validKeys";

    /*======== skill sync（AI Ability 第三方）========*/

    /** 同步来源系统标识，对应接收方 source_system */
    public static final String SKILL_SYNC_SOURCE_SYSTEM = RuntimeIdentity.outboundName();

    /** 单次 push 批次大小上限 */
    public static final int SKILL_SYNC_PUSH_BATCH_SIZE = 100;

    /** 三方 push.status：归档（不再满足同步范围等） */
    public static final String SKILL_SYNC_REMOTE_STATUS_ARCHIVED = "archived";

    /** 技能同步 push：系统级技能 owner_user_id */
    public static final long SKILL_SYNC_SYSTEM_OWNER_USER_ID = 0L;

    /** 三方 push.status：已删除（权限中心功能不存在导致本地绑定清理） */
    public static final String SKILL_SYNC_REMOTE_STATUS_DELETED = "deleted";

}
