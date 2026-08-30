package com.nxin.agenticorcha.console.api.v1.builder.channels;

import com.nxin.agenticorcha.console.api.v1.builder.channels.dto.ChannelDto;
import com.nxin.agenticorcha.console.api.v1.builder.channels.dto.CreateChannelRequest;
import com.nxin.agenticorcha.console.api.v1.builder.channels.service.ChannelService;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 3 builder-channels surface.
 */
@RestController
@RequestMapping("/api/v1/channels")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('member','admin','owner')")
public class ChannelController {

    private final ChannelService channelService;

    @GetMapping
    public PageResponse<ChannelDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid PageRequest pageReq) {
        return channelService.list(principal, pageReq);
    }

    @GetMapping("/{id}")
    public ChannelDto get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return channelService.get(principal, id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ChannelDto create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateChannelRequest req) {
        return channelService.create(principal, req);
    }
}
