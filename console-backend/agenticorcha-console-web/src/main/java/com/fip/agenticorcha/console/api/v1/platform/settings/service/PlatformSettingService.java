package com.fip.agenticorcha.console.api.v1.platform.settings.service;

import com.fip.agenticorcha.console.api.v1.platform.settings.domain.PlatformSetting;
import com.fip.agenticorcha.console.api.v1.platform.settings.dto.PlatformSettingDto;
import com.fip.agenticorcha.console.api.v1.platform.settings.repo.PlatformSettingRepository;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;

import java.util.List;

@Service
@RequiredArgsConstructor
@ConditionalOnBean(PlatformSettingRepository.class)
public class PlatformSettingService {
    private final PlatformSettingRepository repository;

    public List<PlatformSettingDto> list(UserPrincipal principal, String category) {
        String tenantId = tenant(principal);
        String normalizedCategory = normalizeCategory(category);
        return repository.findByTenantIdAndCategoryOrderBySettingKeyAsc(tenantId, normalizedCategory)
                .stream().map(this::toDto).toList();
    }

    @Transactional
    public List<PlatformSettingDto> save(UserPrincipal principal, String category, List<PlatformSettingDto> items) {
        String tenantId = tenant(principal);
        String normalizedCategory = normalizeCategory(category);
        return items.stream().map(item -> {
            if (item == null || item.key() == null || item.key().isBlank()) {
                throw new BizException(ErrorCode.VALIDATION_ERROR, "setting key is required");
            }
            PlatformSetting setting = repository.findByTenantIdAndCategoryAndSettingKey(
                            tenantId, normalizedCategory, item.key().trim())
                    .orElseGet(PlatformSetting::new);
            setting.setTenantId(tenantId);
            setting.setCategory(normalizedCategory);
            setting.setSettingKey(item.key().trim());
            setting.setEnabled(item.enabled());
            setting.setEndpoint(item.endpoint());
            setting.setTarget(item.target());
            return toDto(repository.save(setting));
        }).toList();
    }

    private static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "category is required");
        }
        String value = category.trim().toLowerCase();
        if (!value.equals("integrations") && !value.equals("notifications")) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "unsupported settings category");
        }
        return value;
    }

    private static String tenant(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null || principal.tenantId().isBlank()) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        return principal.tenantId();
    }

    private PlatformSettingDto toDto(PlatformSetting setting) {
        return new PlatformSettingDto(setting.getSettingKey(), setting.isEnabled(), setting.getEndpoint(), setting.getTarget());
    }
}
