package com.nxin.chatbot.sensitiveWord.support;

/**
 * 单次审核请求解析后的开关组合，由 {@link ModerationConfigResolver} 根据 boId、数字人 code 与
 * {@code moderation.config} 合成，对应 <b>severe</b>（名单或无法识别上下文）或 <b>default</b> 档位。
 */
public record ModerationRuntimeFlags(
    /** 是否走本地 AI 规则（{@link com.nxin.chatbot.common.utils.moderation.UserContentModerationUtil}） */
    boolean localRuleEnabled,
    /** 问题文本是否走远程敏感词 */
    boolean questionTextRemoteEnabled,
    /** 问题图片是否走远程图审（有 URL 时才实际调用） */
    boolean questionImageRemoteEnabled,
    /** 回复文本是否走远程敏感词 */
    boolean answerTextRemoteEnabled,
    /** 图审策略 Id，对应配置 {@code imageCensorStrategyId} */
    Integer imageCensorStrategyId,
    /** true=severe 档位；false=default 档位（便于日志与排查） */
    boolean severeProfile
) {

    /** 配置缺失或解析失败时的全关状态。 */
    public static ModerationRuntimeFlags allOff() {
        return new ModerationRuntimeFlags(false, false, false, false, null, false);
    }

    /** 问题侧是否存在任一审核能力（文本本地/远程或图片远程）。 */
    public boolean hasAnyQuestionModerationEnabled() {
        return localRuleEnabled || questionTextRemoteEnabled || questionImageRemoteEnabled;
    }
}
