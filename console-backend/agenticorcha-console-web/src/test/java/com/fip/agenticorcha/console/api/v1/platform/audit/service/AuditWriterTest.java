package com.fip.agenticorcha.console.api.v1.platform.audit.service;

import com.fip.agenticorcha.console.api.v1.platform.audit.domain.AuditLog;
import com.fip.agenticorcha.console.api.v1.platform.audit.repo.AuditLogRepository;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

/**
 * The audit row has to carry the cross-product tenant key.
 *
 * <p>{@code tenant_id} holds the slug ({@code "1"}), which means nothing
 * outside this database. Cross-product audit aggregation lines rows up by
 * the {@code tenant_uuid} claim, so the writer must persist it.
 */
@ExtendWith(MockitoExtension.class)
class AuditWriterTest {

    private static final String TENANT_UUID = "6daf1ce0-7007-407a-8531-2d977daa02fd";

    @Mock
    private AuditLogRepository repo;

    @Test
    void writesTenantUuidFromPrincipal() {
        AuditWriter writer = new AuditWriter(repo);
        UserPrincipal principal = new UserPrincipal(
                "u-1", "alice", "1", TENANT_UUID,
                Set.of("admin"), Set.of("platform_admin"), Set.of("agenticorcha"),
                UserPrincipal.SOURCE_JWT, "Alice", "", "");

        writer.record("create", "tasks", "t-1", principal, "127.0.0.1", "agent", "success");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repo).save(captor.capture());
        AuditLog row = captor.getValue();
        assertThat(row.getTenantUuid()).isEqualTo(TENANT_UUID);
        assertThat(row.getTenantId()).isEqualTo("1");
    }

    @Test
    void leavesTenantUuidEmptyWhenThePrincipalHasNone() {
        AuditWriter writer = new AuditWriter(repo);
        UserPrincipal principal = new UserPrincipal(
                "u-1", "alice", "1", null,
                Set.of("admin"), Set.of("platform_admin"), Set.of("agenticorcha"),
                UserPrincipal.SOURCE_JWT, "Alice", "", "");

        writer.record("create", "tasks", "t-1", principal, "127.0.0.1", "agent", "success");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getTenantUuid()).isNull();
    }

    @Test
    void leavesTenantUuidEmptyWhenThereIsNoPrincipal() {
        AuditWriter writer = new AuditWriter(repo);

        writer.record("create", "tasks", "t-1", null, "127.0.0.1", "agent", "success");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repo).save(captor.capture());
        assertThat(captor.getValue().getTenantUuid()).isNull();
    }
}
