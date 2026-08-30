package com.nxin.chatbot.enterprise.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 企业端兼容兜底：将未细分的 /api/ent/v1/** 转发到 /api/manage/v1/**。
 */
@Controller
@RequestMapping("/api/ent/v1")
public class EnterpriseManageCompatController {

    private static final String ENT_PREFIX = "/api/ent/v1";
    private static final String MANAGE_PREFIX = "/api/manage/v1";

    @RequestMapping({"", "/", "/**"})
    public String forwardToManage(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String fullEntPrefix = contextPath + ENT_PREFIX;
        String suffix = requestUri.startsWith(fullEntPrefix)
                ? requestUri.substring(fullEntPrefix.length())
                : requestUri;

        if (suffix.isEmpty()) {
            suffix = "/";
        }

        return "forward:" + MANAGE_PREFIX + suffix;
    }
}
