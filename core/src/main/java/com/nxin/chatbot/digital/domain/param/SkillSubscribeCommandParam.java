package com.nxin.chatbot.digital.domain.param;

import lombok.Data;

/**
 * 门户技能订阅/退订写操作入参。
 * <p>{@code userId} 由 Controller 从登录态写入，前端不传。</p>
 */
@Data
public class SkillSubscribeCommandParam {
    /** 技能 id（function_detail.id），必填 */
    private Long skillId;
    /** 当前企业上下文，可选，默认 0 */
    private Long enterpriseId;
    /** 当前集团上下文，可选，默认 0 */
    private Long groupId;
}
