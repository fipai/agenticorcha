package com.fip.agenticorcha.console.api.v1.platform.settings.dto;

public record PlatformSettingDto(
        String key,
        boolean enabled,
        String endpoint,
        String target
) {}
