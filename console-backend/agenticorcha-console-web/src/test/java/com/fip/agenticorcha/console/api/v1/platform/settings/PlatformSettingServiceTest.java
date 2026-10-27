package com.fip.agenticorcha.console.api.v1.platform.settings;

import com.fip.agenticorcha.console.api.v1.platform.settings.dto.PlatformSettingDto;
import com.fip.agenticorcha.console.api.v1.platform.settings.repo.PlatformSettingRepository;
import com.fip.agenticorcha.console.api.v1.platform.settings.service.PlatformSettingService;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlatformSettingServiceTest {
    @Mock PlatformSettingRepository repository;

    @Test
    void savesSettingsForTheCurrentTenant() {
        when(repository.findByTenantIdAndCategoryAndSettingKey("default-tenant", "integrations", "datacognis"))
                .thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var result = new PlatformSettingService(repository).save(
                UserPrincipal.mock("admin"), "integrations",
                java.util.List.of(new PlatformSettingDto("datacognis", true, "https://data", null)));

        assertEquals("datacognis", result.get(0).key());
        assertEquals(true, result.get(0).enabled());
    }
}
