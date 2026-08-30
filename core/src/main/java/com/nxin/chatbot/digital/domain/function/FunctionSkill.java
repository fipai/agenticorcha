package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 功能绑定的功能列表
 * function_skill
 */
@Data
public class FunctionSkill implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 功能id
     */
    private Long functionId;

    /**
     * 功能id
     */
    private Long skillId;

    /**
     * 顺序
     */
    private Integer sort;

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
     * 请求可选字段：与表单「资源绑定」一致；不落库，仅用于绑定接口在写库前同步主档。
     */
    private Integer resourceBindType;

    @Serial
    private static final long serialVersionUID = -3834450515811051174L;
}