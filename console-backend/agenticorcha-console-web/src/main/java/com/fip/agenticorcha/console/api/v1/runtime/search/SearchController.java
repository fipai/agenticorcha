package com.fip.agenticorcha.console.api.v1.runtime.search;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipSearchClient;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * {@code GET /api/v1/search} —— 全局搜索（智能体 / 技能 / 资源 / 任务）。
 *
 * <p>结果原样透传，gateway 侧的 {@code dataSource} 标记因此能到前端 ——
 * 演示资产要在搜索结果里也打着标记。
 */
@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class SearchController {

    private final FipSearchClient fipSearchClient;

    @GetMapping
    public Map<String, Object> search(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "q") String q,
            @RequestParam(name = "kind", defaultValue = "all") String kind,
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return fipSearchClient.search(q, kind, Math.min(Math.max(limit, 1), 100));
    }
}
