package com.nxin.chatbot.enterprise.param;

import lombok.Data;

/**
 * 企业端数字人绑定技能入参。{@link #id} 为 {@code function_detail.id}，兼容旧字段 {@link #functionId}。
 */
@Data
public class EnterpriseBindSkillParam {

    /** function_detail.id */
    private Long id;
    /** 兼容爱思旧字段 */
    private Long functionId;
    private String functionCode;

    public Long resolveFunctionDetailId() {
        if (id != null && id > 0) {
            return id;
        }
        if (functionId != null && functionId > 0) {
            return functionId;
        }
        return null;
    }
}
