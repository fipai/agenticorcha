package com.fip.agenticorcha.console.api.v1.dashboard.dto;

import java.time.LocalDate;

/**
 * 每日一个桶的调用次数 —— 业务分析页 30 日曲线的元素。
 *
 * <p>与 {@link TimeBucket} 分开：{@code TimeBucket} 的语义是 token 用量
 * （毫秒时间戳切桶），本记录的语义是「调用次数」（自然日切桶），
 * 两者不可互换。
 */
public record DailyCount(
        LocalDate date,
        long count
) {
}
