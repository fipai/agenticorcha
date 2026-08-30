package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * knowledge_base
 * @author 
 */
@EqualsAndHashCode(callSuper = true)
@Data
@ToString(callSuper = true)
public class KnowledgeBase  extends PageInfo implements Serializable {
    /**
     * ID
     */
    private Long knowledgeId;

    /**
     * 知识库名称（唯一 并且全是英文）
     */
    private String knowledgeName;

    /**
     * 知识库标题
     */
    private String knowledgeTitle;

    /**
     * 三方业务id
     */
    private String businessId;


    /**
     * 知识库类型 1:自建知识库 2：ragflow 3：zsk
     */
    private Integer baseType;

    /**
     * 知识库编码方式 知识库编码方式 0:title和content 1:title
     */
    private Integer encodeTitleOnly;

    /**
     * 知识表标识
     */
    private String formCode;

    /**
     * 文件格式 1:xls 2:xlsx 3:csv
     */
    private Integer formType;

    /**
     * 创建人名称
     */
    private String createName;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 更新人名称
     */
    private String updateName;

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

    /**
     * 状态1:正常 0:删除
     */
    private Boolean status;

    /**
     * 知识库所属类型 0-农信知识库 1-肉牛知识库 2-肉牛规则库
     */
    private Integer belongType;

    /**
     * 分页筛选用企业 ID（非表字段；字符串避免 JS 大整数精度丢失）
     */
    private String enterpriseId;

    /**
     * 知识库归属的企业 ID 列表（非表字段，来自 knowledge_base_enterprise；JSON 用字符串）
     */
    private java.util.List<String> enterpriseIds;

    /**
     * 与 enterpriseIds 同序的企业全名列表（非表字段；绑定快照，供回显）
     */
    private java.util.List<String> enterpriseNames;

    @Serial
    private static final long serialVersionUID = 1698917589000L;
}