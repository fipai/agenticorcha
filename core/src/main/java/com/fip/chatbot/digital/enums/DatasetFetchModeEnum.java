package com.nxin.chatbot.digital.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Optional;

/**
 * {@code function_detail.dataset_fetch_mode}：1 原接口(数据集) / 2 DataHub。
 */
@Getter
@RequiredArgsConstructor
public enum DatasetFetchModeEnum {

    LEGACY(1),
    DATAHUB(2);

    private final int code;

    /**
     * 与库表、入参解析一致：null 或非法数值按「原接口」。
     */
    public static DatasetFetchModeEnum resolve(Integer raw) {
        if (raw == null) {
            return LEGACY;
        }
        return switch (raw) {
            case 2 -> DATAHUB;
            default -> LEGACY;
        };
    }

    public static int resolveCode(Integer raw) {
        return resolve(raw).getCode();
    }

    /**
     * 更新时校验：入参携带的取数方式须与库中一致（创建后不可改）。
     */
    public static Optional<String> validateImmutableOnUpdate(Integer requestMode, Integer existingMode) {
        if (requestMode == null) {
            return Optional.empty();
        }
        if (resolveCode(requestMode) != resolveCode(existingMode)) {
            return Optional.of("数据集取数方式创建后不可修改");
        }
        return Optional.empty();
    }

    /**
     * 门户 save：新建读入参，编辑读库中主档（创建后不可改）。
     */
    public static int resolveForPortalSave(boolean isNew, Integer requestMode, Integer existingMode) {
        if (isNew) {
            return resolveCode(requestMode);
        }
        return resolveCode(existingMode);
    }

    /**
     * save 时有效取数方式：入参优先，否则沿用库中值，最后默认原接口（仅新建落库时使用）。
     */
    public static int resolveFetchModeForSave(Integer requestMode, Integer existingMode) {
        if (requestMode != null) {
            return resolveCode(requestMode);
        }
        if (existingMode != null) {
            return existingMode;
        }
        return LEGACY.getCode();
    }

    /**
     * save 入参校验：null 表示未携带；非 null 时须为 1 或 2。
     */
    public static Optional<String> validateForSave(Integer raw) {
        if (raw == null) {
            return Optional.empty();
        }
        if (raw == LEGACY.code || raw == DATAHUB.code) {
            return Optional.empty();
        }
        return Optional.of("数据集取数方式无效");
    }
}
