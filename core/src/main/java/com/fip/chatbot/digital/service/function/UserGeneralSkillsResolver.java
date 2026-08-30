package com.nxin.chatbot.digital.service.function;

import com.nxin.chatbot.digital.domain.function.FunctionSkillMetaInfo;
import java.util.List;
import java.util.Map;

/**
 * 用户可下发 general skills 的权限解析与结果组装（与 {@code Zxh2Channel#resolveUserGeneralSkillsInfo} 同源）。
 */
public interface UserGeneralSkillsResolver {

    /**
     * 标准版且 {@code skill_md_description} 非空；key 为 {@code english_name}，value 为 {@code skill_md_description}。
     * 权限每次实时解析；描述行按 functionId 独立缓存（{@code process_desc} 变更时失效）。
     *
     * @param enterpriseId 企业 id；企业功能树模式下不可为 null
     * @param humanId 当前数字人 id；非空时并入 digital_function 绑定技能（同 human/info）
     */
    Map<String, String> resolveDescriptionMap(Long userId, Long groupId, Long enterpriseId, Long humanId,
        Boolean isFarm);
}
