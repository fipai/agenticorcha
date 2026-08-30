package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

import com.nxin.common.entity.PageInfo;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * digital_function
 * @author 
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class DigitalFunction extends PageInfo implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 数字人id
     */
    private Long humanId;

    /**
     * 功能code
     */
    private String functionCode;

    /**
     * 备注
     */
    private String remark;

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
    private static final long serialVersionUID = 1719458850000L;
}