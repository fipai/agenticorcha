package com.nxin.chatbot.digital.domain.function;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * function ai 请求参数
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class FunctionAIBrainParam extends PageInfo {

    /**
     * 功能id
     */
    private Long functionId;

    /**
     * 与 {@link com.nxin.chatbot.digital.dto.FunctionDetailRecord#isFarmFunction()} 同义：{@code true} 场级全量；{@code false} 或未传为非场（不返回场级功能）。
     */
    private Boolean isFarm;

    /**
     * 企业id
     */
    private Long enterpriseId;

    /**
     * 技能分类编码，对应库表 {@code function_category.category_code}；门户「按技能分类全量列表」等接口必填。
     * 与 {@code homepageTypeCategory}（首页分类 / {@code homepage_function.code}）含义不同，勿混用。
     */
    private String functionCategory;

    /**
     * 集团id
     */
    private Long groupId;

    /**
     * 首页分类编码（与分类字典 {@code dictValue}、{@code homepage_function.code} 一致）；技能商店分页等接口使用。
     */
    private String homepageTypeCategory;

    /**
     * 技能名称模糊条件（对应 {@code function_detail.name}，门户 AI 大脑列表接口）
     */
    private String name;

    /**
     * 关键词模糊条件（匹配 {@code function_detail.name} 或 {@code function_detail.description}，门户 AI 大脑列表接口）
     */
    private String keywords;

    /**
     * 类型 1：功能 2：技能 3:首页功能分类
     */
    private Integer type;

    /**
     * 爱思首页功能id
     */
    private Long homepageFunctionId;


    /**
     * 是否只取绑定的技能
     */
    private Boolean filterBoundSkill;


    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 主数字人 code（门户：按架构权限过滤附属数字人列表时使用，对应 {@link com.nxin.chatbot.digital.domain.DigitalHuman#getCode}）。
     */
    private String code;

    /**
     * 附属列表业务类型筛选（透传 {@link com.nxin.chatbot.digital.domain.DigitalHuman#setBusinessType}，可选）。
     */
    private String businessType;

    /**
     * 附属列表 list_show 筛选（透传 {@link com.nxin.chatbot.digital.domain.DigitalHuman#setListShow}，可选）。
     */
    private Boolean listShow;

    /**
     * 数据归属类型筛选：{@code 1} 系统级、{@code 2} 用户级；不传则不按归属过滤。
     */
    private Integer ownerType;

    /**
     * 为 {@code true} 时仅返回在 {@code function_external_binding} 中存在权限中心绑定
     *（{@code binding_type=2}）、{@code status=1} 且 {@code external_id} 非空的技能。
     */
    private Boolean requirePermissionCenterBinding;

    /**
     * 企业功能树分类 id（开放平台 {@code enterprise-functions/tree} 的 {@code category_id} 筛选）。
     */
    private String categoryId;

    /**
     * 企业技能列表订阅态筛选：{@code true} 仅已订阅；{@code false} 仅未订阅；不传则不过滤。
     */
    private Boolean subscribed;

    /**
     * 列表搜索：模糊匹配名称或描述（忽略大小写）。用于 v2「我创建的」、企业技能列表/分类 Tab 等。
     */
    private String search;

    /**
     * 技能定义版本过滤（{@code function_detail.version_type}）：{@code 1} 兼容版、{@code 2} 标准版；
     * 不传则不过滤。门户「我创建的」等列表由调用方按需传入。
     */
    private Integer versionType;

    /**
     * 为 {@code true} 时，对 {@code node_type=privilege} 节点按 {@code privilege_code} 调用 ApiSet mock 检查并回填 {@code has_mock_data}；
     * token 由服务端凭门户 Cookie 换取（Apollo {@code chatbot.schedule.dataset-token.menu-id}）。
     */
    private Boolean checkMockData;

    /**
     * 数据集树取数方式：{@code 1} 原接口(数据集) / {@code 2} DataHub；
     * 未传或非法按 1，对应 Apollo {@code skillConfig.datasetParentNodeId} / {@code newDatasetParentNodeId}。
     */
    private Integer datasetFetchMode;
}
