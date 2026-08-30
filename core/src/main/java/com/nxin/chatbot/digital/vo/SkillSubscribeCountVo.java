package com.nxin.chatbot.digital.vo;

import lombok.Data;

/**
 * 门户技能订阅计数响应（真实订阅，不含 function_property.virtual_num）。
 */
@Data
public class SkillSubscribeCountVo {
    /** 技能 id */
    private Long skillId;
    /** 去重订阅用户数 */
    private Integer userDedupCount;
    /** 有效订阅总行数（不去重） */
    private Integer subscribeRowCount;
}
