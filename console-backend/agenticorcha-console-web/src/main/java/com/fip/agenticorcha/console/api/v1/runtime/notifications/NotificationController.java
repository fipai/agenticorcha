package com.fip.agenticorcha.console.api.v1.runtime.notifications;

import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipNotificationClient;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * {@code /api/v1/notifications} —— gateway notifications 表的只读视图 + 已读标记。
 *
 * <p>行内容原样透传（含 {@code dataSource}）：演示通知要能被前端认出，
 * 未读数也应该只数真实通知。
 */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('viewer','member','admin','owner')")
public class NotificationController {

    private final FipNotificationClient fipNotificationClient;

    @GetMapping
    public List<Map<String, Object>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "pageSize", defaultValue = "50") int pageSize) {
        return fipNotificationClient.listNotifications(page, Math.min(pageSize, 100));
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("hasAnyRole('member','admin','owner')")
    public Map<String, Object> markRead(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") String id) {
        return fipNotificationClient.markRead(id);
    }

    @PostMapping("/read-all")
    @PreAuthorize("hasAnyRole('member','admin','owner')")
    public Map<String, Object> markAllRead(
            @AuthenticationPrincipal UserPrincipal principal) {
        return fipNotificationClient.markAllRead();
    }
}
