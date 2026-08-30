package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 工具外部资源绑定
 * tool_external_binding
 */
@Data
public class ToolExternalBinding implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 工具id，关联 skill_detail.id
     */
    private Long toolId;

    /**
     * 绑定种类业务码（TINYINT），如 {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_DATASET}、
     * {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE}
     */
    private Byte bindingType;

    /**
     * 外部资源主键（字符串）
     */
    private String externalId;

    /**
     * 同一工具同类型下排序
     */
    private Integer sort;

    /**
     * 备注/扩展说明
     */
    private String remark;

    /**
     * 状态：1 正常 0 已删除（逻辑删）
     */
    private Byte status;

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

    @Serial
    private static final long serialVersionUID = 1L;
}
