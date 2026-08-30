package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 技能订阅「是否已订」的匹配策略（Apollo {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_SUBSCRIBE_MATCH_MODE_APOLLO_KEY}）。
 */
@Getter
@RequiredArgsConstructor
public enum SkillSubscribeMatchModeEnum {
    /** 须存在 {@code function_id + user_id + enterprise_id + group_id} 有效订阅行 */
    ALL_CONTEXT("ALL_CONTEXT"),
    /** 仅匹配 {@code function_id + user_id}，忽略企业与集团上下文 */
    USER_ONLY("USER_ONLY");

    private final String code;

    /**
     * 解析 Apollo/入参字符串；未知或空值回退 {@link #ALL_CONTEXT}。
     */
    public static SkillSubscribeMatchModeEnum resolve(String code) {
        if (code == null) {
            return ALL_CONTEXT;
        }
        for (SkillSubscribeMatchModeEnum item : values()) {
            if (item.code.equalsIgnoreCase(code.trim())) {
                return item;
            }
        }
        return ALL_CONTEXT;
    }
}
