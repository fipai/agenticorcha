package com.nxin.common.constants;

import com.ctrip.framework.apollo.ConfigService;

import java.util.Locale;

/**
 * 运行时服务标识（双轨兼容）：
 * <ul>
 *   <li>legacy: 仅使用历史标识（agenticorcha-console-service）</li>
 *   <li>dual: 对外调用使用历史标识，展示名使用新标识</li>
 *   <li>modern: 仅使用新标识</li>
 * </ul>
 */
public final class RuntimeIdentity {

    private static final String MODE = ConfigService.getAppConfig()
            .getProperty("agenticorcha.identity.mode", "modern")
            .toLowerCase(Locale.ROOT);

    private static final String LEGACY_NAME = ConfigService.getAppConfig()
            .getProperty("agenticorcha.identity.legacy-name", "agenticorcha-console-service");

    private static final String MODERN_NAME = ConfigService.getAppConfig()
            .getProperty("agenticorcha.identity.modern-name", "agenticorcha-console-service");

    private RuntimeIdentity() {
    }

    public static String mode() {
        return MODE;
    }

    /**
     * 对外调用使用的来源标识（open_req_src/source_system 等）。
     */
    public static String outboundName() {
        if ("modern".equals(MODE)) {
            return MODERN_NAME;
        }
        return LEGACY_NAME;
    }

    /**
     * 展示与日志优先使用的新标识。
     */
    public static String displayName() {
        if ("legacy".equals(MODE)) {
            return LEGACY_NAME;
        }
        return MODERN_NAME;
    }

    public static String legacyName() {
        return LEGACY_NAME;
    }

    public static String modernName() {
        return MODERN_NAME;
    }
}

