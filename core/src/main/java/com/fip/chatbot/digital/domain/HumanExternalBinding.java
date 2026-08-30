package com.nxin.chatbot.digital.domain;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 数字人外部资源绑定表 human_external_binding。
 */
@Data
public class HumanExternalBinding implements Serializable {

    /**
     * 主键
     */
    private Long id;

    /**
     * 数字人 id，关联 digital_human.id
     */
    private Long humanId;

    /**
     * 绑定种类（TINYINT），与 {@link com.nxin.chatbot.common.constants.ConstantsSystem} 中功能外部绑定业务码一致；
     * 库表注释：2=UniSphere 等。**业务约定**：{@code binding_type=2} 时同一 {@code human_id} 仅一条有效绑定。
     */
    private Byte bindingType;

    /**
     * 外部资源主键（字符串）
     */
    private String externalId;

    /**
     * 排序字段（{@code binding_type=2} 每人仅一行时通常为占位）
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
     * 创建人 id
     */
    private Long createBy;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新人 id
     */
    private Long updateBy;

    /**
     * 更新时间
     */
    private Date updateTime;

    @Serial
    private static final long serialVersionUID = 1L;
}
