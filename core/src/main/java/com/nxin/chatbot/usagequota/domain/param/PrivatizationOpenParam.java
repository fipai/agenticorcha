package com.nxin.chatbot.usagequota.domain.param;

import lombok.Data;

import java.util.List;

/**
 * 开通编排入参（① 产品开通 + 默认授额 + 系统配置骨架）
 */
@Data
public class PrivatizationOpenParam {

    /** GROUP / ENTERPRISE */
    private String scopeType;
    private String scopeId;
    private String scopeName;
    /** 企业开通时所属集团（必填；企业必有归属，落主档 parent_group_id） */
    private String parentGroupId;
    /** 默认 2608060929265766701 */
    private String productCode;
    private String productName;
    private String menuPackageId;
    /** 应用市场外部单号；已有则跳过内网 openfree；空则服务端调市场后回填，失败不落本地 */
    private String externalOrderNo;
    private String remark;

    /**
     * 是否调用应用市场内网开通（openfree.manage）。
     * 默认 true；已传 {@link #externalOrderNo} 时跳过；单测可显式 false。
     */
    private Boolean callAppMarket;
    /**
     * 开通人用户中心 ID（应用市场 customerId）。
     * 管理端选人后直传；空则用 {@link #customerPhone} 解析。
     */
    private String customerId;
    /**
     * 开通人手机号：用于用户中心 {@code findByAuthorizedPhone} 解析 customerId。
     * 管理端可不传，由 Controller 从 CAS 登录态补齐。
     */
    private String customerPhone;
    /** 租赁/授权模式；空则租赁默认 */
    private String priceMode;
    /**
     * 是否开通到个人：1 个人 / 0 企业（默认）。
     * 须与 {@link #scopeId} 语义一致；企业/集团规格开通给 0。
     */
    private Integer openType;
    /** 是否免费：1 免费（默认）/ 0 非免费（须填开通天数） */
    private Integer isFree;
    /** 开通天数（天）；免费忽略；非免费空则默认 365 */
    private Integer trialDay;

    /** legacy / data-space */
    private String permissionMode;
    private String authMode;
    private String datahubMode;
    private String metricsMode;
    private String kbEngine;
    private String dataSpaceId;
    /** 企业数字人属性开关 JSON；空则用默认 */
    private String attrSwitchesJson;

    /** 是否同时授额；旧版默认 true，新版强制跳过 */
    private Boolean grantQuota;
    /** 自定义配额行；空则用试用默认模板 */
    private List<QuotaConfigItemParam> quotaConfigs;
}
