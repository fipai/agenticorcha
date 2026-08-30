package com.nxin.chatbot.digital.enums;

import java.util.List;
import java.util.Optional;

import lombok.Getter;

/**
 * UniSphere 功能注册常用 CRUD 四类权限位（{@code positionalValue} 为 2 的幂，与 PDP 位运算一致）。
 */
@Getter
public enum UniSphereCrudPositionalBit {

    /** 查看 */
    VIEW(1, "查看"),
    /** 新增 */
    CREATE(2, "新增"),
    /** 删除 */
    DELETE(4, "删除"),
    /** 编辑 */
    EDIT(8, "编辑");

    private final int positionalValue;
    private final String defaultDisplayName;

    UniSphereCrudPositionalBit(int positionalValue, String defaultDisplayName) {
        this.positionalValue = positionalValue;
        this.defaultDisplayName = defaultDisplayName;
    }

    /**
     * 与 {@code positionalValue} 对应的 {@code positional}（从 0 起的位序号）。
     */
    public int getPositional() {
        return Integer.numberOfTrailingZeros(positionalValue);
    }

    /**
     * 历史约定顺序：查看 → 新增 → 删除 → 编辑（等价于原 {@code List.of(1, 2, 4, 8)}）。
     */
    public static List<UniSphereCrudPositionalBit> defaultOrderedValues() {
        return List.of(VIEW, CREATE, DELETE, EDIT);
    }

    /**
     * 按位值解析为预置枚举；非 1/2/4/8 时为空（其它 2 幂由调用方自定义名称）。
     */
    public static Optional<UniSphereCrudPositionalBit> fromPositionalValue(int positionalValue) {
        for (UniSphereCrudPositionalBit e : values()) {
            if (e.positionalValue == positionalValue) {
                return Optional.of(e);
            }
        }
        return Optional.empty();
    }
}
