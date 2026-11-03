package com.fip.agenticorcha.console.api.v1.runtime.sessions;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipSessionClient;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * {@code GET /api/v1/sessions} —— 会话列表(gateway DB 优先 + checkpointer 兜底)。
 *
 * <p>行内容原样透传,gateway 侧的 {@code dataSource} 标记因此能到达前端 ——
 * seed 出来的演示会话要能被前端认出,而不是混在真实会话里。
 *
 * <p>返回 {@code {items,total,page,page_size}}:前端的「总会话」要的是全量数字,
 * 拿当前页条数冒充是假的。
 */
@RestController
@RequestMapping("/api/v1/sessions")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class SessionController {

    private final FipSessionClient fipSessionClient;

    @GetMapping
    public Map<String, Object> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
        return fipSessionClient.listSessions(page, Math.min(pageSize, 100));
    }
}
