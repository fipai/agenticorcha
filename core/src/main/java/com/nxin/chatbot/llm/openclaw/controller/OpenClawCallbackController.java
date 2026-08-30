package com.nxin.chatbot.llm.openclaw.controller;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.chatbot.common.utils.IpUtils;
import com.nxin.chatbot.llm.openclaw.config.OpenClawCallbackSecurityConfig;
import com.nxin.chatbot.llm.openclaw.service.OpenClawCallbackService;
import com.nxin.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/openclaw/v1", "/api/portal/v1"})
@Slf4j
public class OpenClawCallbackController {
    @Resource
    private OpenClawCallbackSecurityConfig callbackSecurityConfig;
    @Resource
    private OpenClawCallbackService openClawCallbackService;

    @PostMapping("/gateway/callback")
    public SysResult<?> gatewayCallback(HttpServletRequest request, @RequestBody JSONObject body) {
        String ip = IpUtils.getIpAddr(request);
//        if (!callbackSecurityConfig.isAllowed(ip)) {
//            log.warn("[openclaw] 回调IP不在白名单, ip={}, body={}", ip, body);
//            return SysResult.fail("ip not allowed");
//        }
        log.info("[openclaw] 接收回调: ip={}, taskId={}, userId={}", ip, body.getString("task_id"), body.getString("user_id"));
        openClawCallbackService.processCallback(body);
        return SysResult.success("ok");
    }
}

