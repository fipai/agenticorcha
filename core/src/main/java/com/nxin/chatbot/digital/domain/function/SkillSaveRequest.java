package com.nxin.chatbot.digital.domain.function;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 门户/管理端标准技能保存入参；GET /detail 响应与之字段对齐，并额外含 {@link #state}、{@link #createState}、
 * {@link #showUpdate}、{@link #showPublish}、{@link #showTest}、{@link #showMockOption}、{@link #hiddenPromptArea}、
 * {@link #processDescEmpty} 等详情专用字段。
 * <p>
 * 门户 {@code saveAndUpdate} 忽略 {@link #processDesc}；管理端 {@code /standard/saveAndUpdate} 新建导入时必填。
 */
@Data
public class SkillSaveRequest implements Serializable {

    /** 系统内部标识 code：空=新建，非空=按 code 更新 */
    private String code;

    private String name;
    private String englishName;

    /** 数据归属：1 系统 / 2 个人 / 3 企业；管理端/门户只认 1/2，企业门面强制写 3 */
    private Integer ownerType;
    private String description;
    private String icon;
    private String prompt;
    private String roleDefinition;
    private String instruction;

    /** 首页分类 id 列表 → function_relation（relation_type=1） */
    private List<Long> homepageFunctionRelationIdList;

    /** 功能分类 code 列表 → function_category；管理端保存可选 */
    private List<String> categoryList;

    /** 关联工具 → function_skill */
    private List<Long> toolIds;

    /** 关联数据集 → function_external_binding (binding_type=1) */
    private List<String> datasetIds;

    private Integer resourceBindType;

    /** 数据集取数方式，见 DatasetFetchModeEnum；未传默认原接口 */
    private Integer datasetFetchMode;

    /** 技能定义版本：1 兼容版 / 2 标准版 */
    private Integer versionType;

    private String businessTypeCode;
    private String introduce;
    private List<String> frequentQuestions;
    private String greeting;
    private Integer skillExecuteType;

    /** 生命周期状态，见 FunctionDetailStateEnum；详情响应填充，保存由服务端写入 */
    private Integer state;

    /** 技能创建状态，见 FunctionDetailCreateStateEnum；详情响应填充，保存由服务端写入 */
    private Integer createState;

    /** 创建方式，见 FunctionCreateModeEnum；详情响应填充，创建后不可变 */
    private Integer createMode;

    /** function_detail 主键；仅详情响应，保存请求忽略 */
    private Long functionId;

    /** 是否场级技能；新建暂固定为非场级；更新可传以修改，未传时保持库中原值 */
    private Boolean isFarmFunction;

    /** Base64(tar)；管理端导入必填；门户 save 忽略；管理端 GET /standard/detail 返回；门户 GET 不填充 */
    private String processDesc;

    /** 标准流程摘要；tar 内 SKILL.md 全文（不含 scripts/ 脚本文件），目前只做展示 */
    private String processSummary;

    /** 标准流程是否为空；仅 GET /detail/{code} 响应填充 */
    private boolean processDescEmpty;

    /**
     * 数据集token
     */
    private String datasetToken;

    /**
     * 企业id
     */
    private Long enterpriseId;

    /**
     * 集团id
     */
    private Long groupId;

    /**
     * 创建技能的技能id
     */
    private Long createSkillSkillId;

    /** 详情页是否展示「更新/编辑」：createState=2（完成创建） */
    private boolean showUpdate;

    /** 详情页是否展示「发布」：createState=2 且 state=3 或 1 */
    private boolean showPublish;

    /** 详情页是否展示「试运行」：createState=1、2 或 5（已发布） */
    private boolean showTest;

    /** 详情页是否展示 Mock 选项；暂与 {@link #showTest} 一致 */
    private boolean showMockOption;

    /** 详情页是否隐藏中间技能提示词编辑区：state=1（已发布）时为 true */
    private boolean hiddenPromptArea;
}
