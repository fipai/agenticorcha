package com.nxin.agenticorcha.console.api.v1.builder.scheduler.service;

import com.nxin.agenticorcha.console.api.v1.builder.scheduler.dto.SchedulerJobDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Phase 4 — fallback {@link SchedulerJobGateway} that is active when the
 * chat-service scheduler bean is not on the runtime classpath
 * (PHASE4-PLAN §9 risk register: "chat-service scheduler 旧代码绑定老鉴权").
 *
 * <p>This implementation lives in the agenticorcha-console web module and
 * returns deterministic stub data so the {@code /api/v1/scheduler/jobs*}
 * endpoints can be smoke-tested end-to-end without the chat-service
 * runtime. When {@code ChatServiceSchedulerJobGateway} is on the
 * classpath (the {@code core} module loaded with a working Quartz/MyBatis
 * setup), it wins via {@link ConditionalOnMissingBean} on this stub.
 */
@Component
@ConditionalOnMissingBean(
        value = SchedulerJobGateway.class,
        ignored = StubSchedulerJobGateway.class)
@Slf4j
public class StubSchedulerJobGateway implements SchedulerJobGateway {

    private static final AtomicLong COUNTER = new AtomicLong(100);

    @Override
    public List<SchedulerJobDto> list(String tenantId) {
        log.debug("stub list tenant={} (chat-service scheduler not on classpath)", tenantId);
        return Collections.emptyList();
    }

    @Override
    public Optional<SchedulerJobDto> get(String tenantId, String id) {
        return Optional.empty();
    }

    @Override
    public SchedulerJobDto create(String tenantId, String name, String cron,
                                   String targetType, String targetId) {
        long defId = COUNTER.incrementAndGet();
        log.info("stub create tenant={} name={} cron={} (chat-service scheduler not on classpath)",
                tenantId, name, cron);
        return new SchedulerJobDto(
                String.valueOf(defId),
                name,
                cron,
                targetType,
                targetId,
                "running",
                null,
                Instant.now()
        );
    }

    @Override
    public boolean toggle(String tenantId, String id) {
        log.info("stub toggle tenant={} id={} (chat-service scheduler not on classpath)", tenantId, id);
        return false;
    }

    @Override
    public boolean delete(String tenantId, String id) {
        log.info("stub delete tenant={} id={} (chat-service scheduler not on classpath)", tenantId, id);
        return false;
    }
}