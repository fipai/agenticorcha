package com.fip.agenticorcha.console.api.v1.builder.models.service;

import com.fip.agenticorcha.console.api.v1.builder.models.dto.CreateModelRequest;
import com.fip.agenticorcha.console.api.v1.builder.models.dto.ModelDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipModelWriteClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/models*} surface.
 *
 * <p>Forwards to fip's {@code /api/v1/models} (Unified Gateway) for full
 * CRUD. The {@link ModelDto} view is a thinner camelCase projection of
 * fip's {@code LlmConfig} rows; fields fip does not yet expose
 * ({@code vendor}, {@code contextWindow}, {@code defaultTemperature})
 * default to {@code null}/{@code 0}/{@code null}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ModelService {

    private final FipModelWriteClient fipModelWriteClient;

    public PageResponse<ModelDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listModels tenant={} page={} pageSize={}",
                principal != null ? principal.tenantId() : null,
                pageReq.page(), pageReq.pageSize());

        List<Map<String, Object>> raw = safeListModels();
        List<ModelDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> entry : raw) {
            ModelDto dto = fromRaw(entry);
            if (dto != null) all.add(dto);
        }

        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public ModelDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "model id is required");
        }
        List<Map<String, Object>> raw = safeListModels();
        for (Map<String, Object> row : raw) {
            Object rowId = row.get("model_id");
            if (rowId != null && id.equals(rowId.toString())) {
                return fromRaw(row);
            }
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "model not found: " + id);
    }

    public ModelDto create(UserPrincipal principal, CreateModelRequest req) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        if (req == null || req.modelId() == null || req.modelId().isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "model_id is required");
        }
        log.info("createModel tenant={} modelId={}", principal.tenantId(), req.modelId());
        Map<String, Object> raw = fipModelWriteClient.createModel(req.toMap());
        return fromRaw(raw);
    }

    public ModelDto update(UserPrincipal principal, String modelId, CreateModelRequest req) {
        if (modelId == null || modelId.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "model id is required");
        }
        if (req == null) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "model body is required");
        }
        log.info("updateModel tenant={} modelId={}", principal.tenantId(), modelId);
        Map<String, Object> raw = fipModelWriteClient.updateModel(modelId, req.toMap());
        return fromRaw(raw);
    }

    public void delete(UserPrincipal principal, String modelId) {
        if (modelId == null || modelId.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "model id is required");
        }
        log.info("deleteModel tenant={} modelId={}", principal.tenantId(), modelId);
        fipModelWriteClient.deleteModel(modelId);
    }

    // --- normalization ---

    /**
     * Map a fip {@code LlmConfig} row to the Console {@link ModelDto}.
     * Returns {@code null} if the body is empty / null. Unknown / unset
     * fields default to {@code null}/{@code 0}.
     */
    static ModelDto fromRaw(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        Object idRaw = raw.get("model_id");
        if (idRaw == null) idRaw = raw.get("id");
        String modelId = idRaw == null ? null : idRaw.toString();

        Object baseUrlRaw = raw.get("base_url");
        String baseUrl = baseUrlRaw == null ? null : baseUrlRaw.toString();
        String vendor = null;
        if (baseUrl != null && !baseUrl.isBlank()) {
            try {
                vendor = java.net.URI.create(baseUrl).getHost();
            } catch (IllegalArgumentException ignored) {
                vendor = baseUrl;
            }
        }

        boolean isDefault = false;
        Object enabledRaw = raw.get("is_default");
        if (enabledRaw instanceof Boolean b) isDefault = b;
        else if (enabledRaw instanceof String s) isDefault = Boolean.parseBoolean(s);

        return new ModelDto(
                modelId,
                modelId,
                stringOrNull(raw.get("display_name")),
                vendor,
                baseUrl,
                stringOrNull(raw.get("model_name")),
                hasApiKey(raw),
                0,
                null,
                isDefault,
                isDefault
        );
    }

    /**
     * 只回「有没有配 key」，不回明文。
     *
     * <p>新网关直接给 {@code has_api_key}；老网关（尚未升级）还会带 {@code api_key} 字段，
     * 那时退化成看它是否非空 —— 但明文本身不往外传。
     */
    private static boolean hasApiKey(Map<String, Object> raw) {
        Object flag = raw.get("has_api_key");
        if (flag instanceof Boolean b) {
            return b;
        }
        if (flag instanceof String s) {
            return Boolean.parseBoolean(s);
        }
        return stringOrNull(raw.get("api_key")) != null;
    }

    private List<Map<String, Object>> safeListModels() {
        try {
            return fipModelWriteClient.listModels();
        } catch (BizException e) {
            log.warn("fip listModels failed; returning empty: {}", e.getMessage());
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