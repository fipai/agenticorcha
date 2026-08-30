package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * command_group
 * @author slj
 */
@Data
public class CommandGroup implements Serializable {
    /**
     * ID
     */
    private Long groupId;

    /**
     * 归属企业ID，0=平台/未归属（企业端自维护）
     */
    private Long enterpriseId;

    /**
     * 归属集团ID，0=未归属（列名 group_org_id）
     */
    private Long groupOrgId;

    /**
     * 分类名
     */
    private String name;

    /**
     * 概要描述 100字以内
     */
    private String summary;

    /**
     * 类型：1 常用指令，2 ai首页，3 报表，4 AI大脑（与 {@link com.nxin.chatbot.digital.enums.DigitalCommandTypeEnum} 一致）
     */
    private Integer commandType;

    /**
     * 渲染类型
     */
    private Integer rendererType;

    /**
     * 字体颜色
     */
    private String fontsColor;
    /**
     * 背景颜色
     */
    private String backgroundColor;

    /**
     * 图标
     */
    private String iconUrl;

    /**
     * 属性 1:常用指令 2:附属数字人
     */
    private Integer propertyType;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 状态：0-删除,1-正常
     */
    private Boolean status;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 更新人ID
     */
    private Long updateBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1691982115000L;
}