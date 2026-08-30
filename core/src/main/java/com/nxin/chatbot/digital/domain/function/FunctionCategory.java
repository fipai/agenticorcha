package com.nxin.chatbot.digital.domain.function;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * function_category
 * @author 
 */
@Data
public class FunctionCategory implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 功能id
     */
    private Long functionId;

    /**
     * 分类code
     */
    private String categoryCode;

    /**
     * 分类名称
     */
    private String categoryName;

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

    private static final long serialVersionUID = 1721797824000L;
}