package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import com.nxin.chatbot.digital.enums.UniSphereCrudPositionalBit;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * UniSphere「功能注册」操作项（与 PDP permissions 位值对应）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterOperationItemParam implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 操作项名称，如「查看」「新增」
     */
    private String name;

    /**
     * 操作位序号，从 0 开始
     */
    private Integer positional;

    /**
     * 操作位值，须为 2^positional（1、2、4、8…）
     */
    private Integer positionalValue;

    /**
     * 显示排序
     */
    private Integer displayOrder;

    /**
     * 前置项的合计位值
     */
    private Integer frontValue;

    /**
     * 操作项描述
     */
    private String description;

    /**
     * 等价于 {@code defaultUniSphereCrudOperationItems(List.of(1, 2, 4, 8))}：查看、新增、删除、编辑。
     *
     * @return 新列表副本，可再修改
     */
    public static List<RegisterOperationItemParam> defaultUniSphereCrudOperationItems() {
        return fromUniSphereCrudBits(UniSphereCrudPositionalBit.defaultOrderedValues());
    }

    /**
     * 按预置 CRUD 枚举顺序生成操作项（名称、位序号与位值取自枚举）。
     *
     * @param bits 枚举序列；为 null 或空时返回空列表
     * @return 新列表副本，可再修改
     * @throws IllegalArgumentException 集合中含 null
     */
    public static List<RegisterOperationItemParam> fromUniSphereCrudBits(
        Collection<UniSphereCrudPositionalBit> bits) {
        if (bits == null || bits.isEmpty()) {
            return new ArrayList<>();
        }
        List<RegisterOperationItemParam> list = new ArrayList<>(bits.size());
        int frontAccum = 0;
        int displayOrder = 1;
        for (UniSphereCrudPositionalBit bit : bits) {
            if (bit == null) {
                throw new IllegalArgumentException("操作位枚举集合含 null 元素");
            }
            list.add(builder()
                .name(bit.getDefaultDisplayName())
                .positional(bit.getPositional())
                .positionalValue(bit.getPositionalValue())
                .displayOrder(displayOrder++)
                .frontValue(frontAccum)
                .build());
            frontAccum += bit.getPositionalValue();
        }
        return list;
    }

    /**
     * 按传入的 {@code positionalValue} 顺序生成操作项列表：{@code positional} 由位值推导（须为 2 的幂），
     * {@code displayOrder} 为从 1 起的序号，{@code frontValue} 为此前各项 {@code positionalValue} 之和。
     * <p>位值 1/2/4/8 的名称取自 {@link UniSphereCrudPositionalBit}，其余 2 幂名称为 {@code 操作位_&lt;值&gt;}。</p>
     *
     * @param positionalValues 位值序列，如 {@code [1,2,4,8]}；为 null 或空时返回空列表
     * @return 新列表副本，可再修改
     * @throws IllegalArgumentException 集合中含 null，或存在非正、非 2 幂的位值
     */
    public static List<RegisterOperationItemParam> defaultUniSphereCrudOperationItems(
        Collection<Integer> positionalValues) {
        if (positionalValues == null || positionalValues.isEmpty()) {
            return new ArrayList<>();
        }
        List<RegisterOperationItemParam> list = new ArrayList<>(positionalValues.size());
        int frontAccum = 0;
        int displayOrder = 1;
        for (Integer raw : positionalValues) {
            if (raw == null) {
                throw new IllegalArgumentException("positionalValue 集合含 null 元素");
            }
            int v = raw;
            if (v <= 0 || (v & (v - 1)) != 0) {
                throw new IllegalArgumentException("positionalValue 须为正整数且为 2 的幂: " + v);
            }
            int positional = Integer.numberOfTrailingZeros(v);
            list.add(builder()
                .name(defaultNameForPositionalValue(v))
                .positional(positional)
                .positionalValue(v)
                .displayOrder(displayOrder++)
                .frontValue(frontAccum)
                .build());
            frontAccum += v;
        }
        return list;
    }

    private static String defaultNameForPositionalValue(int positionalValue) {
        return UniSphereCrudPositionalBit.fromPositionalValue(positionalValue)
            .map(UniSphereCrudPositionalBit::getDefaultDisplayName)
            .orElse("操作位_" + positionalValue);
    }
}
