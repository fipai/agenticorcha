package com.nxin.chatbot.llm.fastchannel.support;

import com.nxin.chatbot.common.constants.ConstantsSystem;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.chatbot.digital.dao.FunctionDetailDao;
import com.nxin.chatbot.digital.dao.FunctionExternalBindingDao;
import com.nxin.chatbot.digital.domain.function.FunctionDetail;
import com.nxin.chatbot.digital.domain.function.FunctionExternalBinding;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Optional;

/**
 * 快速通道 @技能解析：{@code atSkillId} → {@code function_external_binding}（binding_type=2）→
 * {@code skills} 取值 {@code perm-{external_id}}。
 */
@Component
@Slf4j
public class FastChannelSkillResolver {

    public static final String PERM_SKILL_PREFIX = "perm-";

    @Resource
    private FunctionDetailDao functionDetailDao;
    @Resource
    private FunctionExternalBindingDao functionExternalBindingDao;

    /**
     * @param atSkillId {@code msgInput.atSkillId}
     * @return {@code perm-{external_id}}；技能不存在或未绑定新权限中心功能 id 时 empty
     */
    public Optional<String> resolveSkillParamByAtSkillId(String atSkillId) {
        if (StringUtils.isEmpty(atSkillId)) {
            return Optional.empty();
        }
        long functionId;
        try {
            functionId = Long.parseLong(atSkillId.trim());
        } catch (NumberFormatException ex) {
            log.warn("[fastchannel] atSkillId 非法: {}", atSkillId);
            return Optional.empty();
        }
        FunctionDetail detail = functionDetailDao.selectByPrimaryKey(functionId);
        if (detail == null) {
            log.warn("[fastchannel] atSkillId 对应技能不存在: {}", functionId);
            return Optional.empty();
        }
        if (detail.getState() != null && detail.getState() == -1) {
            log.warn("[fastchannel] atSkillId 对应技能已删除: {}", functionId);
            return Optional.empty();
        }
        String externalId = resolvePermissionCenterExternalId(functionId);
        if (StringUtils.isEmpty(externalId)) {
            log.info("[fastchannel] 技能 {} 未绑定 binding_type=2 external_id，不下发 skills", functionId);
            return Optional.empty();
        }
        return Optional.of(formatPermSkill(externalId));
    }

    /**
     * 新权限中心功能 id：{@code function_external_binding.binding_type=2} 的 {@code external_id}。
     */
    static String formatPermSkill(String externalId) {
        if (externalId == null || externalId.isBlank()) {
            return null;
        }
        String trimmed = externalId.trim();
        if (trimmed.startsWith(PERM_SKILL_PREFIX)) {
            return trimmed;
        }
        return PERM_SKILL_PREFIX + trimmed;
    }

    private String resolvePermissionCenterExternalId(long functionId) {
        List<FunctionExternalBinding> bindings = functionExternalBindingDao.selectActiveListByFunctionIdAndBindingType(
                functionId, ConstantsSystem.FUNCTION_EXTERNAL_BINDING_TYPE_UNISPHERE);
        if (CollectionUtils.isEmpty(bindings)) {
            return null;
        }
        for (FunctionExternalBinding binding : bindings) {
            if (binding != null && StringUtils.isNotEmpty(binding.getExternalId())) {
                return binding.getExternalId().trim();
            }
        }
        return null;
    }
}
