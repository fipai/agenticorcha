package com.nxin.chatbot.digital.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * digital_expert_mindset
 * @author
 */
@Data
public class DigitalExpertMindset implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 专家分析id
     */
    private Long mindsetId;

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

    private static final long serialVersionUID = 1714288105000L;
}