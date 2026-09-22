package com.fip.agenticorcha.console.api.v1.builder.datasets.service;

import com.fip.agenticorcha.console.api.v1.builder.datasets.dto.DatasetDto;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.page.PageRequest;
import com.fip.agenticorcha.console.common.page.PageResponse;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import com.fip.agenticorcha.console.integration.fip.FipDatasetClient;
import com.fip.agenticorcha.console.integration.fip.FipDatasetWriteClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Service for the {@code /api/v1/datasets*} surface.
 *
 * <p>For Phase 4 the read endpoints proxy fip's {@code /api/v1/datasets}
 * (via {@link FipDatasetClient}) and normalize the {@code Map<String,Object>}
 * rows into {@link DatasetDto}. Write endpoints (POST/DELETE) are
 * acknowledged locally — fip does not yet expose these mutations so we
 * respond with a deterministic stub body.
 * TODO: wire writes to fip once its contract lands.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DatasetService {

    private final FipDatasetClient fipDatasetClient;
    private final FipDatasetWriteClient fipDatasetWriteClient;

    public PageResponse<DatasetDto> list(UserPrincipal principal, PageRequest pageReq) {
        log.debug("listDatasets tenant={} page={} pageSize={}",
                principal != null ? principal.tenantId() : null,
                pageReq.page(), pageReq.pageSize());

        List<Map<String, Object>> raw = safeListDatasets();
        List<DatasetDto> all = new ArrayList<>(raw.size());
        for (Map<String, Object> entry : raw) {
            all.add(toDatasetDto(entry));
        }

        long total = all.size();
        int from = Math.min((pageReq.page() - 1) * pageReq.pageSize(), all.size());
        int to = Math.min(from + pageReq.pageSize(), all.size());
        return PageResponse.of(all.subList(from, to), total, pageReq.page(), pageReq.pageSize());
    }

    public DatasetDto get(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "dataset id is required");
        }
        List<Map<String, Object>> raw = safeListDatasets();
        for (Map<String, Object> row : raw) {
            Object rowId = row.get("dataset_id");
            if (rowId == null) rowId = row.get("id");
            if (rowId != null && id.equals(rowId.toString())) {
                return toDatasetDto(row);
            }
        }
        throw new BizException(ErrorCode.RESOURCE_NOT_FOUND, "dataset not found: " + id);
    }

    public DatasetDto create(UserPrincipal principal, String name, String format, String version) {
        if (principal == null) {
            throw new BizException(ErrorCode.AUTH_FORBIDDEN, "principal missing");
        }
        if (name == null || name.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "dataset name is required");
        }
        log.info("createDataset tenant={} name={} format={}", principal.tenantId(), name, format);
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        String fmt = format == null ? "" : format;
        String ver = version == null ? "" : version;
        body.put("title", name);
        body.put("meta", (fmt.isBlank() ? "" : fmt) + (ver.isBlank() ? "" : " · " + ver));
        Map<String, Object> raw = fipDatasetWriteClient.createDataset(body);
        return toDatasetDto(raw);
    }

    public DatasetDto update(UserPrincipal principal, String id, String name, String format, String version) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "dataset id is required");
        }
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        if (name != null && !name.isBlank()) body.put("title", name);
        if (format != null || version != null) {
            String fmt = format == null ? "" : format;
            String ver = version == null ? "" : version;
            body.put("meta", (fmt.isBlank() ? "" : fmt) + (ver.isBlank() ? "" : " · " + ver));
        }
        log.info("updateDataset tenant={} id={}", principal.tenantId(), id);
        Map<String, Object> raw = fipDatasetWriteClient.updateDataset(id, body);
        return toDatasetDto(raw);
    }

    public void delete(UserPrincipal principal, String id) {
        if (id == null || id.isBlank()) {
            throw new BizException(ErrorCode.VALIDATION_ERROR, "dataset id is required");
        }
        log.info("deleteDataset tenant={} id={}", principal.tenantId(), id);
        fipDatasetWriteClient.deleteDataset(id);
    }

    // --- normalization ---

    static DatasetDto toDatasetDto(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            return new DatasetDto(null, null, "jsonl", null, 0L, "ready",
                    Instant.now(), Instant.now());
        }
        Object idRaw = raw.get("dataset_id");
        if (idRaw == null) idRaw = raw.get("id");
        long sizeBytes = 0L;
        Object sizeObj = raw.get("size_bytes");
        if (sizeObj instanceof Number n) {
            sizeBytes = n.longValue();
        } else if (sizeObj instanceof String s) {
            try {
                sizeBytes = Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                sizeBytes = 0L;
            }
        }
        Instant createdAt = toInstant(raw.get("created_at"));
        if (createdAt == null) createdAt = Instant.now();
        Instant updatedAt = toInstant(raw.get("updated_at"));
        if (updatedAt == null) updatedAt = Instant.now();
        return new DatasetDto(
                idRaw == null ? null : idRaw.toString(),
                stringOrNull(raw.get("name")),
                stringOrDefault(raw.get("format"), "jsonl"),
                stringOrNull(raw.get("version")),
                sizeBytes,
                stringOrDefault(raw.get("status"), "ready"),
                createdAt,
                updatedAt
        );
    }

    private List<Map<String, Object>> safeListDatasets() {
        try {
            return fipDatasetClient.listDatasets();
        } catch (BizException e) {
            log.warn("fip listDatasets failed; returning empty: {}", e.getMessage());
            return Collections.emptyList();
        } catch (HttpClientErrorException.NotFound nf) {
            return Collections.emptyList();
        }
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
        if (raw instanceof String s) {
            if (s.isBlank()) return null;
            try {
                return Instant.parse(s);
            } catch (Exception ignored) {
                try {
                    return Instant.ofEpochMilli(Long.parseLong(s));
                } catch (Exception ignored2) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String stringOrNull(Object raw) {
        if (raw == null) return null;
        String s = raw.toString();
        return s.isEmpty() ? null : s;
    }

    private static String stringOrDefault(Object raw, String def) {
        String s = stringOrNull(raw);
        return s == null ? def : s;
    }
}