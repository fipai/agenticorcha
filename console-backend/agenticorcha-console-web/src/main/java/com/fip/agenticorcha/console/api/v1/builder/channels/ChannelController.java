package com.fip.agenticorcha.console.api.v1.builder.channels;

import com.fip.agenticorcha.console.api.v1.builder.channels.dto.ChannelDto;
import com.fip.agenticorcha.console.api.v1.builder.channels.dto.CreateChannelRequest;
import com.fip.agenticorcha.console.api.v1.builder.channels.service.ChannelService;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase P2-A.2 — Console channels surface, backed by the unified gateway via
 * {@link ChannelService}.
 */
@RestController
@RequestMapping("/api/v1/channels")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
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

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ChannelDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id,
            @Valid @RequestBody CreateChannelRequest req) {
        return channelService.update(principal, id, req);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        channelService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/check")
    @PreAuthorize("hasAnyRole('admin','owner')")
    public ChannelDto check(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return channelService.check(principal, id);
    }
}
