package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * skill_detail
 *
 * @author
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class SkillDetail extends PageInfo implements Serializable {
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
     * 技能类型 1:metabase接口 2:新增api
     */
    private Integer type;

    /**
     * 名称
     */
    private String name;

    /**
     * 工具唯一编码（Proxy toolCode），全局唯一；新建规则同 function_detail（UUID 去横线）
     */
    private String code;

    /**
     * 技能类型
     */
    private String skillType;

    /**
     * 技能展示名称
     */
    private String summary;

    /**
     * 技能关联的策略id(例如关联的api策略id)
     */
    private String strategyId;

    /**
     * 策略内容(例如: metabase接口guid)
     */
    private String strategyContent;

    /**
     * 描述
     */
    private String description;

    /**
     * caption
     */
    private  String caption;

    /**
     * 领域 例如：行业数据库
     */
    private String domain;

    /**
     * 接口路径
     */
    private String url;

    /**
     * 测试环境接口路径
     */
    private String urlTest;

    /**
     * 请求方式 默认1：POST 2:GET
     */
    private Integer method;

    /**
     * 1:application/x-www-form-urlencoded 2:application/json
     */
    private Integer contentType;

    /**
     * 请求参数 json
     */
    private String inParameters;

    /**
     * 请求参数解析枚举等逻辑后的结果 需要传递给大模型
     */
    private String inParametersAnalysis;

    /**
     * 输出参数 json
     */
    private String outParameters;

    /**
     * 分析输出样例(大模型)
     */
    private String  analyzeOutputExample;

    /**
     * 标签
     */
    private String tags;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 是否是异步技能 0-否 1-是
     */
    private Integer isAsync;

    /**
     * 状态 1:正常 0:删除
     */
    private Boolean status;

    /**
     * 创建人
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新人
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 一级分类
     */
    private String  firstClassifyStr;

    /**
     * 二级分类
     */
    private String  secondClassifyStr;

    @Serial
    private static final long serialVersionUID = 1702015756000L;
}