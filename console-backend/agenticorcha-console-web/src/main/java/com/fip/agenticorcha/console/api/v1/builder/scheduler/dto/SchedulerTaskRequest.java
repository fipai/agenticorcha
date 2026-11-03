package com.fip.agenticorcha.console.api.v1.builder.scheduler.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/scheduler/tasks} and
 * {@code PUT /api/v1/scheduler/tasks/{id}}。
 *
 * <p>{@code type} / {@code status} / {@code schedule} 都可空：上游没给就不写，
 * 留着旧值比写空串安全（写空串会把真配置冲掉）。
 */
public record SchedulerTaskRequest(
        @NotBlank @Size(max = 128) String name,
        @Size(max = 16) String type,
        @Size(max = 255) String description,
        @Size(max = 64) String schedule,
        @Size(max = 16) String status
) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        if (type != null && !type.isBlank()) m.put("type", type);
        if (description != null) m.put("description", description);
        if (schedule != null) m.put("schedule", schedule);
        if (status != null && !status.isBlank()) m.put("status", status);
        return m;
    }
}
