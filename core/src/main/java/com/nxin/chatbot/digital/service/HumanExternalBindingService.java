package com.nxin.chatbot.digital.service;


import com.nxin.chatbot.digital.domain.HumanExternalBinding;
import java.util.List;
import java.util.Map;


/**
 * 数字人外部资源绑定（{@code human_external_binding}）封装。
 */

public interface HumanExternalBindingService {


    /**
     * 批量查询多个数字人下某绑定类型的有效行（{@code status=1}），按 human_id、sort、id 升序。
     *
     * @param humanIds    数字人主键集合；{@code null} 或空时返回空列表，不访问库
     * @param bindingType 绑定种类；UniSphere 为 {@link com.nxin.chatbot.common.constants.ConstantsSystem#FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE}（业务上每人仅一行）
     */

    List<HumanExternalBinding> listActiveByHumanIdsAndBindingType(List<Long> humanIds, Byte bindingType);

    /**
     * 批量解析数字人下 UniSphere（{@code binding_type=2}）有效绑定。
     * <p>业务约定每 {@code human_id} 仅一条；若库中历史多行，按 DAO 排序取首条并 {@code putIfAbsent}。</p>
     *
     * @param humanIds 数字人主键集合；{@code null} 或空时返回空 Map
     */
    Map<Long, HumanExternalBinding> mapActiveUniSphereBindingByHumanIds(List<Long> humanIds);
}

