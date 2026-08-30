package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import lombok.Data;

/**
 * digital_knowledge
 *
 * @author
 */
@Data
public class DigitalKnowledge implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 知识库id
     */
    private Long knowledgeId;

    /**
     * 知识库名称
     */
    private String knowledgeName;


    /**
     * 知识库类型
     */
    private Integer baseType;

    /**
     * 创建人id
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新人id
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    /**
     * 1:正常 0:删除
     */
    private Boolean status;

    @Serial
    private static final long serialVersionUID = 1698919139000L;
}