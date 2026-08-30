package com.nxin.chatbot.digital.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * digital_function
 *
 * @author
 */
@Data
public class FunctionSimpleDetailVo implements Serializable {


    private Long humanId;


    private Long id;

    /**
     * code
     */
    private String functionCode;

    /**
     * 英文名称 {@code function_detail.english_name}
     */
    private String englishName;

    /**
     * 名称
     */
    private String functionName;

    /**
     * icon
     */
    private String  functionIcon;


    /**
     * 数字人id
     */
    private Long functionHumanId;

    /**
     * 功能分类
     */
    private String functionType;


    private String functionTypeName;

    /**
     * 描述
     */
    private String functionDescription;

    /**
     * 是否是场级功能
     */
    private Boolean isFarmFunction;

    /**
     * 业主类型
     */
    private Integer ownerType;

    /**
     * 业主id
     */
    private String ownerId;

    /**
     * 生命周期状态（{@code function_detail.state}）：-1 已删除、0 已下线、1 已发布、2 开发中、3 技能创建中。
     */
    private Integer state;

    /**
     * 技能定义版本（{@code function_detail.version_type}）：1 兼容版、2 标准版。
     */
    private Integer versionType;

    /**
     * 功能排序（{@code function_detail.order}）；组内排序：升序，null 在后。
     */
    private Integer order;

    /**
     * 更新时间（{@code function_detail.update_time}）；组内次级排序：降序，null 在后。
     */
    private Date updateTime;

    /**
     * 创建者 boId（{@code function_detail.create_bo_id}）。
     */
    private Long createBoId;

    /**
     * 首页功能分类排序（{@code homepage_function.order}）；平铺列表分组间排序：升序，null 在后。
     */
    private Integer homepageFunctionOrder;

    /**
     * 首页功能分类更新时间（{@code homepage_function.update_time}）；平铺列表分组间次级排序：降序，null 在后。
     */
    private Date homepageFunctionUpdateTime;

    /**
     * 当前用户是否可门户删除（与 {@code FunctionPortalCreateService#deleteSkill} 准入校验一致）。
     */
    private Boolean allowDelete;

    @Serial
    private static final long serialVersionUID = 1719458850000L;


}
