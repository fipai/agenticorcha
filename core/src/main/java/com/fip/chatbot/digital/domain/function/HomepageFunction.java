package com.nxin.chatbot.digital.domain.function;

import com.nxin.common.entity.PageInfo;

import java.io.Serial;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 首页功能详情
 * homepage_function
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class HomepageFunction extends PageInfo {
    /**
     * 主键id
     */
    private Long id;

    /**
     * code
     */
    private String code;

    /**
     * 名称
     */
    private String name;

    /**
     * 关联的功能code
     */
    private String associateFunctionCode;

    /**
     * 问候语
     */
    private String greeting;

    /**
     * 描述
     */
    private String description;

    /**
     * 图标
     */
    private String icon;

    /**
     * 状态 0：下线 1：发布
     */
    private Integer state;

    /**
     * 是否展示 1:展示 0:不展示
     */
    private Boolean isShow;

    /**
     * 顺序
     */
    private Integer order;

    /**
     * 分类类型：1 功能分类的分类（分组），2 功能分类（库表非空，默认 2）
     */
    private Integer classificationType;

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

    @Serial
    private static final long serialVersionUID = 8982872314194384728L;
}