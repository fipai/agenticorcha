package com.nxin.agenticorcha.console.api.v1.runtime.memory.service;

import com.nxin.agenticorcha.console.api.v1.runtime.memory.dto.MemoryStatsDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Phase 5 service for {@code /api/v1/runtime/memory*}.
 *
 * <p>Phase 5 — fip does not yet expose a memory-store analytics endpoint,
 * so this service returns deterministic stub data that lets the frontend
 * render. {@link #delete(UserPrincipal, String)} is also a stub that
 * silently succeeds so the wire contract is observable end-to-end.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MemoryService {

    private static final long STUB_TOTAL_ENTRIES = 12_345L;
    private static final double STUB_HIT_RATE = 0.78;

    public MemoryStatsDto stats(UserPrincipal principal) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        Map<String, Long> byTenant = new LinkedHashMap<>();
        byTenant.put(principal.tenantId(), STUB_TOTAL_ENTRIES);

        Map<String, Long> byType = new LinkedHashMap<>();
        byType.put("conversation", 8_000L);
        byType.put("task", 3_500L);
        byType.put("fact", 845L);

        Map<String, Long> ttl = new LinkedHashMap<>();
        ttl.put("<1h", 4_000L);
        ttl.put("1h-1d", 5_000L);
        ttl.put("1d-7d", 2_500L);
        ttl.put(">7d", 845L);

        return new MemoryStatsDto(STUB_TOTAL_ENTRIES, byTenant, byType, STUB_HIT_RATE, ttl);
    }

    public void delete(UserPrincipal principal, String id) {
        if (principal == null || principal.tenantId() == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "tenant missing");
        }
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "memory id is required");
        }
        // TODO Phase 6 — wire to fip memory delete endpoint when exposed.
        log.info("memory delete stub tenant={} id={}", principal.tenantId(), id);
    }
}