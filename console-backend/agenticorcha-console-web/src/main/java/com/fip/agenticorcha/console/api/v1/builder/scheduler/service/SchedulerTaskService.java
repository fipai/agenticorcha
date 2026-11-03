package com.fip.agenticorcha.console.api.v1.builder.scheduler.service;

import com.fip.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerTaskDto;
import com.fip.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerTaskRequest;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipSchedulerTaskClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 调度器页面的数据源。
 *
 * <p>读写都落在 gateway 的 {@code tasks} 表（SQLite）—— Console 不另建调度表。
 * gateway 返回的行带 {@code dataSource}，演示数据会被前端标出来。
 *
 * <p>上游读失败时返回空列表而不是抛错：调度列表挂掉不该让整个控制台白屏，
 * 页面会渲染成"暂无任务"。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SchedulerTaskService {

    private final FipSchedulerTaskClient fipSchedulerTaskClient;

    public PageResponse<SchedulerTaskDto> list(UserPrincipal principal, PageRequest pageReq) {
        List<SchedulerTaskDto> all = new ArrayList<>();
        for (Map<String, Object> row : safeListTasks()) {
            all.add(toDto(row));
        }
        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public SchedulerTaskDto create(UserPrincipal principal, SchedulerTaskRequest req) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        log.info("createSchedulerTask tenant={} name={} type={}",
                principal.tenantId(), req.name(), req.type());
        return toDto(fipSchedulerTaskClient.createTask(req.toMap()));
    }

    public SchedulerTaskDto update(UserPrincipal principal, String id, SchedulerTaskRequest req) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "task id is required");
        }
        log.info("updateSchedulerTask tenant={} id={}", principal.tenantId(), id);
        return toDto(fipSchedulerTaskClient.updateTask(id, req.toMap()));
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "task id is required");
        }
        log.info("deleteSchedulerTask tenant={} id={}", principal.tenantId(), id);
        fipSchedulerTaskClient.deleteTask(id);
    }

    // --- normalization ---

    static SchedulerTaskDto toDto(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new SchedulerTaskDto(null, null, null, null, null, null, null);
        }
        Object idRaw = raw.get("id");
        Object descRaw = raw.get("description");
        if (descRaw == null) descRaw = raw.get("desc");
        Object scheduleRaw = raw.get("schedule");
        if (scheduleRaw == null) scheduleRaw = raw.get("time");
        return new SchedulerTaskDto(
                idRaw == null ? null : idRaw.toString(),
                stringOrNull(raw.get("type")),
                stringOrNull(raw.get("name")),
                stringOrNull(descRaw),
                stringOrNull(scheduleRaw),
                stringOrNull(raw.get("status")),
                stringOrNull(raw.get("dataSource"))
        );
    }

    private List<Map<String, Object>> safeListTasks() {
        try {
            return fipSchedulerTaskClient.listTasks();
        } catch (BizException e) {
            log.warn("fip listSchedulerTasks failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        }
    }

    private static String stringOrNull(Object raw) {
        if (raw == null) return null;
        String s = raw.toString();
        return s.isEmpty() ? null : s;
    }
}
