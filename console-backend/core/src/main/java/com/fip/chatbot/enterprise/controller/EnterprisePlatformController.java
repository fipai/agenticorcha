package com.fip.chatbot.enterprise.controller;

import com.fip.chatbot.common.usercenter.UserArchive;
import com.fip.chatbot.common.user.UserService;
import com.fip.chatbot.enterprise.service.EnterprisePlatformAuditService;
import com.fip.chatbot.enterprise.support.EnterpriseOrgContext;
import com.fip.chatbot.enterprise.support.EnterpriseMenuPermissionSupport;
import com.fip.chatbot.system.service.QlwApiService;
import com.fip.common.entity.SysResult;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * AgenticOrcha 企业端平台域接口（用户/租户/权限/审计）
 * 说明：当前先收敛为企业端统一前缀与标准响应结构，后续可逐步接入真实权限中心数据源。
 */
@RestController
@RequestMapping("/api/ent/v1/platform")
public class EnterprisePlatformController extends EnterpriseBaseController {

    @Resource
    private UserService userService;
    @Resource
    private QlwApiService qlwApiService;
    @Resource
    private EnterprisePlatformAuditService enterprisePlatformAuditService;

    private static final List<String> PLATFORM_PERMISSIONS = List.of(
        EnterpriseMenuPermissionSupport.PERM_AGENT,
        EnterpriseMenuPermissionSupport.PERM_MODEL,
        EnterpriseMenuPermissionSupport.PERM_SKILL,
        EnterpriseMenuPermissionSupport.PERM_TOOL,
        EnterpriseMenuPermissionSupport.PERM_KNOWLEDGE,
        EnterpriseMenuPermissionSupport.PERM_STATISTICS,
        EnterpriseMenuPermissionSupport.PERM_MCP
    );

    @PostMapping("/users/list")
    public SysResult<?> usersList(HttpServletRequest request, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = body == null ? new HashMap<>() : body;
        EnterpriseOrgContext org = requireOrgContext(request, params);
        Long boId = requireLoginBoId(request);

        UserArchive userArchive = userService.getUserInfo(boId);
        String displayName = userService.getName(userArchive);
        if (displayName == null || displayName.isBlank()) {
            displayName = "当前登录用户";
        }
        List<Map<String, Object>> list = List.of(row(
            "id", "u-" + boId,
            "boId", boId,
            "name", displayName,
            "avatar", userService.getImage(userArchive),
            "role", "owner",
            "status", "enabled"
        ));
        enterprisePlatformAuditService.recordAction(org, boId, "platform.users.list", "success", Map.of("size", list.size()));
        return SysResult.success(page(list, list.size(), org));
    }

    @PostMapping("/tenants/list")
    public SysResult<?> tenantsList(HttpServletRequest request, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = body == null ? new HashMap<>() : body;
        EnterpriseOrgContext org = requireOrgContext(request, params);
        Long boId = requireLoginBoId(request);

        List<Map<String, Object>> list = new ArrayList<>();
        try {
            SysResult<?> qlwResult = qlwApiService.getQlwCompanyListByUserId(boId);
            Object data = qlwResult == null ? null : qlwResult.getData();
            if (data instanceof List<?> dataList) {
                for (Object item : dataList) {
                    if (item instanceof Map<?, ?> map) {
                        list.add(normalizeTenantRow(map));
                    }
                }
            } else if (data instanceof Map<?, ?> map) {
                list.add(normalizeTenantRow(map));
            }
        } catch (Exception ignore) {
            // fallback below
        }

        if (list.isEmpty()) {
            list.add(row(
                "id", "t-" + org.enterpriseId(),
                "name", "Enterprise-" + org.enterpriseId(),
                "groupId", org.groupId(),
                "status", "active"
            ));
        }

        enterprisePlatformAuditService.recordAction(org, boId, "platform.tenants.list", "success", Map.of("size", list.size()));
        return SysResult.success(page(list, list.size(), org));
    }

