package com.nxin.chatbot.digital.domain.function;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 业务关联数字人表
 * associate_human
 */
@Data
public class AssociateHuman implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 业务类型 1:功能
     */
    private Integer businessType;

    /**
     * 业务id 如:功能id
     */
    private Long businessId;

    /**
     * 数字人id, 0:表示所有
     */
    private Long humanId;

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

    private static final long serialVersionUID = 1L;
}