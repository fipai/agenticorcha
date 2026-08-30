package com.nxin.chatbot.llm.openclaw.support;

import com.nxin.chatbot.common.utils.Sha256Utils;
import java.time.Instant;
import java.util.Date;
import org.apache.commons.lang3.StringUtils;

/**
 * process_desc SHA-256 与来源更新时间快照。
 */
public final class ProcessDescSha256Support {

    /** 与 user_openclaw_skill_deploy.last_source_updated_at 默认值对齐的 epoch */
    private static final Date EPOCH;

    static {
        EPOCH = Date.from(Instant.parse("1970-01-01T00:00:00.000Z"));
    }

    private ProcessDescSha256Support() {
    }

    /**
     * 对 process_desc 原文计算 SHA-256（十六进制小写）。
     */
    public static String sha256Hex(String processDesc) {
        if (processDesc == null) {
            return Sha256Utils.getSha256StrJava("");
        }
        return Sha256Utils.getSha256StrJava(processDesc);
    }

    /**
     * max(detail.update_time, property.update_time)；两侧均为 null 时返回 epoch。
     */
    public static Date resolveSourceUpdatedAt(Date detailUpdateTime, Date propertyUpdateTime) {
        if (detailUpdateTime == null && propertyUpdateTime == null) {
            return EPOCH;
        }
        if (detailUpdateTime == null) {
            return propertyUpdateTime;
        }
        if (propertyUpdateTime == null) {
            return detailUpdateTime;
        }
        return detailUpdateTime.after(propertyUpdateTime) ? detailUpdateTime : propertyUpdateTime;
    }

    /** 来源时间游标默认值（与库表 epoch 对齐） */
    public static Date epochSourceUpdatedAt() {
        return EPOCH;
    }

    /**
     * 快筛：来源侧时间未晚于已记录快照则视为无变更（仍须 sha256 终审）。
     */
    public static boolean isSourceNotAdvanced(Date sourceUpdatedAt, Date lastSourceUpdatedAt) {
        Date cursor = lastSourceUpdatedAt != null ? lastSourceUpdatedAt : EPOCH;
        Date source = sourceUpdatedAt != null ? sourceUpdatedAt : EPOCH;
        return !source.after(cursor);
    }

    /** trim english_name，空则返回空串 */
    public static String normalizeSkillName(String englishName) {
        return StringUtils.trimToEmpty(englishName);
    }
}
