package com.nxin.chatbot.channel.znt.controller;

import com.nxin.chatbot.channel.znt.config.ZntChannelProperties;
import com.nxin.chatbot.channel.znt.domain.ZntProactivePushRequest;
import com.nxin.chatbot.channel.znt.service.ZntChannelPushService;
import com.nxin.chatbot.common.utils.StringUtils;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Slf4j
public class ZntChannelPushController {

    @Resource
    private ZntChannelPushService zntChannelPushService;
    @Resource
    private ZntChannelProperties zntChannelProperties;

    @PostMapping({
            "/api/portal/channel/znt/v1/push/proactive",
            "/api/channel/znt/v1/push/proactive",
    })
    public SysResult<?> pushProactive(
            HttpServletRequest request,
            @RequestBody ZntProactivePushRequest body
    ) {
        if (!authorize(request)) {
            return SysResult.fail("unauthorized");
        }
        try {
            return SysResult.success(zntChannelPushService.pushProactive(body));
        } catch (IllegalArgumentException ex) {
            return SysResult.fail(ex.getMessage());
        } catch (IllegalStateException ex) {
            return SysResult.fail(ex.getMessage());
        } catch (RuntimeException ex) {
            log.error("[znt-push] proactive failed", ex);
            return SysResult.fail("push failed: " + ex.getMessage());
        }
    }

    private boolean authorize(HttpServletRequest request) {
        String configured = zntChannelProperties.getPush().getToken();
        if (StringUtils.isEmpty(configured)) {
            log.warn("[znt-push] push token not configured, rejecting request");
            return false;
        }
        String header = request.getHeader("Authorization");
        if (StringUtils.isEmpty(header)) {
            return false;
        }
        String trimmed = header.trim();
        if (trimmed.regionMatches(true, 0, "Bearer ", 0, 7)) {
            trimmed = trimmed.substring(7).trim();
        }
        return configured.equals(trimmed);
    }
}
