package com.fip.agenticorcha.console.common.datasource;

/**
 * 指标的数据来源标记。
 *
 * <p>字段为 {@code null} 一律表示「未接入」——没有数据源、或上游不可用，
 * 前端渲染成「—」并附说明，绝不写 0 冒充真实值。
 *
 * <ul>
 *   <li>{@link #REAL} — 来自真实业务记录。</li>
 *   <li>{@link #UNAVAILABLE} — 上游此刻不可用（降级），数值不代表业务事实。</li>
 *   <li>{@link #DEMO} — 平台内置演示数据，不代表真实业务记录。</li>
 * </ul>
 */
public enum DataSource {

    /** 真实业务数据。 */
    REAL,

    /** 上游不可用，本次返回的是降级值。 */
    UNAVAILABLE,

    /** 平台内置演示数据。 */
    DEMO
}