    @PostMapping("/permissions/list")
    public SysResult<?> permissionsList(HttpServletRequest request, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = body == null ? new HashMap<>() : body;
        EnterpriseOrgContext org = requireOrgContext(request, params);
        Long boId = requireLoginBoId(request);

        List<Map<String, Object>> list = new ArrayList<>();
        for (String permission : PLATFORM_PERMISSIONS) {
            boolean granted;
            try {
                requirePermi(boId, org, permission);
                granted = true;
            } catch (Exception ex) {
                granted = false;
            }
            list.add(row(
                "code", permission,
                "name", permission,
                "scope", "enterprise",
                "granted", granted
            ));
        }
        enterprisePlatformAuditService.recordAction(org, boId, "platform.permissions.list", "success", Map.of("size", list.size()));
        return SysResult.success(page(list, list.size(), org));
    }

    @PostMapping("/audit/list")
    public SysResult<?> auditList(HttpServletRequest request, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = body == null ? new HashMap<>() : body;
        EnterpriseOrgContext org = requireOrgContext(request, params);
        Long boId = requireLoginBoId(request);
        int pageNum = toInt(params.get("pageNum"), 1);
        int pageSize = toInt(params.get("pageSize"), 20);
        enterprisePlatformAuditService.recordAction(org, boId, "platform.audit.list", "success", Map.of("pageNum", pageNum, "pageSize", pageSize));
        Map<String, Object> page = enterprisePlatformAuditService.list(org, pageNum, pageSize);
        page.put("enterpriseId", org.enterpriseId());
        page.put("groupId", org.groupId());
        return SysResult.success(page);
    }

    @PostMapping("/audit/export")
    public SysResult<?> auditExport(HttpServletRequest request, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = body == null ? new HashMap<>() : body;
        EnterpriseOrgContext org = requireOrgContext(request, params);
        Long boId = requireLoginBoId(request);
        Map<String, Object> task = enterprisePlatformAuditService.createExportTask(org, boId, params);
        enterprisePlatformAuditService.recordAction(org, boId, "platform.audit.export", "success", Map.of("taskId", task.get("taskId")));
        return SysResult.success(task);
    }

    @PostMapping("/audit/export/status")
    public SysResult<?> auditExportStatus(HttpServletRequest request, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> params = body == null ? new HashMap<>() : body;
        EnterpriseOrgContext org = requireOrgContext(request, params);
        Long boId = requireLoginBoId(request);
        String taskId = String.valueOf(params.getOrDefault("taskId", ""));
        Map<String, Object> task = enterprisePlatformAuditService.getExportTask(org, taskId);
        enterprisePlatformAuditService.recordAction(org, boId, "platform.audit.export.status", "success", Map.of("taskId", taskId));
        return SysResult.success(task);
    }

    private static Map<String, Object> page(List<Map<String, Object>> list, int total, EnterpriseOrgContext org) {
        Map<String, Object> page = new HashMap<>();
        page.put("list", list);
        page.put("total", total);
        page.put("enterpriseId", org.enterpriseId());
        page.put("groupId", org.groupId());
        return page;
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> row = new HashMap<>();
        for (int i = 0; i < kv.length - 1; i += 2) {
            row.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return row;
    }

    private static Map<String, Object> normalizeTenantRow(Map<?, ?> source) {
        String enterpriseId = readMapValue(source, "EnterpriseID", "enterpriseId");
        String enterpriseName = readMapValue(source, "EnterpriseName", "enterpriseName");
        String groupId = readMapValue(source, "GroupID", "groupId");
        return row(
            "id", enterpriseId,
            "name", enterpriseName,
            "groupId", groupId,
            "status", "active"
        );
    }

    private static String readMapValue(Map<?, ?> source, String primaryKey, String fallbackKey) {
        Object primary = source.get(primaryKey);
        if (primary != null) {
            return String.valueOf(primary);
        }
        Object fallback = source.get(fallbackKey);
        return fallback == null ? "" : String.valueOf(fallback);
    }

    private static int toInt(Object value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return defaultValue;
        }
    }
}
