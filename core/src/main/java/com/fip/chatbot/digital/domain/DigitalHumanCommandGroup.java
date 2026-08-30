package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * digital_human_command_group
 * @author slj
 */
@Data
@EqualsAndHashCode(callSuper=false)
public class DigitalHumanCommandGroup extends DigitalHumanCommandGroupKey implements Serializable {

    /**
     * 分类名
     */
    private String name;

    /**
     * 类型
     */
    private Integer commandType;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;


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

    @Serial
    private static final long serialVersionUID = 1692326822000L;
}