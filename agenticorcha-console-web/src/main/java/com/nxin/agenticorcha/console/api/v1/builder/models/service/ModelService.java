package com.nxin.agenticorcha.console.api.v1.builder.models.service;

import com.nxin.agenticorcha.console.api.v1.builder.models.dto.ModelDto;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.page.PageRequest;
import com.nxin.agenticorcha.console.common.page.PageResponse;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Map;

/**
 * Service for the {@code /api/v1/models*} surface.
 *
 * <p>Phase 3 — fip has no models endpoint yet, so this service returns
 * empty pages + 404 on by-id. TODO Phase 4: wire to fip models endpoint.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ModelService {

    public PageResponse<ModelDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listModels tenant={}", principal != null ? principal.tenantId() : null);
        return PageResponse.of(Collections.<ModelDto>emptyList(), 0, pageReq.page(), pageReq.pageSize());
    }

    public ModelDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "model id is required");
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "model not found: " + id);
    }

    /** Visible for unit tests. */
    static ModelDto fromRaw(Map<String, Object> raw) {
        if (raw == null) return null;
        Object temp = raw.get("defaultTemperature");
        Double temperature = null;
        if (temp instanceof Number n) {
            temperature = n.doubleValue();
        } else if (temp instanceof String s) {
            try {
                temperature = Double.parseDouble(s);
            } catch (NumberFormatException ignored) {
                temperature = null;
            }
        }
        return new ModelDto(
                String.valueOf(raw.get("id")),
                String.valueOf(raw.get("vendor")),
                String.valueOf(raw.get("modelName")),
                raw.get("contextWindow") instanceof Number n ? n.intValue() : 0,
                temperature,
                Boolean.TRUE.equals(raw.get("enabled"))
        );
    }
}
