package com.nxin.chatbot.digital.domain.function;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import lombok.Data;

/**
 * 功能外部绑定批量保存参数（与 {@link FunctionSkillParam} 用法类似：整类型覆盖排序）
 */
@Data
public class FunctionExternalBindingParam implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long functionId;

    /**
     * 为空时默认 {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_DATASET}
     */
    private Byte bindingType;

    private List<FunctionExternalBinding> bindingList;

    /**
     * 可选：与表单「资源绑定」一致；传入时会在写绑定前更新主档 {@code resource_bind_type} 并级联清理不相容绑定。
     */
    private Integer resourceBindType;
}
