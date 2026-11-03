package com.fip.agenticorcha.console.api.v1.runtime.eval;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipEvalClient;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * {@code /api/v1/eval/runs} —— eval harness 的运行记录。
 *
 * <p>评分器本身是 gateway 侧的关键词包含率近似(不是真 LLM judge),
 * 所以前端必须如实说明这一点,不能把 passRate 当成真实效果指标。
 */
@RestController
@RequestMapping("/api/v1/eval/runs")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class EvalController {

    private final FipEvalClient fipEvalClient;

    @GetMapping
    public Map<String, Object> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "limit", defaultValue = "50") int limit) {
        return fipEvalClient.listEvalRuns(Math.min(limit, 500));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('admin','owner')")
    public Map<String, Object> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, Object> body) {
        return fipEvalClient.createEvalRun(body);
    }
}
