package com.fip.agenticorcha.console.api.v1.platform.settings.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record UpdatePlatformSettingsRequest(
        @NotEmpty List<@Valid PlatformSettingDto> items
) {}
