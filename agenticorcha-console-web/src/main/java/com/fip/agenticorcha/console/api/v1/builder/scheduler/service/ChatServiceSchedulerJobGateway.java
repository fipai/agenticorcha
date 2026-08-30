package com.nxin.agenticorcha.console.api.v1.builder.scheduler.service;

import com.alibaba.fastjson2.JSONObject;
import com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerJobDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.chatbot.schedule.dto.ScheduleTaskCreateRequest;
import com.nxin.chatbot.schedule.service.ScheduleTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Phase 4 — production gateway that delegates to chat-service
 * {@link ScheduleTaskService}. Active only when the chat-service bean is
 * present (skip in our slim test context, which mocks the gateway directly).
 */
@Component
@ConditionalOnBean(ScheduleTaskService.class)
@RequiredArgsConstructor
@Slf4j
public class ChatServiceSchedulerJobGateway implements SchedulerJobGateway {

    private final ScheduleTaskService scheduleTaskService;

    @Override
    public List<SchedulerJobDto> list(String tenantId) {
        try {
            com.nxin.chatbot.schedule.dto.SchedulePageRequest req =
                    new com.nxin.chatbot.schedule.dto.SchedulePageRequest();
            JSONObject body = scheduleTaskService.listCreatedTasks(req);
            return parseJobs(body);
        } catch (Exception e) {
            log.warn("scheduleTaskService.listCreatedTasks failed for tenant={}: {}",
                    tenantId, e.toString());
            return Collections.emptyList();
        }
    }

    @Override
    public Optional<SchedulerJobDto> get(String tenantId, String id) {
        Long numericId = parseLongOrNull(id);
        if (numericId == null) {
            return Optional.empty();
        }
        try {
            // chat-service does not expose a single-task getter; we re-list and
            // filter. For Phase 4 this is sufficient (Phase 4 traffic is small
            // — admin-only mutations, page-sized reads).
            com.nxin.chatbot.schedule.dto.SchedulePageRequest req =
                    new com.nxin.chatbot.schedule.dto.SchedulePageRequest();
            req.setTaskDefId(numericId);
            JSONObject body = scheduleTaskService.listCreatedTasks(req);
            List<SchedulerJobDto> rows = parseJobs(body);
            return rows.stream().filter(r -> id.equals(r.id())).findFirst();
        } catch (Exception e) {
            log.warn("scheduleTaskService.get({}) failed: {}", id, e.toString());
            return Optional.empty();
        }
    }

    @Override
    public SchedulerJobDto create(String tenantId, String name, String cron,
                                   String targetType, String targetId) {
        ScheduleTaskCreateRequest req = new ScheduleTaskCreateRequest();
        req.setTaskName(name);
        req.setTaskDescMd("Created from AgenticOrchaConsole");
        req.setCronExpr(cron);
        req.setTenantId(tenantId);
        req.setExecuteMode("AGENT");
        long defId;
        try {
            defId = scheduleTaskService.createTask(req);
        } catch (Exception e) {
            log.error("createTask failed for tenant={} name={}: {}", tenantId, name, e.toString());
            throw new BizException(ErrorCode.FIP_UNREACHABLE,
                    "scheduler create failed: " + e.getMessage(), e);
        }
        Instant now = Instant.now();
        return new SchedulerJobDto(
                String.valueOf(defId),
                name,
                cron,
                targetType,
                targetId,
                "running",
                null,
                null
        );
    }

    @Override
    public boolean toggle(String tenantId, String id) {
        Long numericId = parseLongOrNull(id);
        if (numericId == null) return false;
        // Best-effort toggle: try resume first, fall back to pause.
        try {
            int rows = scheduleTaskService.resumeTask(numericId, 0L);
            if (rows > 0) return true;
        } catch (Exception ignored) {
            // continue
        }
        try {
            return scheduleTaskService.pauseTask(numericId, 0L) > 0;
        } catch (Exception e) {
            log.warn("toggle failed for id={}: {}", id, e.toString());
            return false;
        }
    }

    @Override
    public boolean delete(String tenantId, String id) {
        Long numericId = parseLongOrNull(id);
        if (numericId == null) return false;
        try {
            return scheduleTaskService.deleteTask(numericId, 0L) > 0;
        } catch (Exception e) {
            log.warn("delete failed for id={}: {}", id, e.toString());
            return false;
        }
    }

    // --- helpers ---

    private static List<SchedulerJobDto> parseJobs(JSONObject body) {
        if (body == null) return Collections.emptyList();
        Object rows = body.get("rows");
        if (!(rows instanceof List<?> list)) return Collections.emptyList();
        List<SchedulerJobDto> out = new ArrayList<>(list.size());
        for (Object o : list) {
            if (o instanceof JSONObject row) {
                out.add(toDto(row));
            }
        }
        return out;
    }

    private static SchedulerJobDto toDto(JSONObject row) {
        Object idRaw = row.get("id");
        return new SchedulerJobDto(
                idRaw == null ? null : idRaw.toString(),
                row.getString("taskName"),
                row.getString("cronExpr"),
                row.getString("executeMode"),
                row.getString("digitalHumanCode"),
                statusOf(row.getInteger("status")),
                toInstant(row.get("lastRunAt")),
                toInstant(row.get("nextRunAt"))
        );
    }

    private static String statusOf(Integer status) {
        if (status == null) return "running";
        // chat-service schedule uses status codes: 1=running, 0=paused.
        return status == 0 ? "paused" : "running";
    }

    private static Instant toInstant(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) {
            long v = n.longValue();
            if (v < 1_000_000_000_000L) {
                return Instant.ofEpochSecond(v);
            }
            return Instant.ofEpochMilli(v);
        }
        if (raw instanceof String s && !s.isBlank()) {
            try {
                return Instant.parse(s);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    private static Long parseLongOrNull(String id) {
        if (id == null || id.isBlank()) return null;
        try {
            return Long.parseLong(id.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}