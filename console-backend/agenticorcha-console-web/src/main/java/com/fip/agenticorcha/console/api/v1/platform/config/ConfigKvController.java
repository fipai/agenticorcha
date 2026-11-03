package com.fip.agenticorcha.console.api.v1.platform.config;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipConfigKvClient;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * {@code /api/v1/config/kv} —— 平台级 KV 配置(feature flags / 阈值 / 灰度 / 凭证)。
 *
 * <p>写操作必须带 {@code X-Internal-Token},而 SPA 拿不到这个 token ——
 * 所以这一面只能由 Console 后端代理,不能由前端直连 gateway。
 */
@RestController
@RequestMapping("/api/v1/config/kv")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class ConfigKvController {

    private final FipConfigKvClient fipConfigKvClient;

    @GetMapping
    public Map<String, Object> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "category", required = false) String category,
            @RequestParam(name = "keyword", required = false) String keyword) {
        return fipConfigKvClient.list(category, keyword);
    }

    @GetMapping("/{key}")
    public Map<String, Object> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("key") String key) {
        return fipConfigKvClient.get(key);
    }

    @PutMapping("/{key}")
    public Map<String, Object> upsert(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("key") String key,
            @RequestBody Map<String, Object> body) {
        // updatedBy 取真实登录人 —— 前端传的可能是写死的 "admin",
        // 审计留痕记的不是实际操作人等于没有留痕
        Map<String, Object> payload = new java.util.LinkedHashMap<>(body);
        if (principal != null && principal.username() != null && !principal.username().isBlank()) {
            payload.put("updatedBy", principal.username());
        }
        return fipConfigKvClient.upsert(key, payload);
    }

    @DeleteMapping("/{key}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("key") String key) {
        fipConfigKvClient.delete(key);
        return ResponseEntity.noContent().build();
    }
}
