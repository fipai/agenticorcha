package com.nxin.chatbot.digital.vo;

import lombok.Data;

/**
 * 门户技能订阅状态响应。
 */
@Data
public class SkillSubscribeStatusVo {
    /** 技能 id */
    private Long skillId;
    /** 按当前匹配策略判断是否已订阅 */
    private Boolean subscribed;
    /** 查询上下文：用户 boId */
    private Long userId;
    /** 查询上下文：企业 id */
    private Long enterpriseId;
    /** 查询上下文：集团 id */
    private Long groupId;
    /** 实际使用的匹配策略，见 SkillSubscribeMatchModeEnum */
    private String matchMode;
}
