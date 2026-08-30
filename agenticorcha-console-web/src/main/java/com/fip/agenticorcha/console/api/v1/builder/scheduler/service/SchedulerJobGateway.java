package com.nxin.agenticorcha.console.api.v1.builder.scheduler.service;

import com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerJobDto;

import java.util.List;
import java.util.Optional;

/**
 * Phase 4 — abstraction over the chat-service {@code ScheduleTaskService}.
 *
 * <p>{@link SchedulerService} depends on this interface so that:
 * <ul>
 *   <li>Production wires {@code ChatServiceSchedulerJobGateway} which calls the
 *       real chat-service {@code ScheduleTaskService} and translates its
 *       chat-specific model ({@code Long} ids, executorUserId) into the
 *       console model ({@code String} ids, tenant).</li>
 *   <li>Tests can {@code @MockBean} this gateway and avoid the heavy
 *       chat-service DAO / Quartz / MySQL surface entirely.</li>
 * </ul>
 *
 * <p>Why: chat-service scheduler uses Long ids and an executor-user model
 * that's unrelated to our tenant-scoped {@link
 * com.nxin.agenticorcha.console.common.principal.UserPrincipal}. Keeping the
 * translation in a dedicated gateway means the {@link SchedulerService} does
 * not leak chat-service types into our /api/v1 surface.
 */
public interface SchedulerJobGateway {

    List<SchedulerJobDto> list(String tenantId);

    Optional<SchedulerJobDto> get(String tenantId, String id);

    /**
     * Create a job; returns the created DTO. The gateway converts {@code id}
     * back to a string for the console contract.
     */
    SchedulerJobDto create(String tenantId, String name, String cron,
                          String targetType, String targetId);

    boolean toggle(String tenantId, String id);

    boolean delete(String tenantId, String id);
}