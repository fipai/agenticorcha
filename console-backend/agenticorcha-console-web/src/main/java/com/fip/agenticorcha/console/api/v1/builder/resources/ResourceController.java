package com.fip.agenticorcha.console.api.v1.builder.resources;

import com.fip.agenticorcha.console.integration.fip.FipResourceClient;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * {@code GET /api/v1/resources} —— 资源表(kb / ds / metric)的只读视图。
 *
 * <p>Console 的 {@code /api/v1/knowledge} 与 {@code /api/v1/datasets} 是同一张表的
 * 两个窄视图;工具页要的是「全部资源」这一面,所以单独开一个端点,
 * 原样透传 gateway 的行(行内已带 {@code dataSource})。
 */
@RestController
@RequestMapping("/api/v1/resources")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class ResourceController {

    private final FipResourceClient fipResourceClient;

    @GetMapping
    public List<Map<String, Object>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "type", defaultValue = "kb") String type,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return fipResourceClient.listResources(type, page, Math.min(pageSize, 100));
    }
}
