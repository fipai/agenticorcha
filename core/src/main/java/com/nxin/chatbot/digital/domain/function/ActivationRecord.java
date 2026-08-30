package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 开通记录表
 * activation_record
 */
@Data
public class ActivationRecord implements Serializable {
    /**
     * 主键id
     */
    private Long id;

    /**
     * 功能id
     */
    private Long functionId;

    /**
     * 企业id
     */
    private Long enterpriseId;

    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 开通人id
     */
    private Long activationUserId;

    /**
     * 开通人姓名
     */
    private String activationUserName;

    /**
     * 订单id
     */
    private String orderId;

    /**
     * 1:有效 0:删除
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
    private static final long serialVersionUID = 5060246623654538012L;
}