package com.nxin.chatbot.schedule.support;

import com.nxin.chatbot.common.utils.StringUtils;

/**
 * 定时任务执行失败时对前端的可读提示（立即执行 / SSE 旁路）。
 */
public final class ScheduleTaskFailureMessages {

    public static final String DEFAULT_HINT = "任务执行失败，请稍后重试或联系管理员";

    private ScheduleTaskFailureMessages() {
    }

    public static String toUserHint(String resultCode, String resultMessage) {
        String raw = resultMessage == null ? "" : resultMessage.trim();
        if ("TOKEN_FAIL".equals(resultCode) || containsStsHint(raw)) {
            return "任务执行失败：数据权限票据换取失败，请稍后重试或联系管理员";
        }
        if ("SKILL_NOT_FOUND".equals(resultCode)) {
            return "任务执行失败：关联技能不存在或已下线";
        }
        if ("CHANNEL".equals(resultCode)) {
            return StringUtils.isNotBlank(raw) ? "任务执行失败：" + raw : "任务执行失败：对话通道不可用";
        }
        if ("DH_CODE_EMPTY".equals(resultCode)) {
            return "任务执行失败：数字人配置缺失";
        }
        if (StringUtils.isNotBlank(raw) && !looksLikeInternal(raw)) {
            return raw.startsWith("任务执行失败") ? raw : "任务执行失败：" + raw;
        }
        return DEFAULT_HINT;
    }

    private static boolean containsStsHint(String raw) {
        if (StringUtils.isBlank(raw)) {
            return false;
        }
        return raw.contains("STS")
                || raw.contains("dataset-token")
                || raw.contains("datasetToken")
                || raw.contains("api-key")
                || raw.contains("X-API-Key");
    }

    private static boolean looksLikeInternal(String raw) {
        return raw.contains("Exception")
                || raw.startsWith("EX:")
                || raw.startsWith("NRE:")
                || raw.startsWith("RE:");
    }
}
