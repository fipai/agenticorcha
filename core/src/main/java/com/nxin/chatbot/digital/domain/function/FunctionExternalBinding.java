package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 功能外部资源绑定
 * function_external_binding
 */
@Data
public class FunctionExternalBinding implements Serializable {
    /**
     * 主键
     */
    private Long id;

    /**
     * 功能id
     */
    private Long functionId;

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
     * 同一功能同类型下排序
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

    /**
     * 请求可选字段：与表单「资源绑定」一致；不落库，仅用于绑定接口在写库前同步主档。
     */
    private Integer resourceBindType;

    @Serial
    private static final long serialVersionUID = -8268599504743031996L;
}