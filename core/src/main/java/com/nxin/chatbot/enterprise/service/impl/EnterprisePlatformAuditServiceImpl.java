package com.nxin.chatbot.enterprise.service.impl;

import com.nxin.chatbot.common.redis.RedisCache;
import com.nxin.chatbot.enterprise.service.EnterprisePlatformAuditService;
import com.nxin.chatbot.enterprise.support.EnterpriseOrgContext;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class EnterprisePlatformAuditServiceImpl implements EnterprisePlatformAuditService {

    private static final int MAX_AUDIT_ITEMS = 500;
    private static final int DEFAULT_PAGE_SIZE = 20;

    @Resource
    private RedisCache redisCache;

    @Override
    public void recordAction(EnterpriseOrgContext org, Long operator, String action, String status, Map<String, Object> detail) {
        if (org == null || org.enterpriseId() == null) {
            return;
        }
        String key = auditListKey(org.enterpriseId());
        List<Map<String, Object>> list = safeList(redisCache.getCacheObject(key));

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", "a-" + UUID.randomUUID());
        item.put("operator", operator == null ? null : String.valueOf(operator));
        item.put("action", action);
        item.put("status", status == null ? "success" : status);
        item.put("time", Instant.now().toString());
        item.put("enterpriseId", String.valueOf(org.enterpriseId()));
        item.put("groupId", org.groupId() == null ? "" : String.valueOf(org.groupId()));
        if (detail != null && !detail.isEmpty()) {
            item.put("detail", new LinkedHashMap<>(detail));
        }

        list.add(0, item);
        if (list.size() > MAX_AUDIT_ITEMS) {
            list = new ArrayList<>(list.subList(0, MAX_AUDIT_ITEMS));
        }
        redisCache.setCacheObject(key, list, 30, TimeUnit.DAYS);
    }

    @Override
    public Map<String, Object> list(EnterpriseOrgContext org, int pageNum, int pageSize) {
        if (org == null || org.enterpriseId() == null) {
            return page(Collections.emptyList(), 0);
        }
        int pn = Math.max(1, pageNum);
        int ps = pageSize <= 0 ? DEFAULT_PAGE_SIZE : Math.min(pageSize, 200);

        List<Map<String, Object>> all = safeList(redisCache.getCacheObject(auditListKey(org.enterpriseId())));
        int total = all.size();
        int from = (pn - 1) * ps;
        if (from >= total) {
            return page(Collections.emptyList(), total);
        }
        int to = Math.min(total, from + ps);
        return page(new ArrayList<>(all.subList(from, to)), total);
    }

    @Override
    public Map<String, Object> createExportTask(EnterpriseOrgContext org, Long operator, Map<String, Object> filters) {
        String taskId = "export-" + UUID.randomUUID();
        List<Map<String, Object>> all = org == null || org.enterpriseId() == null
            ? Collections.emptyList()
            : safeList(redisCache.getCacheObject(auditListKey(org.enterpriseId())));

        Map<String, Object> task = new LinkedHashMap<>();
        task.put("taskId", taskId);
        task.put("status", "done");
        task.put("createdAt", Instant.now().toString());
        task.put("total", all.size());
        task.put("operator", operator == null ? null : String.valueOf(operator));
        task.put("filters", filters == null ? new HashMap<>() : new LinkedHashMap<>(filters));
        task.put("preview", all.size() > 20 ? new ArrayList<>(all.subList(0, 20)) : all);
        if (org != null && org.enterpriseId() != null) {
            task.put("enterpriseId", String.valueOf(org.enterpriseId()));
            redisCache.setCacheObject(exportTaskKey(org.enterpriseId(), taskId), task, 1, TimeUnit.DAYS);
        }
        return task;
    }

    @Override
    public Map<String, Object> getExportTask(EnterpriseOrgContext org, String taskId) {
        if (org == null || org.enterpriseId() == null || taskId == null || taskId.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, Object> task = redisCache.getCacheObject(exportTaskKey(org.enterpriseId(), taskId));
        return task == null ? Collections.emptyMap() : task;
    }

    private static Map<String, Object> page(List<Map<String, Object>> list, int total) {
        Map<String, Object> map = new HashMap<>();
        map.put("list", list);
        map.put("total", total);
        return map;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> safeList(Object cached) {
        if (cached instanceof List<?> raw) {
            List<Map<String, Object>> list = new ArrayList<>();
            for (Object item : raw) {
                if (item instanceof Map<?, ?> map) {
                    Map<String, Object> normalized = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        normalized.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                    list.add(normalized);
                }
            }
            return list;
        }
        return new ArrayList<>();
    }

    private static String auditListKey(Long enterpriseId) {
        return "ent:platform:audit:list:" + enterpriseId;
    }

    private static String exportTaskKey(Long enterpriseId, String taskId) {
        return "ent:platform:audit:export:task:" + enterpriseId + ':' + taskId;
    }
}
