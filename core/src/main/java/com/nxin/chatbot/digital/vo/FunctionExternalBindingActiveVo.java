package com.nxin.chatbot.digital.vo;

import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import java.io.Serial;
import java.io.Serializable;
import lombok.Data;

/**
 * 有效外部绑定 + {@code function_detail} 侧扩展字段（如 icon、english_name、是否场级技能），供按 externalId 批量反查等场景一次联查带出。
 */
@Data
public class FunctionExternalBindingActiveVo implements Serializable {

    /** 有效绑定行（与 function_external_binding 一致） */
    private FunctionExternalBinding binding;

    /** {@code function_detail.icon}，无主档或左联未命中时为 null */
    private String icon;

    /** {@code function_detail.english_name}，无主档或左联未命中时为 null */
    private String englishName;

    /**
     * {@code function_detail.is_farm_function}（是否场级技能）；联查未命中或历史缓存无该字段时为 null。
     */
    private Boolean isFarmFunction;

    /**
     * {@code function_detail.state}（生命周期）；联查未命中或历史缓存无该字段时为 null（视为旧缓存需回源）。
     */
    private Integer state;

    /**
     * {@code function_detail.version_type}；联查未命中或历史缓存无该字段时为 null。
     */
    private Integer versionType;

    @Serial
    private static final long serialVersionUID = 1L;

    public static FunctionExternalBindingActiveVo of(FunctionExternalBinding binding, String icon) {
        FunctionExternalBindingActiveVo vo = new FunctionExternalBindingActiveVo();
        vo.setBinding(binding);
        vo.setIcon(icon);
        return vo;
    }
}
