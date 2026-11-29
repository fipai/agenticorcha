package com.fip.agenticorcha.console.api.v1.platform.audit.service;

import com.fip.agenticorcha.console.api.v1.platform.audit.domain.AuditLog;
import com.fip.agenticorcha.console.api.v1.platform.audit.repo.AuditLogRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Writes one row per mutating request into {@code audit_logs}.
 *
 * <p>Until now nothing wrote to this table — the audit surface had a
 * reader but no writer, so it could only ever be empty. The
 * {@code AuditWriteInterceptor} calls this after the response completes.
 *
 * <p>Audit failures must never affect the business request, so every
 * error is swallowed and logged.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditWriter {

    public static final String OUTCOME_SUCCESS = "success";
    public static final String OUTCOME_FAILURE = "failure";

    private static final int MAX_RESOURCE_LEN = 64;
    private static final int MAX_RESOURCE_ID_LEN = 64;
    private static final int MAX_USER_AGENT_LEN = 256;
    private static final String UNKNOWN_ACTOR = "anonymous";

    private final AuditLogRepository repo;

    public void record(String action,
                       String resource,
                       String resourceId,
                       UserPrincipal principal,
                       String ipAddress,
                       String userAgent,
                       String outcome) {
        try {
            AuditLog row = new AuditLog();
            row.setActorId(principal != null && principal.userId() != null
                    ? principal.userId() : UNKNOWN_ACTOR);
            row.setActorName(principal != null
                    ? (principal.name() != null && !principal.name().isBlank()
                        ? principal.name() : principal.username())
                    : null);
            row.setAction(truncate(action, 64));
            row.setOutcome(truncate(outcome, 16));
            row.setResource(truncate(resource, MAX_RESOURCE_LEN));
            row.setResourceId(truncate(resourceId, MAX_RESOURCE_ID_LEN));
            row.setTenantId(principal != null ? principal.tenantId() : null);
            row.setTenantUuid(principal != null ? principal.tenantUuid() : null);
            row.setIpAddress(truncate(ipAddress, 64));
            row.setUserAgent(truncate(userAgent, MAX_USER_AGENT_LEN));
            repo.save(row);
        } catch (Exception e) {
            log.warn("audit write failed action={} resource={} err={}",
                    action, resource, e.getMessage());
        }
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
