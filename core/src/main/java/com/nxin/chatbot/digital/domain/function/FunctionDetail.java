package com.nxin.chatbot.digital.domain.function;

import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * function_detail
 * @author 
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class FunctionDetail extends PageInfo implements Serializable {
    /**
     * 主键id
     */
    private Long id;

    /**
     * 归属企业ID，0=平台/未归属（企业端自维护）
     */
    private Long enterpriseId;

    /**
     * 归属集团ID，0=未归属（列名 group_org_id）
     */
    private Long groupOrgId;

    /**
     * code
     */
    private String code;

    /**
     * 英文名称（归属内唯一；用户填写）
     */
    private String englishName;

    /**
     * 名称
     */
    private String name;

    /**
     * 技能定义版本：{@link com.nxin.chatbot.digital.enums.FunctionVersionTypeEnum}
     */
    private Integer versionType;

    /**
     * 通道id
     */
    private Long channelId;


    /**
     * 提示语
     */
    private String prompt;

    /**
     * 角色定义
     */
    private String roleDefinition;

    /**
     * Skill 操作说明（Markdown），
     */
    private String instruction;

    /**
     * 描述
     */
    private String description;


    /**
     * 分类简述
     */
    private String categorySimpleDescription;

    /**
     * 颜色
     */
    private String color;


    /**
     * 处理名称
     */
    private String handleName;


    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 图标
     */
    private String icon;

    /**
     * 是否是场级功能
     */
    private Boolean isFarmFunction;

    /**
     * 获取数据的接口url
     */
    private String dataUrl;

    /**
     * 生命周期状态：-1 已删除、0 已下线、1 已发布、2 开发中、3 创建中（create_state 为 0~4 时）
     */
    private Integer state;

    /**
     * 技能创建状态：-1 无、0 创建中、1 初步创建完成、2 完成创建、3 创建失败、4 基本数据生成完成、5 已发布
     */
    private Integer createState;

    /**
     * 创建方式：0 兼容版默认、1 标准版输入思路生成、2 标准版导入标准技能包
     */
    private Integer createMode;

    /**
     * 顺序
     */
    private Integer order;

    /**
     * 资源绑定类型：1 仅工具（function_skill）/ 2 仅数据集（DATASET 外部绑定）/ 3 工具+数据集（预留）
     */
    private Integer resourceBindType;

    /**
     * 数据集取数方式：{@link com.nxin.chatbot.digital.enums.DatasetFetchModeEnum}
     */
    private Integer datasetFetchMode;

    /**
     * 数据归属类型：1-系统级 2-用户级
     */
    private Integer ownerType;

    /**
     * 归属主体ID：系统级为0，用户级为boId
     */
    private String ownerId;

    /**
     * 创建者boId
     */
    private Long createBoId;

    /**
     * 更新者boId
     */
    private Long updateBoId;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    private static final long serialVersionUID = 1721797860000L;
}