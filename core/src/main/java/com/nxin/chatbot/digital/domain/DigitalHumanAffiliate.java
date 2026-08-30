package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数字人附属关系表
 * digital_human_affiliate
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class DigitalHumanAffiliate extends BaseEntity implements Serializable {
    /**
     * ID
     */
    private Long id;

    /**
     * 数字人识别码 dh type 202307131200 00001
     */
    private String humanCode;

    /**
     * 附属数字人识别码 dh type 202307131200 00001
     */
    private String affiliateCode;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 创建人名称
     */
    private String createName;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 数字人名称
     */
    private String name;
    /**
     *数字人头像
     */
    private String portraitUrl;

    /**
     * 封面图地址（来自 digital_human.cover_url）
     */
    private String coverUrl;

    @Serial
    private static final long serialVersionUID = 1L;
}