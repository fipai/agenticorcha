package com.nxin.chatbot.usagequota.domain;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * org_product_activation — 产品规格开通主档（D08）
 */
@Data
public class OrgProductActivation implements Serializable {

    private Long id;
    private String scopeType;
    private String scopeId;
    private String scopeName;
    private String parentGroupId;
    private String productCode;
    private String productName;
    private String menuPackageId;
    private String externalOrderNo;
    /** 1 免费 / 0 付费（计期） */
    private Integer isFree;
    /** 开通天数快照；免费为 0 */
    private Integer trialDay;
    /** null=永久；非空=截止时刻（含当日） */
    private Date validUntil;
    /** 开通人用户中心 ID（应用市场 customerId） */
    private Long customerId;
    /** 1 有效 0 停用 */
    private Integer status;
    /** GRANTED / PENDING_QUOTA */
    private String quotaGrantStatus;
    private String remark;
    private Long activatedBy;
    private String activatedByName;
    private Date activatedAt;
    private Long createBy;
    private Long updateBy;
    private Date createTime;
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
