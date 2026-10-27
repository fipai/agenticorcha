package com.fip.agenticorcha.console.api.v1.platform.settings.repo;

import com.fip.agenticorcha.console.api.v1.platform.settings.domain.PlatformSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlatformSettingRepository extends JpaRepository<PlatformSetting, UUID> {
    List<PlatformSetting> findByTenantIdAndCategoryOrderBySettingKeyAsc(String tenantId, String category);
    Optional<PlatformSetting> findByTenantIdAndCategoryAndSettingKey(String tenantId, String category, String settingKey);
}
