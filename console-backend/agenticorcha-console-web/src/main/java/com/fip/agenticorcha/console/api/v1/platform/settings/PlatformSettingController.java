package com.fip.agenticorcha.console.api.v1.platform.settings;

import com.fip.agenticorcha.console.api.v1.platform.settings.dto.PlatformSettingDto;
import com.fip.agenticorcha.console.api.v1.platform.settings.dto.UpdatePlatformSettingsRequest;
import com.fip.agenticorcha.console.api.v1.platform.settings.service.PlatformSettingService;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/platform/settings")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class PlatformSettingController {
    private final PlatformSettingService service;

    @GetMapping
    public List<PlatformSettingDto> list(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam String category) {
        return service.list(principal, category);
    }

    @PutMapping
    @PreAuthorize("hasAnyRole('member','admin','owner')")
    public List<PlatformSettingDto> save(@AuthenticationPrincipal UserPrincipal principal,
                                         @RequestParam String category,
                                         @Valid @RequestBody UpdatePlatformSettingsRequest request) {
        return service.save(principal, category, request.items());
    }
}
