package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.DigitalHuman;
import java.io.Serial;
import java.io.Serializable;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 数字人与 UniSphere {@code external_id}（{@code human_external_binding}，{@code binding_type=2}）相关投影。
 *
 * <p>业务约定：同一数字人下该类型仅一条有效绑定。</p>
 *
 * <ul>
 *   <li>本类：管理端列表批量查询时的扁平行</li>
 *   <li>{@link AffHuman}：门户附属数字人 + 该条绑定的 {@code external_id}</li>
 * </ul>
 */
@Data
public class HumanUniSphereExternalRow implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数字人主键
     */
    private Long humanId;

    /**
     * UniSphere external_id（该数字人 {@code binding_type=2} 唯一绑定）
     */
    private String uniSphereExternalId;

    /**
     * 门户：附属数字人 + 其 UniSphere 绑定 {@code external_id}（与 {@link DigitalHuman} 序列化一致）。
     */
    @Data
    @ToString(callSuper = true)
    @EqualsAndHashCode(callSuper = true)
    public static class AffHuman extends DigitalHuman implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * {@code human_external_binding.external_id}，每人 {@code binding_type=2} 至多一行
         */
        private String uniSphereExternalId;
    }
}
